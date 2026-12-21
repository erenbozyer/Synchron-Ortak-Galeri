package com.example.ortakgaleri.data.backend

/**
 * Abstract Factory for a coherent family of backend services.
 *
 * One factory instance produces the four service families that belong together:
 * [AuthService], [MediaStorage], [RealtimeChannel] and [RemoteDataSource].
 * Swapping the whole backend means swapping the factory (and its Hilt binding)
 * — callers never mix services from two families.
 *
 * Concrete families:
 *  - [com.example.ortakgaleri.data.backend.inmemory.InMemoryBackendFactory] — tests / offline demo
 *  - [com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory] — on-device demo family
 *
 * Contract tests ([com.example.ortakgaleri.data.backend.MediaStorageContractTest] and
 * `BackendFactoryContractTest`) are applied to every family, so a new family (e.g. Supabase)
 * is only accepted when it passes the same suite.
 *
 * Integration note: the roadmap (§4) lists `MediaStorage` among the `:domain` ports.
 * While the domain ports are being written in parallel, this package keeps its own
 * minimal contracts so the backend layer compiles and is proven by tests. Domain objects
 * are referenced only through `java.time` types here; reconciling with `domain.port.*`
 * is a matter of replacing these interfaces (or adapting them) in one place.
 */
interface BackendFactory {

    /** Human-readable family identifier, e.g. "inmemory" or "localdisk". */
    val familyName: String

    fun auth(): AuthService

    fun storage(): MediaStorage

    fun realtime(): RealtimeChannel

    fun remote(): RemoteDataSource
}
