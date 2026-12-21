package com.example.ortakgaleri.data.local

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * `.part` dosya yaşam döngüsü yardımcısı (indirme ve dışa aktarma için).
 *
 * Sözleşme:
 * - Hedef dosyanın yanında `<ad>.part` dosyasına yazılır.
 * - Başarıda atomik `rename`/`Files.move` ile hedefe taşınır; hedef ancak tam dosya olur.
 * - Hata veya iptalde `.part` silinir; yarım dosya asla hedef adıyla kalmaz.
 * - Süreç iptal/ölüm yüzünden temizlik yapamadıysa uygulama açılışında [cleanupStale] ile
 *   kök dizin altındaki bayat `*.part` dosyaları silinir.
 *
 * Bu sınıf yalnızca dosya sistemine dokunur; komut/iptal mantığı domain'dedir. `Clock`
 * gerekmez: yaş eşiği çağıran tarafından `Clock`'tan hesaplanıp parametre olarak verilir.
 */
class PartFileStore(val rootDir: File) {

    /** Hedef dosyanın `.part` karşılığı: `<hedef>.part`. */
    fun partFileFor(finalFile: File): File = File(finalFile.parentFile, finalFile.name + PART_SUFFIX)

    /** Hedefin ebeveyn klasörünü garanti eder ve varsa eski `.part` dosyasını temizler. */
    fun begin(finalFile: File): File {
        requireInsideRoot(finalFile)
        val parent = finalFile.parentFile ?: rootDir
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Klasör oluşturulamadı: $parent")
        }
        val part = partFileFor(finalFile)
        if (part.exists()) {
            if (!part.delete()) throw IOException("Eski .part silinemedi: $part")
        }
        return part
    }

    /** `.part` dosyasına yazacak çıktı akışını açar; akış kapanınca dosya henüz hedef değildir. */
    fun openPartOutput(partFile: File, append: Boolean = false): OutputStream =
        FileOutputStream(partFile, append)

    /**
     * `.part` dosyasını hedefe atomik olarak taşır. Başarıda hedef dosyayı döner.
     * `.part` yoksa veya taşıma başarısızsa IOException fırlatır; yarım hedef bırakmaz.
     */
    fun commit(partFile: File, finalFile: File): File {
        if (!partFile.isFile) throw IOException(".part dosyası yok: $partFile")
        requireInsideRoot(finalFile)
        val parent = finalFile.parentFile ?: rootDir
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Klasör oluşturulamadı: $parent")
        }
        return try {
            try {
                Files.move(
                    partFile.toPath(),
                    finalFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(partFile.toPath(), finalFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            finalFile
        } catch (e: IOException) {
            // Yarım hedef kalmasın; .part'ı da temizlemeyi dene.
            partFile.delete()
            throw e
        }
    }

    /** İptal/hata: `.part` dosyasını siler; yoksa sessizce döner. */
    fun abort(partFile: File) {
        if (partFile.exists()) partFile.delete()
    }

    /**
     * Kök dizin altındaki bayat `*.part` dosyalarını temizler. [olderThanEpochMs] verilirse
     * yalnızca son değiştirilme zamanı bu eşikten eski olanları siler; null ise tümünü siler.
     * Dönen değer silinen dosya sayısıdır.
     */
    fun cleanupStale(olderThanEpochMs: Long? = null): Int {
        if (!rootDir.exists()) return 0
        var removed = 0
        for (file in rootDir.walkTopDown()) {
            if (!file.isFile || !file.name.endsWith(PART_SUFFIX)) continue
            if (olderThanEpochMs != null && file.lastModified() >= olderThanEpochMs) continue
            if (file.delete()) removed++
        }
        return removed
    }

    /** Kök altında güvenli hedef yolu üretir; `..` ile kök dışına çıkmayı reddeder. */
    fun resolve(relativePath: String): File {
        val candidate = File(rootDir, relativePath).canonicalFile
        requireInsideRoot(candidate)
        return candidate
    }

    private fun requireInsideRoot(file: File) {
        val root = rootDir.canonicalFile
        val target = file.canonicalFile
        val rootPath = root.path + File.separator
        require(target.path == root.path || target.path.startsWith(rootPath)) {
            "Hedef kök dizin dışında: $target (kök: $root)"
        }
    }

    companion object {
        const val PART_SUFFIX = ".part"
    }
}
