package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendFactory
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RemoteDataSource
import java.io.File
import java.time.Instant

/**
 * Local-disk backend family: the demo family that survives process death and works offline.
 *
 * Everything lives under [rootDir] (on Android: `filesDir/backend`), split per service:
 * ```
 * rootDir/
 *   auth/session.txt            guest session
 *   media/<space>/<media>/      data.bin + meta.txt       (MediaStorage)
 *   realtime/<topic>.log        event journal             (RealtimeChannel)
 *   remote/records.tsv          media index               (RemoteDataSource)
 * ```
 *
 * A new factory pointed at the same directory sees everything the previous one stored;
 * that persistence is part of the shared contract tests.
 */
class LocalDiskBackendFactory(
    private val rootDir: File,
    private val now: () -> Instant = { Instant.now() },
) : BackendFactory {

    override val familyName: String = "localdisk"

    private val authService: AuthService by lazy { LocalDiskAuthService(File(rootDir, "auth"), now) }
    private val mediaStorage: MediaStorage by lazy { LocalDiskMediaStorage(File(rootDir, "media"), now) }
    private val realtimeChannel: RealtimeChannel by lazy { LocalDiskRealtimeChannel(File(rootDir, "realtime"), now) }
    private val remoteDataSource: RemoteDataSource by lazy { LocalDiskRemoteDataSource(File(rootDir, "remote")) }

    override fun auth(): AuthService = authService

    override fun storage(): MediaStorage = mediaStorage

    override fun realtime(): RealtimeChannel = realtimeChannel

    override fun remote(): RemoteDataSource = remoteDataSource
}
