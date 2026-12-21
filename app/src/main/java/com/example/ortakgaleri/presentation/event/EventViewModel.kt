package com.example.ortakgaleri.presentation.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.usecase.CreateInviteCodeRequest
import com.example.ortakgaleri.domain.usecase.CreateInviteCodeUseCase
import com.example.ortakgaleri.domain.usecase.CreateSpaceRequest
import com.example.ortakgaleri.domain.usecase.CreateSpaceUseCase
import com.example.ortakgaleri.domain.usecase.CreatedSpace
import com.example.ortakgaleri.domain.usecase.EventLifecycleService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/** Single source of truth for the event start screen (code + countdown). */
data class EventUiState(
    val eventId: String? = null,
    val name: String = "",
    val inviteCode: String? = null,
    val state: EventState? = null,
    val start: Instant? = null,
    val end: Instant? = null,
    val remainingMillis: Long = 0L,
    val isBusy: Boolean = false,
    val message: String? = null,
)

/**
 * Event flow: create an event room (temporary/permanent schedule via
 * `CreateSpaceUseCase`), generate a six-digit invite code
 * (`CreateInviteCodeUseCase`) and tick a countdown from the injected [Clock].
 *
 * All UI state lives in [uiState] (`StateFlow`). The countdown coroutine only
 * recomputes the pure `EventState`/remaining time and reconciles the persisted
 * event through [EventLifecycleService].
 */
@HiltViewModel
class EventViewModel @Inject constructor(
    private val createSpaceUseCase: CreateSpaceUseCase,
    private val createInviteCodeUseCase: CreateInviteCodeUseCase,
    private val eventRepository: EventRepository,
    private val lifecycleService: EventLifecycleService,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EventUiState())
    val uiState: StateFlow<EventUiState> = _uiState.asStateFlow()

    private var currentEventId: String? = null
    private var tickerJob: Job? = null

    /** Starts an event beginning now and lasting [durationMinutes]. */
    fun startEvent(
        name: String,
        durationMinutes: Long,
        ownerId: String? = DEFAULT_OWNER,
        storageMode: StorageMode = StorageMode.TEMPORARY,
    ) {
        val start = clock.now()
        startEvent(
            name = name,
            start = start,
            end = start.plusSeconds(durationMinutes.coerceAtLeast(1) * 60),
            ownerId = ownerId,
            storageMode = storageMode,
        )
    }

    /** Starts an event with an explicit `[start, end)` window. */
    fun startEvent(
        name: String,
        start: Instant,
        end: Instant,
        ownerId: String? = DEFAULT_OWNER,
        storageMode: StorageMode = StorageMode.TEMPORARY,
        inviteTtl: Duration = DEFAULT_INVITE_TTL,
        maxUses: Int = DEFAULT_MAX_USES,
    ) {
        if (_uiState.value.isBusy) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(message = "Etkinlik adı boş olamaz") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null) }
            val result = runCatching {
                val created = createSpaceUseCase.execute(
                    CreateSpaceRequest.EventRoom(
                        name = trimmed,
                        start = start,
                        end = end,
                        ownerId = ownerId,
                        storageMode = storageMode,
                    ),
                ) as CreatedSpace.EventRoom
                val event = created.event
                val invite = createInviteCodeUseCase.execute(
                    CreateInviteCodeRequest(
                        eventId = event.id,
                        actorId = ownerId ?: DEFAULT_OWNER,
                        role = Role.UPLOADER,
                        ttl = inviteTtl,
                        maxUses = maxUses,
                    ),
                )
                event to invite
            }
            result.fold(
                onSuccess = { (event, invite) ->
                    currentEventId = event.id
                    _uiState.update { it.copy(isBusy = false) }
                    publishFrom(event, inviteCode = invite.code)
                    startTicker()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = error.message ?: "Etkinlik başlatılamadı",
                        )
                    }
                },
            )
        }
    }

    /** Reconciles an existing event (e.g. after process death) and resumes the countdown. */
    fun resumeEvent(eventId: String) {
        val event = eventRepository.findById(eventId) ?: run {
            _uiState.update { it.copy(message = "Etkinlik bulunamadı: $eventId") }
            return
        }
        currentEventId = event.id
        publishFrom(event, inviteCode = event.inviteCode)
        startTicker()
    }

    /** Stops the countdown ticker (safe to call from `DisposableEffect`/tests). */
    fun stopCountdown() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (currentCoroutineContext().isActive) {
                refreshFromRepository()
                if (_uiState.value.state?.isFinished() == true) break
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    private fun refreshFromRepository() {
        val eventId = currentEventId ?: return
        val stored = eventRepository.findById(eventId) ?: return
        val synced = runCatching { lifecycleService.sync(stored) }.getOrDefault(stored)
        publishFrom(synced, inviteCode = synced.inviteCode ?: _uiState.value.inviteCode)
    }

    private fun publishFrom(event: Event, inviteCode: String?) {
        val now = clock.now()
        val state = event.state.advance(now, event.schedule)
        val remaining = when (state) {
            Scheduled -> (event.schedule.start.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0L)
            Active -> (event.schedule.end.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0L)
            Ended, Expired -> 0L
        }
        _uiState.update {
            it.copy(
                eventId = event.id,
                name = event.name,
                inviteCode = inviteCode,
                state = state,
                start = event.schedule.start,
                end = event.schedule.end,
                remainingMillis = remaining,
            )
        }
    }

    companion object {
        const val DEFAULT_OWNER: String = "local-owner"
        const val TICK_INTERVAL_MS: Long = 1_000L
        val DEFAULT_INVITE_TTL: Duration = Duration.ofHours(24)
        const val DEFAULT_MAX_USES: Int = 10
    }
}
