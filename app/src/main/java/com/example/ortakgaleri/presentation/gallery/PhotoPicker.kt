package com.example.ortakgaleri.presentation.gallery

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Bytes and metadata read from a gallery/photo-picker selection. */
data class PickedPhoto(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
)

/** The image-only Photo Picker request used by the upload buttons. */
val ImagePickerRequest: PickVisualMediaRequest =
    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

/**
 * Wires the Android Photo Picker (`PickVisualMedia`, no storage permission
 * needed) to a callback with the original bytes, display name and mime type.
 * The original bytes are passed through untouched to the upload pipeline.
 */
@Composable
fun rememberPhotoPicker(
    onError: (String) -> Unit = {},
    onPicked: (PickedPhoto) -> Unit,
): androidx.activity.result.ActivityResultLauncher<PickVisualMediaRequest> {
    val resolver = LocalContext.current.contentResolver
    return rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            onError("Seçilen görsel okunamadı")
            return@rememberLauncherForActivityResult
        }
        if (bytes.isEmpty()) {
            onError("Seçilen görsel boş")
            return@rememberLauncherForActivityResult
        }

        val mimeType = resolver.getType(uri) ?: "image/jpeg"
        val displayName = queryDisplayName(resolver, uri) ?: defaultFileName(mimeType)
        onPicked(PickedPhoto(name = displayName, mimeType = mimeType, bytes = bytes))
    }
}

private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

private fun defaultFileName(mimeType: String): String = when (mimeType.lowercase()) {
    "image/png" -> "photo.png"
    "image/webp" -> "photo.webp"
    "image/heic" -> "photo.heic"
    "image/heif" -> "photo.heif"
    else -> "photo.jpg"
}
