package com.example.ortakgaleri.presentation.entry

import com.example.ortakgaleri.data.repository.FolderCodeStore
import com.example.ortakgaleri.data.repository.LocalGalleryRepository
import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EntryViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val codes = FolderCodeStore()

    private fun fixture(): Triple<LocalGalleryRepository, SessionStore, EntryViewModel> {
        val repo = LocalGalleryRepository(tempFolder.newFolder())
        val sessions = SessionStore()
        return Triple(repo, sessions, EntryViewModel(sessions, repo, codes))
    }

    @Test
    fun `admin signs in with the demo password`() {
        val (_, sessions, vm) = fixture()
        vm.selectMode(EntryMode.ADMIN)
        vm.onAdminNameChange("  Deniz  ")
        vm.onAdminPasswordChange("1234")
        vm.signInAsAdmin()

        assertTrue(vm.uiState.value.signedIn)
        assertNull(vm.uiState.value.error)
        assertEquals(Session("Deniz", Role.ADMIN), sessions.current())
    }

    @Test
    fun `admin with wrong password gets an error and stays signed out`() {
        val (_, sessions, vm) = fixture()
        vm.selectMode(EntryMode.ADMIN)
        vm.onAdminNameChange("Deniz")
        vm.onAdminPasswordChange("0000")
        vm.signInAsAdmin()

        assertFalse(vm.uiState.value.signedIn)
        assertTrue(vm.uiState.value.error!!.contains("Şifre hatalı"))
        assertEquals(SessionStore.DEFAULT, sessions.current())
    }

    @Test
    fun `quick admin demo signs in as Demo Yonetici in one step`() {
        val (_, sessions, vm) = fixture()
        vm.quickAdminDemo()

        assertTrue(vm.uiState.value.signedIn)
        val session = sessions.current()
        assertEquals("Demo Yönetici", session.displayName)
        assertEquals(Role.ADMIN, session.role)
    }

    @Test
    fun `guest joins a folder with its six digit code`() {
        val (repo, sessions, vm) = fixture()
        repo.saveAlbum(Album("folder-1", "Kamp"))
        val code = codes.codeFor("folder-1")
        assertEquals(6, code.length)

        vm.selectMode(EntryMode.GUEST)
        vm.onGuestNameChange("Ayşe")
        vm.onGuestCodeChange("abc$code-9999")
        assertEquals(code, vm.uiState.value.guestCode)
        vm.joinAsGuest()

        assertTrue(vm.uiState.value.signedIn)
        assertNull(vm.uiState.value.error)
        assertEquals(
            Session("Ayşe", Role.VIEWER, folderCode = code, folderId = "folder-1"),
            sessions.current(),
        )
    }

    @Test
    fun `guest with an invalid code gets an error and stays signed out`() {
        val (repo, sessions, vm) = fixture()
        repo.saveAlbum(Album("folder-1", "Kamp"))
        val wrong = if (codes.codeFor("folder-1") == "000000") "000001" else "000000"

        vm.selectMode(EntryMode.GUEST)
        vm.onGuestNameChange("Ayşe")
        vm.onGuestCodeChange(wrong)
        vm.joinAsGuest()

        assertFalse(vm.uiState.value.signedIn)
        assertTrue(vm.uiState.value.error!!.contains("Geçersiz"))
        assertEquals(SessionStore.DEFAULT, sessions.current())
    }

    @Test
    fun `guest code input keeps digits only and at most six`() {
        val (_, _, vm) = fixture()
        vm.onGuestCodeChange("12a3456789")
        assertEquals("123456", vm.uiState.value.guestCode)
    }
}
