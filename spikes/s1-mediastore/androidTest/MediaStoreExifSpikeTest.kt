package com.example.ortakgaleri.spike

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * S1 — MediaStore / EXIF spike (T1b.1 / G1.3).
 *
 * DİKKAT: Bu dosya bu makinede DERLENMEDİ ve ÇALIŞTIRILMADI (Android SDK/cihaz yok).
 * Cihaz bağlanınca geçici olarak app/src/androidTest/java/... altına kopyalanır,
 * gerekli izinler verilir ve instrumentation testi olarak koşulur:
 *
 *   adb shell pm grant com.example.ortakgaleri android.permission.ACCESS_MEDIA_LOCATION
 *   adb shell pm grant com.example.ortakgaleri android.permission.READ_MEDIA_IMAGES   # API 33+
 *   # API 29-32: READ_EXTERNAL_STORAGE
 *
 * Fixture'lar /sdcard/Pictures/S1Spike/ altına itilip MediaStore taranmalıdır
 * (bkz. docs/spikes/mediastore.md §4). Sonuçlar Logcat "S1Spike" etiketiyle ve
 * filesDir/s1_spike_report.txt içinde toplanır.
 */
@RunWith(AndroidJUnit4::class)
class MediaStoreExifSpikeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val report = StringBuilder()

    private fun log(line: String) {
        report.appendLine(line)
        android.util.Log.i("S1Spike", line)
    }

    private fun flushReport() {
        log("device=${Build.MANUFACTURER} ${Build.MODEL} sdk=${Build.VERSION.SDK_INT}")
        File(context.filesDir, "s1_spike_report.txt").writeText(report.toString())
    }

    // ---------------------------------------------------------------- helpers

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun readAll(uri: Uri): ByteArray {
        val out = ByteArrayOutputStream()
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.copyTo(out)
        } ?: error("openInputStream null: $uri")
        return out.toByteArray()
    }

    private fun readAllRequireOriginal(uri: Uri): ByteArray {
        val original = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.setRequireOriginal(uri)
        } else uri
        return readAll(original)
    }

    private fun findMedia(displayName: String): Uri? {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME),
            "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
            arrayOf(displayName),
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return android.content.ContentUris.withAppendedId(collection, id)
            }
        }
        return null
    }

    private fun dumpExif(label: String, uri: Uri) {
        try {
            val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            if (exif == null) {
                log("$label: exif=null (stream yok)")
                return
            }
            val latLong = exif.latLong
            log(
                "$label: gps=${latLong?.joinToString(",") ?: "YOK"} " +
                    "gpsAttr=${exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)}/" +
                    "${exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)} " +
                    "dto=${exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)} " +
                    "orientation=${exif.getAttribute(ExifInterface.TAG_ORIENTATION)} " +
                    "size=${exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH)}x" +
                    "${exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH)}"
            )
        } catch (t: Throwable) {
            log("$label: EXIF HATA ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun exifFromBytes(label: String, bytes: ByteArray) {
        try {
            val exif = ExifInterface(bytes.inputStream())
            log(
                "$label(bytes): gps=${exif.latLong?.joinToString(",") ?: "YOK"} " +
                    "dto=${exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)} " +
                    "sha256=${sha256(bytes)} bytes=${bytes.size}"
            )
        } catch (t: Throwable) {
            log("$label(bytes): EXIF HATA ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * Photo Picker URI'si kullanıcı etkileşimiyle üretilir. Manuel adımda elde edilen URI
     * instrumentation argümanı ile verilir:
     *   -Pandroid.testInstrumentationRunnerArguments.pickerUri=content://...
     * veya test içinde loglanan bir URI değeriyle bu fonksiyon çağrılır.
     */
    private fun inspectPickerUri(uri: Uri) {
        log("pickerUri=$uri scheme=${uri.scheme} authority=${uri.authority}")
        try {
            dumpExif("pickerExif", uri)
        } catch (t: Throwable) {
            log("pickerExif HATA ${t.javaClass.simpleName}: ${t.message}")
        }
        try {
            val bytes = readAll(uri)
            exifFromBytes("pickerCopy", bytes)
        } catch (t: Throwable) {
            log("pickerCopy HATA ${t.javaClass.simpleName}: ${t.message}")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val original = MediaStore.setRequireOriginal(uri)
                val bytes = readAll(original)
                log("pickerRequireOriginal: OK sha256=${sha256(bytes)}")
            } catch (t: Throwable) {
                log("pickerRequireOriginal: HATA ${t.javaClass.simpleName}: ${t.message}")
            }
        }
    }

    // ---------------------------------------------------------------- tests

    /** S1-a1/a2 + S1-b1/b2: klasik MediaStore URI'si, GPS/DateTimeOriginal, kopya SHA-256. */
    @Test
    fun classicMediaStoreUri_readExifAndByteCopy() {
        val name = "s1_gps.jpg"
        val uri = findMedia(name)
        log("S1-a1/a2 media=$name uri=$uri")
        if (uri == null) {
            log("S1-a1/a2 ATLANDI: $name MediaStore'da yok (önce fixture'ı itip tarayın)")
            flushReport()
            return
        }
        dumpExif("S1-a1 noPermission/raw", uri)
        try {
            dumpExif("S1-a2 requireOriginal", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                MediaStore.setRequireOriginal(uri) else uri)
        } catch (t: Throwable) {
            log("S1-a2 requireOriginal HATA ${t.javaClass.simpleName}: ${t.message}")
        }

        val plain = readAll(uri)
        val original = try { readAllRequireOriginal(uri) } catch (t: Throwable) {
            log("S1-b2 requireOriginal okuma HATA ${t.javaClass.simpleName}: ${t.message}")
            plain
        }
        exifFromBytes("S1-a1 plainRead", plain)
        exifFromBytes("S1-b2 requireOriginalRead", original)
        log(
            "S1-b1/b2 hashes plain=${sha256(plain)} original=${sha256(original)} " +
                "equal=${sha256(plain) == sha256(original)} sizes=${plain.size}/${original.size}"
        )
        // Cihazdaki orijinal dosyanın SHA-256'sı `sha256_compare.py` ile host'ta karşılaştırılır.
        flushReport()
    }

    /** S1-a3/a4: Photo Picker URI'si (cihazda manuel seçimden gelen URI ile). */
    @Test
    fun photoPickerUri_inspectIfProvided() {
        val args = InstrumentationRegistry.getArguments()
        val picker = args.getString("pickerUri")
        if (picker.isNullOrBlank()) {
            log("S1-a3/a4 ATLANDI: pickerUri argümanı yok (manuel Photo Picker adımı gerekli)")
        } else {
            inspectPickerUri(Uri.parse(picker))
        }
        flushReport()
    }

    /** S1-c1..c5: MediaStore'a DATE_TAKEN ile orijinal bayt yazma ve geri okuma. */
    @Test
    fun writeToMediaStore_withDateTaken_verifyHashAndDate() {
        val source = findMedia("s1_gps.jpg")
        if (source == null) {
            log("S1-c ATLANDI: s1_gps.jpg yok")
            flushReport()
            return
        }
        val bytes = try { readAllRequireOriginal(source) } catch (_: Throwable) { readAll(source) }
        val expectedHash = sha256(bytes)
        val dateTakenMillis = 1715952225000L // 2024-05-17T14:23:45+03:00 civarı; cihaz saati dilimi testte değişken
        val displayName = "s1_written_${System.currentTimeMillis()}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/OrtakGaleri")
            put(MediaStore.Images.Media.DATE_TAKEN, dateTakenMillis)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val inserted = context.contentResolver.insert(collection, values)
        log("S1-c insert uri=$inserted name=$displayName")
        if (inserted == null) {
            log("S1-c HATA: insert null")
            flushReport()
            return
        }
        try {
            context.contentResolver.openOutputStream(inserted)?.use { it.write(bytes) }
            val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            context.contentResolver.update(inserted, publish, null, null)

            val readBack = readAll(inserted)
            log(
                "S1-c1/c3 readBack sha=${sha256(readBack)} expected=$expectedHash " +
                    "equal=${sha256(readBack) == expectedHash} size=${readBack.size}"
            )
            dumpExif("S1-c written", inserted)

            context.contentResolver.query(
                inserted,
                arrayOf(
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.RELATIVE_PATH,
                    MediaStore.Images.Media.SIZE,
                ),
                null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    log(
                        "S1-c1/c3 row dateTaken=${c.getLong(0)} dateModified=${c.getLong(1)} " +
                            "relPath=${c.getString(2)} size=${c.getLong(3)}"
                    )
                }
            }
            log(
                "S1-c1 MANUEL: galeride '$displayName' tarihi " +
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                        timeZone = TimeZone.getDefault()
                    }.format(dateTakenMillis) + " olarak görünüyor mu?"
            )
        } finally {
            // İstenirse temizle; galeri kontrolü için silmeyi manuel adımda yap.
            log("S1-c5 cleanupUri=$inserted (gerekirse content delete)")
        }
        flushReport()
    }

    /** S1-b4 / S1-c6: HEIC için aynı okuma/yazma deneyi (cihazda gerçek HEIC gerekir). */
    @Test
    fun heic_readAndWrite() {
        val heicName = InstrumentationRegistry.getArguments().getString("heicName") ?: "s1_gps.heic"
        val uri = findMedia(heicName)
        if (uri == null) {
            log("S1-b4/c6 ATLANDI: $heicName MediaStore'da yok (cihaz kamerasıyla HEIC çekip Pictures/S1Spike'a ekleyin)")
            flushReport()
            return
        }
        dumpExif("S1-b4 heic raw", uri)
        val bytes = try { readAllRequireOriginal(uri) } catch (_: Throwable) { readAll(uri) }
        exifFromBytes("S1-b4 heic bytes", bytes)
        val expectedHash = sha256(bytes)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "s1_written_${System.currentTimeMillis()}.heic")
            put(MediaStore.Images.Media.MIME_TYPE, "image/heic")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/OrtakGaleri")
            put(MediaStore.Images.Media.DATE_TAKEN, 1715952225000L)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val inserted = context.contentResolver.insert(collection, values)
        if (inserted == null) {
            log("S1-c6 HATA: HEIC insert null")
            flushReport()
            return
        }
        context.contentResolver.openOutputStream(inserted)?.use { it.write(bytes) }
        context.contentResolver.update(
            inserted,
            ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
            null, null,
        )
        val back = readAll(inserted)
        log("S1-c6 heic write sha=${sha256(back)} expected=$expectedHash equal=${sha256(back) == expectedHash} mime=${context.contentResolver.getType(inserted)}")
        flushReport()
    }

    /** İsteğe bağlı: bayt kopyasını app cache'e yazıp tekrar oku (S1-b1). */
    @Test
    fun byteCopyWithSha256Equality() {
        val uri = findMedia("s1_gps.jpg")
        if (uri == null) {
            log("S1-b1 ATLANDI: s1_gps.jpg yok")
            flushReport()
            return
        }
        val bytes = readAll(uri)
        val copy = File(context.cacheDir, "s1_copy.jpg")
        copy.writeBytes(bytes)
        val copyBytes = copy.readBytes()
        log("S1-b1 copyEqual=${sha256(bytes) == sha256(copyBytes)} size=${copyBytes.size}")
        assertTrue(sha256(bytes) == sha256(copyBytes))
        flushReport()
    }
}
