package com.example.ortakgaleri.di

import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendFactory
import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackendModuleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `default backend family is local disk under the app files directory`() = runTest {
        val filesDirProvider = AppFilesDirProvider { tempFolder.root }

        val factory = BackendModule.provideBackendFactory(filesDirProvider)

        assertTrue(factory is LocalDiskBackendFactory)
        val key = MediaKey("space-alpha", "m1")
        factory.storage().put(key, byteArrayOf(1, 2, 3), "image/jpeg")
        assertTrue(File(tempFolder.root, "${BackendModule.BACKEND_DIR}/media").isDirectory)
        assertArrayEquals(byteArrayOf(1, 2, 3), LocalDiskBackendFactory(File(tempFolder.root, BackendModule.BACKEND_DIR)).storage().get(key))
    }

    @Test
    fun `each service is provided from the bound backend factory`() {
        val factory = mockk<BackendFactory>()
        val auth = mockk<AuthService>()
        val storage = mockk<MediaStorage>()
        val realtime = mockk<RealtimeChannel>()
        val remote = mockk<RemoteDataSource>()
        every { factory.auth() } returns auth
        every { factory.storage() } returns storage
        every { factory.realtime() } returns realtime
        every { factory.remote() } returns remote

        assertSame(auth, BackendModule.provideAuthService(factory))
        assertSame(storage, BackendModule.provideMediaStorage(factory))
        assertSame(realtime, BackendModule.provideRealtimeChannel(factory))
        assertSame(remote, BackendModule.provideRemoteDataSource(factory))
    }
}
