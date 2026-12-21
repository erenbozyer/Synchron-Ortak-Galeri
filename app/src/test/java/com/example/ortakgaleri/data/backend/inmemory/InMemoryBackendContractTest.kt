package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.BackendFactoryContractTest
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.MediaStorageContractTest

/** Runs the shared [MediaStorageContractTest] against the in-memory family. */
class InMemoryMediaStorageContractTest : MediaStorageContractTest() {
    override fun createStorage(): MediaStorage = InMemoryBackendFactory(clock).storage()
}

/** Runs the shared [BackendFactoryContractTest] against the in-memory family. */
class InMemoryBackendFamilyContractTest : BackendFactoryContractTest() {
    override fun createFactory(): InMemoryBackendFactory = InMemoryBackendFactory(clock)
}
