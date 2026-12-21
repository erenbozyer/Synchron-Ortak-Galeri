package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.Album
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderCodeStoreTest {

    private val store = FolderCodeStore()

    @Test
    fun `code for a folder is always six digits and stable`() {
        val album = Album("album-42", "Gezi")
        val code = store.codeFor(album.id)
        assertTrue(Regex("\\d{6}").matches(code))
        assertEquals(code, store.codeFor("album-42"))
    }

    @Test
    fun `resolve finds the matching folder and rejects unknown codes`() {
        val first = Album("a", "A")
        val second = Album("b", "B")
        val albums = listOf(first, second)

        val code = store.codeFor(second.id)
        assertEquals(second, store.resolve(code, albums))
        assertNull(store.resolve("not-a-code", albums))
        assertNull(store.resolve("", albums))

        val unused = (0..9).map { "00000$it" }
            .first { candidate -> albums.none { store.codeFor(it.id) == candidate } }
        assertNull(store.resolve(unused, albums))
    }
}
