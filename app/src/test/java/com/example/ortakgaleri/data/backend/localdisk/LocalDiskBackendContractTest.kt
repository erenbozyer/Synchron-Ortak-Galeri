package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.BackendFactoryContractTest
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.MediaStorageContractTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Runs the shared [MediaStorageContractTest] against the local-disk family. */
class LocalDiskMediaStorageContractTest : MediaStorageContractTest() {

    @get:Rule
    val tempFolder = TemporaryFolder()

    override fun createStorage(): MediaStorage =
        LocalDiskBackendFactory(tempFolder.newFolder(), clock).storage()
}

/** Runs the shared [BackendFactoryContractTest] against the local-disk family. */
class LocalDiskBackendFamilyContractTest : BackendFactoryContractTest() {

    @get:Rule
    val tempFolder = TemporaryFolder()

    override fun createFactory(): LocalDiskBackendFactory =
        LocalDiskBackendFactory(tempFolder.newFolder(), clock)
}
