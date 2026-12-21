package com.example.ortakgaleri.presentation.entry

import com.example.ortakgaleri.domain.model.Role
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Signed-in user for the demo: display name, role and (for guests) the folder
 * they joined. Held in memory only; the process lifetime is enough here.
 */
data class Session(
    val displayName: String,
    val role: Role,
    val folderCode: String? = null,
    val folderId: String? = null,
)

/**
 * Single in-memory source of truth for the current session.
 *
 * Before anyone signs in it falls back to a local viewer, so the gallery screens
 * still work when opened without the entry flow (and in JVM tests).
 */
@Singleton
class SessionStore @Inject constructor() {

    private val _session = MutableStateFlow(DEFAULT)
    val session: StateFlow<Session> = _session.asStateFlow()

    fun current(): Session = _session.value

    fun signIn(session: Session) {
        _session.value = session
    }

    fun signOut() {
        _session.value = DEFAULT
    }

    companion object {
        val DEFAULT = Session(displayName = "Yerel Kullanıcı", role = Role.VIEWER)
    }
}
