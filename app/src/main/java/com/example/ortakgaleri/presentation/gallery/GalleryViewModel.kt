package com.example.ortakgaleri.presentation.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ortakgaleri.data.repository.DownloadedOriginal
import com.example.ortakgaleri.data.repository.FolderCodeStore
import com.example.ortakgaleri.data.repository.FolderEventStream
import com.example.ortakgaleri.data.repository.OriginalMediaDownloader
import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.repository.GalleryRepository
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.usecase.CreateSpaceRequest
import com.example.ortakgaleri.domain.usecase.CreateSpaceUseCase
import com.example.ortakgaleri.domain.usecase.UploadMediaUseCase
import com.example.ortakgaleri.presentation.entry.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Summary of an album/folder for the folder list and sub-album list. */
data class AlbumSummary(
    val id: String,
    val name: String,
    val mediaCount: Int,
    val totalSizeBytes: Long,
    val joinCode: String = "",
)

/** Single source of truth for the folders/detail/upload/download screens. */
data class GalleryUiState(
    val rootAlbums: List<AlbumSummary> = emptyList(),
    val selectedAlbumId: String? = null,
    val selectedAlbumName: String = "",
    val subAlbums: List<AlbumSummary> = emptyList(),
    val media: List<MediaItem> = emptyList(),
    val isBusy: Boolean = false,
    val downloaded: DownloadedOriginal? = null,
    val message: String? = null,
    val messageIsError: Boolean = false,
    /** Display name of the signed-in user; also written to `MediaItem.uploadedBy`. */
    val currentUserName: String = "",
    /** Role of the signed-in user; folder create/delete is admin-only. */
    val role: Role = Role.VIEWER,
    /** Media whose detail sheet is open; `null` when closed. */
    val selectedMedia: MediaItem? = null,
) {
    val inAlbumDetail: Boolean get() = selectedAlbumId != null
    val isAdmin: Boolean get() = role == Role.ADMIN
}

/**
 * Folders flow + gallery pick/upload/second-session visibility/download.
 *
 * State is exposed as a [StateFlow]; realtime updates arrive through
 * [FolderEventStream] (which merges the local `Subject.asFlow()` channel and
 * the backend realtime topic). Both flows only reload from the repositories,
 * so duplicate/out-of-order events are idempotent.
 */
@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val mediaRepository: MediaRepository,
    private val createSpaceUseCase: CreateSpaceUseCase,
    private val uploadMediaUseCase: UploadMediaUseCase,
    private val folderEventStream: FolderEventStream,
    private val downloader: OriginalMediaDownloader,
    private val sessionStore: SessionStore,
    private val folderCodeStore: FolderCodeStore,
) : ViewModel() {

    private val session = sessionStore.current()

    private val _uiState = MutableStateFlow(
        GalleryUiState(
            currentUserName = session.displayName,
            role = session.role,
        ),
    )
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val folderStack = ArrayDeque<String>()
    private var observationJob: Job? = null

    init {
        refreshRoots()
        // A guest joins a specific folder through its code; open it straight away.
        session.folderId?.let { openAlbum(it) }
    }

    /** Re-reads the root album list from the repository. */
    fun refreshRoots() {
        val roots = galleryRepository.rootAlbums().map(::summarize)
        _uiState.update { it.copy(rootAlbums = roots) }
    }

    /** Opens an album detail: sub-albums + media + live observation of the folder. */
    fun openAlbum(albumId: String) {
        val album = galleryRepository.findAlbum(albumId)
        if (album == null) {
            _uiState.update { it.copy(message = "Klasör bulunamadı: $albumId", messageIsError = true) }
            return
        }
        if (folderStack.lastOrNull() != albumId) {
            folderStack.addLast(albumId)
        }
        loadAlbumDetail(album)
        observeFolder(albumId)
    }

    /** Goes back to the parent album, or to the root list when at the top. */
    fun goBack() {
        if (folderStack.size > 1) {
            folderStack.removeLast()
            val parentId = folderStack.last()
            val parent = galleryRepository.findAlbum(parentId)
            if (parent != null) {
                loadAlbumDetail(parent)
                observeFolder(parent.id)
                return
            }
        }
        folderStack.clear()
        observationJob?.cancel()
        observationJob = null
        _uiState.update {
            it.copy(
                selectedAlbumId = null,
                selectedAlbumName = "",
                subAlbums = emptyList(),
                media = emptyList(),
                downloaded = null,
            )
        }
        refreshRoots()
    }

    /** Creates a root folder (when [parentId] is null) or a sub-album. Admin only. */
    fun createFolder(name: String, parentId: String? = null) {
        if (!_uiState.value.isAdmin) {
            _uiState.update { it.copy(message = ADMIN_ONLY_MESSAGE, messageIsError = true) }
            return
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(message = "Klasör adı boş olamaz", messageIsError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, messageIsError = false) }
            val result = runCatching {
                createSpaceUseCase.execute(
                    CreateSpaceRequest.Folder(name = trimmed, parentId = parentId),
                )
            }
            result.fold(
                onSuccess = {
                    refreshRoots()
                    val selected = _uiState.value.selectedAlbumId
                    if (selected != null && selected == parentId) {
                        reloadSelectedAlbum()
                    }
                    _uiState.update {
                        it.copy(isBusy = false, message = "Klasör oluşturuldu: $trimmed", messageIsError = false)
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = error.message ?: "Klasör oluşturulamadı",
                            messageIsError = true,
                        )
                    }
                },
            )
        }
    }

    /** Adds an album under the currently selected album. */
    fun createSubAlbum(name: String) {
        val parentId = _uiState.value.selectedAlbumId
        if (parentId == null) {
            _uiState.update { it.copy(message = "Alt klasör için önce bir klasör açın", messageIsError = true) }
            return
        }
        createFolder(name, parentId)
    }

    /**
     * Deletes a folder (and its sub-folders) from the album tree. Admin only;
     * guests get an error message and nothing changes.
     */
    fun deleteFolder(albumId: String) {
        if (!_uiState.value.isAdmin) {
            _uiState.update { it.copy(message = ADMIN_ONLY_MESSAGE, messageIsError = true) }
            return
        }
        val album = galleryRepository.findAlbum(albumId)
        if (album == null) {
            _uiState.update { it.copy(message = "Klasör bulunamadı: $albumId", messageIsError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, messageIsError = false) }
            val result = runCatching { galleryRepository.deleteAlbum(albumId) }
            result.fold(
                onSuccess = {
                    if (folderStack.contains(albumId)) {
                        // Deleted the folder (or an ancestor) that is currently open: back to the root list.
                        folderStack.clear()
                        observationJob?.cancel()
                        observationJob = null
                        _uiState.update {
                            it.copy(
                                selectedAlbumId = null,
                                selectedAlbumName = "",
                                subAlbums = emptyList(),
                                media = emptyList(),
                                downloaded = null,
                            )
                        }
                    }
                    refreshRoots()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedMedia = null,
                            message = "Klasör silindi: ${album.name}",
                            messageIsError = false,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = error.message ?: "Klasör silinemedi",
                            messageIsError = true,
                        )
                    }
                },
            )
        }
    }

    /** Opens the detail sheet for one media item. */
    fun selectMedia(media: MediaItem) {
        _uiState.update { it.copy(selectedMedia = media) }
    }

    /** Closes the media detail sheet. */
    fun clearSelectedMedia() {
        _uiState.update { it.copy(selectedMedia = null) }
    }

    /**
     * Uploads one picked image into the selected (or explicitly given) folder.
     * The upload use case persists metadata, runs the decorator pipeline and
     * notifies both the local Subject and the backend realtime topic.
     */
    fun uploadMedia(
        name: String,
        mimeType: String,
        bytes: ByteArray,
        folderId: String? = _uiState.value.selectedAlbumId,
        uploadedBy: String? = null,
    ) {
        val targetId = folderId
        if (targetId == null) {
            _uiState.update { it.copy(message = "Yükleme için bir klasör seçin", messageIsError = true) }
            return
        }
        if (bytes.isEmpty()) {
            _uiState.update { it.copy(message = "Seçilen görsel boş", messageIsError = true) }
            return
        }
        // Attribution defaults to the signed-in user's display name.
        val author = uploadedBy?.takeIf { it.isNotBlank() }
            ?: _uiState.value.currentUserName.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, messageIsError = false) }
            val result = runCatching {
                val album = galleryRepository.findAlbum(targetId)
                val space = FolderSpace(
                    id = targetId,
                    name = album?.name ?: targetId,
                )
                uploadMediaUseCase.execute(
                    space = space,
                    name = name.ifBlank { "photo.jpg" },
                    bytes = bytes,
                    mimeType = mimeType.ifBlank { "image/jpeg" },
                    uploadedBy = author,
                )
            }
            result.fold(
                onSuccess = { uploaded ->
                    refreshRoots()
                    if (_uiState.value.selectedAlbumId == targetId) {
                        reloadSelectedAlbum()
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = "Yüklendi: ${uploaded.media.name}",
                            messageIsError = false,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = error.message ?: "Yükleme başarısız",
                            messageIsError = true,
                        )
                    }
                },
            )
        }
    }

    /** Loads and exports the original media bytes (MediaStore first, app folder fallback). */
    fun downloadOriginal(mediaId: String) {
        val item = _uiState.value.media.firstOrNull { it.id == mediaId }
            ?: mediaRepository.findById(mediaId)
        if (item == null) {
            _uiState.update { it.copy(message = "Medya bulunamadı: $mediaId", messageIsError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, messageIsError = false) }
            val result = runCatching { downloader.download(item) }
            result.fold(
                onSuccess = { downloaded ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            downloaded = downloaded,
                            message = if (downloaded.viaGallery) {
                                "Orijinal galeriye kaydedildi"
                            } else {
                                "Orijinal uygulama klasörüne indirildi"
                            },
                            messageIsError = false,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            message = error.message ?: "İndirme başarısız",
                            messageIsError = true,
                        )
                    }
                },
            )
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, messageIsError = false) }
    }

    /** Clears the in-memory session; navigation returns to the entry screen. */
    fun signOut() {
        sessionStore.signOut()
    }

    /** Surfaces a user-facing error from the UI layer (e.g. photo picker I/O failure). */
    fun reportError(message: String) {
        _uiState.update { it.copy(message = message, messageIsError = true) }
    }

    private fun loadAlbumDetail(album: Album) {
        val media = mediaRepository.findBySpace(album.id)
        val children = album.children.filterIsInstance<Album>().map(::summarize)
        _uiState.update {
            it.copy(
                selectedAlbumId = album.id,
                selectedAlbumName = album.name,
                subAlbums = children,
                media = media,
                message = null,
                messageIsError = false,
            )
        }
    }

    private fun reloadSelectedAlbum() {
        val albumId = _uiState.value.selectedAlbumId ?: return
        val album = galleryRepository.findAlbum(albumId) ?: return
        loadAlbumDetail(album)
    }

    private fun observeFolder(albumId: String) {
        observationJob?.cancel()
        observationJob = viewModelScope.launch {
            folderEventStream.observe(albumId).collect {
                if (_uiState.value.selectedAlbumId == albumId) {
                    val album = galleryRepository.findAlbum(albumId)
                    if (album != null) loadAlbumDetail(album)
                }
            }
        }
    }

    private fun summarize(album: Album): AlbumSummary {
        val media = mediaRepository.findBySpace(album.id)
        val childCount = album.children.sumOf { it.mediaCount() }
        val childSize = album.children.sumOf { it.totalSizeBytes() }
        return AlbumSummary(
            id = album.id,
            name = album.name,
            mediaCount = childCount + media.size,
            totalSizeBytes = childSize + media.sumOf { it.sizeBytes },
            joinCode = folderCodeStore.codeFor(album.id),
        )
    }

    private companion object {
        const val ADMIN_ONLY_MESSAGE = "Bu işlem için yönetici yetkisi gerekir"
    }
}
