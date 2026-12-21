package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessControlPolicyTest {

    private val policy = AccessControlPolicy()

    @Test
    fun adminMayPerformEveryAction() {
        for (action in AccessAction.entries) {
            assertTrue("Admin should be allowed: $action", policy.canPerform(Role.ADMIN, action))
        }
        assertTrue(policy.canUpload(Role.ADMIN))
        assertTrue(policy.canDownload(Role.ADMIN))
        assertTrue(policy.canDelete(Role.ADMIN))
        assertTrue(policy.canManageMembers(Role.ADMIN))
        assertTrue(policy.canCreateEvent(Role.ADMIN))
    }

    @Test
    fun uploaderCanUploadAndDownloadButCannotDeleteOrManage() {
        assertTrue(policy.canUpload(Role.UPLOADER))
        assertTrue(policy.canDownload(Role.UPLOADER))
        assertFalse(policy.canDelete(Role.UPLOADER))
        assertFalse(policy.canManageMembers(Role.UPLOADER))
        assertFalse(policy.canCreateEvent(Role.UPLOADER))

        policy.requireUpload(Role.UPLOADER)
        policy.requireDownload(Role.UPLOADER)
        val denied = expectThrows<AccessDeniedException> { policy.requireDelete(Role.UPLOADER) }
        assertEquals(AccessAction.DELETE, denied.action)
        assertEquals(Role.UPLOADER, denied.role)
    }

    @Test
    fun viewerCannotUploadOrDelete() {
        assertFalse(policy.canUpload(Role.VIEWER))
        assertFalse(policy.canDelete(Role.VIEWER))
        assertFalse(policy.canManageMembers(Role.VIEWER))
        assertFalse(policy.canCreateEvent(Role.VIEWER))

        val uploadDenied = expectThrows<AccessDeniedException> { policy.requireUpload(Role.VIEWER) }
        assertEquals(AccessAction.UPLOAD, uploadDenied.action)
        assertEquals(Role.VIEWER, uploadDenied.role)

        val deleteDenied = expectThrows<AccessDeniedException> { policy.requireDelete(Role.VIEWER) }
        assertEquals(AccessAction.DELETE, deleteDenied.action)
        assertEquals(Role.VIEWER, deleteDenied.role)
    }

    @Test
    fun viewerCanOnlyDownload() {
        assertTrue(policy.canDownload(Role.VIEWER))
        policy.requireDownload(Role.VIEWER)
    }

    @Test
    fun eventStateGatesPermissionsTogetherWithRole() {
        assertFalse(policy.canUpload(Role.UPLOADER, Scheduled))
        assertTrue(policy.canUpload(Role.UPLOADER, Active))
        assertFalse(policy.canUpload(Role.UPLOADER, Ended))
        assertFalse(policy.canUpload(Role.UPLOADER, Expired))
        assertFalse(policy.canUpload(Role.VIEWER, Active))
        assertFalse(policy.canUpload(Role.ADMIN, Expired))

        assertFalse(policy.canDownload(Role.VIEWER, Scheduled))
        assertTrue(policy.canDownload(Role.VIEWER, Active))
        assertTrue(policy.canDownload(Role.VIEWER, Ended))
        assertFalse(policy.canDownload(Role.VIEWER, Expired))
        assertFalse(policy.canDownload(Role.ADMIN, Expired))
    }

    @Test
    fun requireUploadRejectsUploaderWhenEventStateDisallowsIt() {
        val denied = expectThrows<AccessDeniedException> {
            policy.requireUpload(Role.UPLOADER, Ended)
        }
        assertEquals(AccessAction.UPLOAD, denied.action)
        assertEquals(Role.UPLOADER, denied.role)
    }

    @Test
    fun requireRejectsForbiddenAction() {
        val denied = expectThrows<AccessDeniedException> {
            policy.require(Role.VIEWER, AccessAction.DELETE)
        }
        assertEquals(AccessAction.DELETE, denied.action)
    }
}
