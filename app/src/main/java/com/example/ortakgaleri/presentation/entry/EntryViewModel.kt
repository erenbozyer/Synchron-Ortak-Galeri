package com.example.ortakgaleri.presentation.entry

import androidx.lifecycle.ViewModel
import com.example.ortakgaleri.data.repository.FolderCodeStore
import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.repository.GalleryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Which form the entry screen shows. */
enum class EntryMode { CHOICE, ADMIN, GUEST }

/** Single source of truth for the entry (sign-in) screen. */
data class EntryUiState(
    val mode: EntryMode = EntryMode.CHOICE,
    val adminName: String = "",
    val adminPassword: String = "",
    val guestName: String = "",
    val guestCode: String = "",
    val error: String? = null,
    val signedIn: Boolean = false,
)

/**
 * Entry flow: admin sign-in with the demo password, or guest join with a
 * six-digit folder code. On success the session is stored in [SessionStore] and
 * [EntryUiState.signedIn] turns true; navigation reacts to that flag.
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val galleryRepository: GalleryRepository,
    private val folderCodeStore: FolderCodeStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EntryUiState())
    val uiState: StateFlow<EntryUiState> = _uiState.asStateFlow()

    fun selectMode(mode: EntryMode) {
        _uiState.update { it.copy(mode = mode, error = null) }
    }

    fun backToChoice() {
        _uiState.update { it.copy(mode = EntryMode.CHOICE, error = null) }
    }

    fun onAdminNameChange(value: String) {
        _uiState.update { it.copy(adminName = value, error = null) }
    }

    fun onAdminPasswordChange(value: String) {
        _uiState.update { it.copy(adminPassword = value, error = null) }
    }

    fun onGuestNameChange(value: String) {
        _uiState.update { it.copy(guestName = value, error = null) }
    }

    fun onGuestCodeChange(value: String) {
        val digits = value.filter { it.isDigit() }.take(CODE_LENGTH)
        _uiState.update { it.copy(guestCode = digits, error = null) }
    }

    /** Admin form submit; only the demo password [DEMO_PASSWORD] is accepted. */
    fun signInAsAdmin() {
        val state = _uiState.value
        val name = state.adminName.trim()
        when {
            name.isEmpty() -> fail("Lütfen adınızı girin")
            state.adminPassword != DEMO_PASSWORD -> fail("Şifre hatalı. Demo şifresi: $DEMO_PASSWORD")
            else -> enter(Session(displayName = name, role = Role.ADMIN))
        }
    }

    /** One-tap admin demo: signs in as "Demo Yönetici" with the demo password. */
    fun quickAdminDemo() {
        _uiState.update {
            it.copy(mode = EntryMode.ADMIN, adminName = DEMO_ADMIN_NAME, adminPassword = DEMO_PASSWORD)
        }
        enter(Session(displayName = DEMO_ADMIN_NAME, role = Role.ADMIN))
    }

    /** Guest form submit; the code must match an existing folder's code. */
    fun joinAsGuest() {
        val state = _uiState.value
        val name = state.guestName.trim()
        if (name.isEmpty()) return fail("Lütfen adınızı girin")
        if (state.guestCode.length != CODE_LENGTH) {
            return fail("Klasör kodu $CODE_LENGTH haneli olmalı")
        }
        val album = folderCodeStore.resolve(state.guestCode, allAlbums())
            ?: return fail("Geçersiz klasör kodu")
        enter(
            Session(
                displayName = name,
                role = Role.VIEWER,
                folderCode = state.guestCode,
                folderId = album.id,
            ),
        )
    }

    private fun enter(session: Session) {
        sessionStore.signIn(session)
        _uiState.update { it.copy(error = null, signedIn = true) }
    }

    private fun fail(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    /** All albums of the tree (roots plus nested children) for code lookup. */
    private fun allAlbums(): List<Album> {
        val result = mutableListOf<Album>()
        fun visit(album: Album) {
            result.add(album)
            album.children.filterIsInstance<Album>().forEach(::visit)
        }
        galleryRepository.rootAlbums().forEach(::visit)
        return result
    }

    companion object {
        const val DEMO_PASSWORD = "1234"
        const val DEMO_ADMIN_NAME = "Demo Yönetici"
        const val CODE_LENGTH = 6
    }
}
