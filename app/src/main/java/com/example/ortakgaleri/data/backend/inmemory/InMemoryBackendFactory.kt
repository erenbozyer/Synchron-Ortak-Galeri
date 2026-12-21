package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendFactory
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RemoteDataSource
import java.time.Instant

/**
 * In-memory backend family (test / offline use). Nothing touches disk or network;
 * all state is lost when the factory is garbage-collected.
 *
 * @param now time source for upload timestamps, session expiry and event timestamps.
 *            Tests inject a controllable clock to exercise expiry without sleeping.
 */
class InMemoryBackendFactory(
    private val now: () -> Instant = { Instant.now() },
) : BackendFactory {

    override val familyName: String = "inmemory"

    private val authService: AuthService by lazy { InMemoryAuthService(now) }
    private val mediaStorage: MediaStorage by lazy { InMemoryMediaStorage(now) }
    private val realtimeChannel: RealtimeChannel by lazy { InMemoryRealtimeChannel(now) }
    private val remoteDataSource: RemoteDataSource by lazy { InMemoryRemoteDataSource() }

    override fun auth(): AuthService = authService

    override fun storage(): MediaStorage = mediaStorage

    override fun realtime(): RealtimeChannel = realtimeChannel

    override fun remote(): RemoteDataSource = remoteDataSource
}
