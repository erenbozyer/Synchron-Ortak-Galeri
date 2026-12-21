package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal class LocalDiskAuthService(
    private val rootDir: File,
    private val now: () -> Instant,
) : AuthService {

    private val mutex = Mutex()
    private val sessionFile: File get() = File(rootDir, SESSION_FILE_NAME)

    override suspend fun signInAsGuest(displayName: String, sessionTtl: Duration): BackendSession =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val issuedAt = now()
                val session = BackendSession(
                    userId = "guest-${UUID.randomUUID()}",
                    displayName = displayName,
                    anonymous = true,
                    issuedAt = issuedAt,
                    expiresAt = issuedAt.plus(sessionTtl),
                )
                writeAtomically(sessionFile, encode(session).toByteArray(Charsets.UTF_8))
                session
            }
        }

    override suspend fun currentSession(): BackendSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = sessionFile
            if (!file.isFile) return@withLock null
            val session = decode(file.readText(Charsets.UTF_8))
            when {
                session == null -> null
                session.isExpired(now()) -> {
                    file.delete()
                    null
                }
                else -> session
            }
        }
    }

    override suspend fun signOut() {
        withContext(Dispatchers.IO) {
            mutex.withLock { sessionFile.delete() }
        }
    }

    private fun encode(session: BackendSession): String = buildString {
        append("userId=").append(session.userId).append('\n')
        append("displayName=").append(DiskCodec.encode(session.displayName)).append('\n')
        append("anonymous=").append(session.anonymous).append('\n')
        append("issuedAt=").append(session.issuedAt.toEpochMilli()).append('\n')
        append("expiresAt=").append(session.expiresAt.toEpochMilli()).append('\n')
    }

    private fun decode(text: String): BackendSession? {
        val fields = parseKeyValueLines(text)
        val userId = fields["userId"] ?: return null
        val displayName = fields["displayName"]
            ?.let { runCatching { DiskCodec.decode(it) }.getOrNull() }
            ?: return null
        val anonymous = fields["anonymous"]?.toBooleanStrictOrNull() ?: return null
        val issuedAt = fields["issuedAt"]?.toLongOrNull() ?: return null
        val expiresAt = fields["expiresAt"]?.toLongOrNull() ?: return null
        return BackendSession(
            userId = userId,
            displayName = displayName,
            anonymous = anonymous,
            issuedAt = Instant.ofEpochMilli(issuedAt),
            expiresAt = Instant.ofEpochMilli(expiresAt),
        )
    }

    private companion object {
        const val SESSION_FILE_NAME = "session.txt"
    }
}
