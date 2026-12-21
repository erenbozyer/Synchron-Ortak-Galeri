package com.example.ortakgaleri.presentation.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Role

/**
 * Flow 1 — folders: root folder list, folder detail with media, sub-album
 * creation/navigation and "add media from gallery" (upload pipeline).
 *
 * Folder create/delete is admin-only; guests see the folders they joined and can
 * upload media, which is attributed to their session name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    onOpenEvent: () -> Unit = {},
    onOpenTransfer: () -> Unit = {},
    onSignedOut: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val roleLabel = if (state.role == Role.ADMIN) "Yönetici" else "Misafir"
    var newFolderName by remember { mutableStateOf("") }
    var newSubAlbumName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.refreshRoots() }

    val picker = rememberPhotoPicker(
        onError = { error -> viewModel.reportError(error) },
    ) { photo ->
        viewModel.uploadMedia(
            name = photo.name,
            mimeType = photo.mimeType,
            bytes = photo.bytes,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Klasörlerim")
                        Text(
                            text = "${state.currentUserName} · $roleLabel",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenEvent) { Text("Etkinlik") }
                    TextButton(onClick = onOpenTransfer) { Text("Galeri Aktar") }
                    TextButton(
                        onClick = {
                            viewModel.signOut()
                            onSignedOut()
                        },
                    ) { Text("Çıkış") }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
        ) {
            state.message?.let { message ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = message,
                        color = if (state.messageIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.clearMessage() }) { Text("Kapat") }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (state.isBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LinearProgressIndicator(modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text("İşleniyor…", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
            }

            if (!state.inAlbumDetail) {
                FolderListContent(
                    state = state,
                    newFolderName = newFolderName,
                    onNewFolderNameChange = { newFolderName = it },
                    onCreateFolder = {
                        viewModel.createFolder(newFolderName)
                        newFolderName = ""
                    },
                    onOpenAlbum = { viewModel.openAlbum(it) },
                    onDeleteFolder = { viewModel.deleteFolder(it) },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "header") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { viewModel.goBack() }) { Text("← Geri") }
                            Text(
                                text = state.selectedAlbumName,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.isAdmin) {
                                TextButton(
                                    onClick = { viewModel.deleteFolder(state.selectedAlbumId!!) },
                                    enabled = !state.isBusy,
                                ) { Text("Klasörü Sil") }
                            }
                        }
                    }
                    if (state.isAdmin) {
                        item(key = "sub-create") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newSubAlbumName,
                                    onValueChange = { newSubAlbumName = it },
                                    label = { Text("Alt klasör adı") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.createSubAlbum(newSubAlbumName)
                                        newSubAlbumName = ""
                                    },
                                    enabled = !state.isBusy,
                                ) { Text("Alt klasör") }
                            }
                        }
                    }
                    if (state.subAlbums.isNotEmpty()) {
                        item(key = "sub-title") {
                            Text("Alt klasörler", style = MaterialTheme.typography.titleMedium)
                        }
                        items(state.subAlbums, key = { "sub-${it.id}" }) { album ->
                            Card(
                                onClick = { viewModel.openAlbum(album.id) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(album.name, style = MaterialTheme.typography.titleSmall)
                                        Text("${album.mediaCount} medya · ${album.totalSizeBytes} bayt")
                                    }
                                    if (state.isAdmin) {
                                        TextButton(
                                            onClick = { viewModel.deleteFolder(album.id) },
                                            enabled = !state.isBusy,
                                        ) { Text("Sil") }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "media-header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Medya (${state.media.size})", style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = { picker.launch(ImagePickerRequest) },
                                enabled = !state.isBusy,
                            ) { Text("Medya Ekle") }
                        }
                    }
                    if (state.media.isEmpty()) {
                        item(key = "media-empty") {
                            Text("Bu klasörde henüz medya yok.", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        items(state.media, key = { "media-${it.id}" }) { media ->
                            Card(
                                onClick = { viewModel.selectMedia(media) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(media.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${media.mimeType} · ${media.sizeBytes} bayt",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.downloadOriginal(media.id) },
                                        enabled = !state.isBusy,
                                    ) {
                                        Text("Orijinali İndir")
                                    }
                                }
                            }
                        }
                    }
                    state.downloaded?.let { downloaded ->
                        item(key = "downloaded") {
                            Text(
                                text = if (downloaded.viaGallery) {
                                    "Galeriye yazıldı: ${downloaded.location}"
                                } else {
                                    "Uygulama klasörüne indirildi: ${downloaded.location}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }

    state.selectedMedia?.let { media ->
        MediaDetailDialog(media = media, onDismiss = { viewModel.clearSelectedMedia() })
    }
}

/** Bottom-sheet style detail for one photo: name, size and who uploaded it. */
@Composable
private fun MediaDetailDialog(
    media: MediaItem,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(media.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Boyut: ${media.sizeBytes} bayt", style = MaterialTheme.typography.bodyMedium)
                Text("Tür: ${media.mimeType}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Yükleyen: ${media.uploadedBy?.takeIf { it.isNotBlank() } ?: "Bilinmiyor"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        },
    )
}

@Composable
private fun FolderListContent(
    state: GalleryUiState,
    newFolderName: String,
    onNewFolderNameChange: (String) -> Unit,
    onCreateFolder: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (state.isAdmin) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = onNewFolderNameChange,
                    label = { Text("Yeni klasör adı") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = onCreateFolder, enabled = !state.isBusy) { Text("Oluştur") }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (state.rootAlbums.isEmpty()) {
            Text(
                text = if (state.isAdmin) {
                    "Henüz bir klasör yok. Yukarıdan ilk klasörünüzü oluşturun."
                } else {
                    "Henüz bir klasör yok. Yöneticinizin klasör oluşturmasını bekleyin."
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        } else {
            Text(
                "Klasörleriniz (${state.rootAlbums.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.rootAlbums, key = { it.id }) { album ->
                    Card(
                        onClick = { onOpenAlbum(album.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(album.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${album.mediaCount} medya · ${album.totalSizeBytes} bayt",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (state.isAdmin) {
                                    Text(
                                        "Kod: ${album.joinCode}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            if (state.isAdmin) {
                                TextButton(
                                    onClick = { onDeleteFolder(album.id) },
                                    enabled = !state.isBusy,
                                ) { Text("Sil") }
                            }
                        }
                    }
                }
            }
        }
    }
}
