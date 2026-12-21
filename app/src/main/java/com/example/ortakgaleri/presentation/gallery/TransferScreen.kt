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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Flow 3 — transfer: pick a folder, pick an image from the device gallery,
 * upload through the decorator pipeline, see it appear through the realtime
 * folder stream (also in another session), then download the original.
 *
 * This screen uses its own `GalleryViewModel` (own NavBackStackEntry scope), so
 * opening it after uploading in [GalleryScreen] exercises the second-session
 * visibility path through the persisted repositories + realtime stream.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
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
                title = { Text("Galeriden Yükle") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("← Geri") }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.message?.let { message ->
                item(key = "message") {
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
                }
            }
            if (state.isBusy) {
                item(key = "busy") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LinearProgressIndicator(modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("İşleniyor…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (!state.inAlbumDetail) {
                item(key = "header") {
                    Text("Yükleme yapılacak klasörü seçin", style = MaterialTheme.typography.titleMedium)
                }
                if (state.rootAlbums.isEmpty()) {
                    item(key = "empty") {
                        Text("Önce Klasörler ekranından bir klasör oluşturun.")
                    }
                }
                items(state.rootAlbums, key = { "folder-${it.id}" }) { album ->
                    Card(
                        onClick = { viewModel.openAlbum(album.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(album.name, style = MaterialTheme.typography.titleMedium)
                            Text("${album.mediaCount} medya", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                item(key = "header") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { viewModel.goBack() }) { Text("← Klasörler") }
                        Text(
                            state.selectedAlbumName,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                item(key = "pick") {
                    Button(
                        onClick = { picker.launch(ImagePickerRequest) },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Galeriden Seç ve Yükle") }
                }
                item(key = "media-title") {
                    Text(
                        "Klasördeki medya (canlı · ${state.media.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (state.media.isEmpty()) {
                    item(key = "media-empty") { Text("Henüz medya yok.") }
                } else {
                    items(state.media, key = { "media-${it.id}" }) { media ->
                        Card(modifier = Modifier.fillMaxWidth()) {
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
                                Spacer(Modifier.width(8.dp))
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
                item(key = "spacer") { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}
