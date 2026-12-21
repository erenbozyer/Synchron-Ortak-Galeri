package com.example.ortakgaleri.presentation.event

import com.example.ortakgaleri.data.repository.LocalEventRepository
import com.example.ortakgaleri.data.repository.LocalGalleryRepository
import com.example.ortakgaleri.data.repository.LocalInviteCodeRepository
import com.example.ortakgaleri.data.repository.LocalMemberRepository
import com.example.ortakgaleri.data.repository.TestClock
import com.example.ortakgaleri.data.repository.TestMediaStorage
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.EventNotifier
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.port.InviteCodeGenerator
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy
import com.example.ortakgaleri.domain.strategy.DefaultStoragePolicyProvider
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.usecase.CreateInviteCodeUseCase
import com.example.ortakgaleri.domain.usecase.CreateSpaceUseCase
import com.example.ortakgaleri.domain.usecase.EventLifecycleService
import com.example.ortakgaleri.domain.usecase.ExpireSweeper
import com.example.ortakgaleri.presentation.MainDispatcherRule
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class EventViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now = Instant.parse("2026-12-20T10:00:00Z")

    private fun fixture(clock: TestClock = TestClock(now)): EventFixture =
        EventFixture(tempFolder.newFolder("event-fixture"), clock)

    @Test
    fun `start event generates a six digit code and counts down`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val clock = TestClock(now)
            val fx = fixture(clock)
            val vm = fx.viewModel()

            vm.startEvent(name = "Party", durationMinutes = 1)
            runCurrent()

            val started = vm.uiState.value
            assertNotNull(started.eventId)
            assertEquals("654321", started.inviteCode)
            assertEquals(Active, started.state)
            assertEquals(60_000L, started.remainingMillis)
            assertEquals("654321", fx.eventRepository.findById(started.eventId!!)?.inviteCode)
            assertEquals("654321", fx.inviteCodeRepository.findByCode("654321")?.code)

            clock.current = clock.current.plusSeconds(30)
            advanceTimeBy(30_000)
            runCurrent()
            assertEquals(Active, vm.uiState.value.state)
            assertEquals(30_000L, vm.uiState.value.remainingMillis)

            clock.current = clock.current.plusSeconds(30)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(Ended, vm.uiState.value.state)
            assertEquals(0L, vm.uiState.value.remainingMillis)

            vm.stopCountdown()
        }

    @Test
    fun `scheduled event becomes active when the clock reaches start`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val clock = TestClock(now)
            val fx = fixture(clock)
            val vm = fx.viewModel()
            val start = now.plusSeconds(60)
            val end = now.plusSeconds(120)

            vm.startEvent(name = "Later", start = start, end = end)
            runCurrent()
            assertEquals(Scheduled, vm.uiState.value.state)
            assertEquals(60_000L, vm.uiState.value.remainingMillis)

            clock.current = clock.current.plusSeconds(60)
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(Active, vm.uiState.value.state)
            assertEquals(60_000L, vm.uiState.value.remainingMillis)

            vm.stopCountdown()
        }

    @Test
    fun `blank event name is rejected`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = fixture().viewModel()
        vm.startEvent(name = "  ", durationMinutes = 10)
        runCurrent()

        assertNull(vm.uiState.value.eventId)
        assertTrue(vm.uiState.value.message!!.contains("boş"))
    }

    @Test
    fun `formatCountdown renders hours only when needed`() {
        assertEquals("00:05", formatCountdown(5_000))
        assertEquals("01:01", formatCountdown(61_000))
        assertEquals("01:01:01", formatCountdown(3_661_000))
        assertEquals("00:00", formatCountdown(-1))
    }
}

private class EventFixture(
    rootDir: File,
    private val clock: TestClock,
) {
    private val repoDir = File(rootDir, "repository")
    val eventRepository = LocalEventRepository(repoDir)
    val inviteCodeRepository = LocalInviteCodeRepository(repoDir)
    private val memberRepository = LocalMemberRepository(repoDir)
    private val galleryRepository = LocalGalleryRepository(repoDir)
    private val mediaRepository = NoopMediaRepository()

    private var ids = 0
    private val createSpaceUseCase = CreateSpaceUseCase(
        idGenerator = IdGenerator { "event-${++ids}" },
        galleryRepository = galleryRepository,
        eventRepository = eventRepository,
        storagePolicyProvider = DefaultStoragePolicyProvider(),
    )
    private val createInviteCodeUseCase = CreateInviteCodeUseCase(
        clock = clock,
        eventRepository = eventRepository,
        memberRepository = memberRepository,
        inviteCodeRepository = inviteCodeRepository,
        generator = InviteCodeGenerator { "654321" },
        accessControl = AccessControlPolicy(),
    )
    private val lifecycleService = EventLifecycleService(
        clock = clock,
        eventRepository = eventRepository,
        notifier = EventNotifier { _, _, _ -> },
        sweeper = ExpireSweeper(
            clock = clock,
            mediaRepository = mediaRepository,
            storage = TestMediaStorage(),
            policy = TemporaryPolicy(),
        ),
    )

    fun viewModel(): EventViewModel = EventViewModel(
        createSpaceUseCase = createSpaceUseCase,
        createInviteCodeUseCase = createInviteCodeUseCase,
        eventRepository = eventRepository,
        lifecycleService = lifecycleService,
        clock = clock,
    )
}

private class NoopMediaRepository : MediaRepository {
    private val entries = LinkedHashMap<String, Pair<String, MediaItem>>()

    override fun save(media: MediaItem, spaceId: String) {
        entries[media.id] = spaceId to media
    }

    override fun findById(mediaId: String): MediaItem? = entries[mediaId]?.second

    override fun findBySpace(spaceId: String): List<MediaItem> =
        entries.values.filter { it.first == spaceId }.map { it.second }

    override fun delete(mediaId: String) {
        entries.remove(mediaId)
    }
}
