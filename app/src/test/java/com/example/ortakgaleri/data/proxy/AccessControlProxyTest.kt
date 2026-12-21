package com.example.ortakgaleri.data.proxy

import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.strategy.AccessAction
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy
import com.example.ortakgaleri.domain.strategy.AccessDeniedException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessControlProxyTest {

    private class RecordingStorage : com.example.ortakgaleri.domain.port.MediaStorage {
        val calls = mutableListOf<String>()
        override fun upload(key: String, bytes: ByteArray): String {
            calls += "upload:$key"
            return key
        }

        override fun download(key: String): ByteArray {
            calls += "download:$key"
            return byteArrayOf(1)
        }

        override fun delete(key: String) {
            calls += "delete:$key"
        }

        override fun exists(key: String): Boolean {
            calls += "exists:$key"
            return true
        }
    }

    private fun assertDenied(action: AccessAction, block: () -> Unit) {
        val ex = assertThrows(AccessDeniedException::class.java) { block() }
        assertEquals(action, ex.action)
    }

    @Test
    fun viewer_canDownloadButCannotUploadOrDelete() {
        val storage = RecordingStorage()
        val proxy = AccessControlProxy(storage, Role.VIEWER, policy = AccessControlPolicy())

        assertTrue(proxy.canDownload())
        assertFalse(proxy.canUpload())
        assertFalse(proxy.canDelete())
        assertTrue(proxy.exists("k"))
        assertArrayEquals(byteArrayOf(1), proxy.download("k"))
        assertDenied(AccessAction.UPLOAD) { proxy.upload("k", byteArrayOf(1)) }
        assertDenied(AccessAction.DELETE) { proxy.delete("k") }
        assertEquals(listOf("exists:k", "download:k"), storage.calls)
    }

    @Test
    fun uploader_canUploadAndDownload_butCannotDelete() {
        val storage = RecordingStorage()
        val proxy = AccessControlProxy(storage, Role.UPLOADER)

        assertEquals("k", proxy.upload("k", byteArrayOf(1)))
        assertArrayEquals(byteArrayOf(1), proxy.download("k"))
        assertDenied(AccessAction.DELETE) { proxy.delete("k") }
        assertEquals(listOf("upload:k", "download:k"), storage.calls)
    }

    @Test
    fun admin_canDoEverything() {
        val storage = RecordingStorage()
        val proxy = AccessControlProxy(storage, Role.ADMIN)

        assertEquals("k", proxy.upload("k", byteArrayOf(1)))
        assertArrayEquals(byteArrayOf(1), proxy.download("k"))
        proxy.delete("k")
        assertEquals(listOf("upload:k", "download:k", "delete:k"), storage.calls)
    }

    @Test
    fun eventState_isCombinedWithRole() {
        val storage = RecordingStorage()
        val activeViewer = AccessControlProxy(storage, Role.VIEWER, Active)
        assertTrue(activeViewer.canDownload())
        assertDenied(AccessAction.UPLOAD) { activeViewer.upload("k", byteArrayOf(1)) }

        val expiredAdmin = AccessControlProxy(storage, Role.ADMIN, Expired)
        assertFalse(expiredAdmin.canDownload())
        assertFalse(expiredAdmin.canUpload())
        assertDenied(AccessAction.DOWNLOAD) { expiredAdmin.download("k") }
        assertDenied(AccessAction.UPLOAD) { expiredAdmin.upload("k", byteArrayOf(1)) }
        // Silme EventState'ten bağımsız rol kontrolü; ama proxy yine de rol yetkisi ister.
        expiredAdmin.delete("k")
        assertTrue(storage.calls.contains("delete:k"))

        val endedUploader = AccessControlProxy(storage, Role.UPLOADER, Ended)
        assertTrue(endedUploader.canDownload())
        assertFalse(endedUploader.canUpload())
        assertDenied(AccessAction.UPLOAD) { endedUploader.upload("k", byteArrayOf(1)) }
        assertArrayEquals(byteArrayOf(1), endedUploader.download("k"))
    }

    @Test
    fun withRole_sharesDelegateAndPolicy() {
        val storage = RecordingStorage()
        val viewer = AccessControlProxy(storage, Role.VIEWER)
        val admin = viewer.withRole(Role.ADMIN)
        assertEquals(Role.ADMIN, admin.role)
        assertEquals("k", admin.upload("k", byteArrayOf(1)))
    }
}
