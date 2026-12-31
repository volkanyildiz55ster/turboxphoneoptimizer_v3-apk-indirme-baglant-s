package com.turbox.optimizer

import android.content.ContentResolver
import androidx.documentfile.provider.DocumentFile
import java.security.MessageDigest

/** [keeper] doluysa bu dosya bir kopyadır ve keeper korunan aslıdır. */
class Found(val doc: DocumentFile, val name: String, val size: Long, val keeper: DocumentFile?)
class ScanResult(val scanned: Int, val large: List<Found>, val copies: List<Found>)

class FileScanner(private val resolver: ContentResolver) {
    fun scan(root: DocumentFile): ScanResult {
        val files = mutableListOf<Pair<DocumentFile, Long>>()
        fun walk(dir: DocumentFile) {
            for (f in dir.listFiles()) {
                if (files.size >= MAX_FILES) return
                if (f.isDirectory) walk(f) else if (f.isFile) files.add(f to f.length())
            }
        }
        walk(root)
        val large = files.filter { it.second >= LARGE }.map { Found(it.first, it.first.name ?: "?", it.second, null) }.sortedByDescending { it.size }
        val copies = mutableListOf<Found>()
        // Yalnızca boyutu aynı olan dosyaların içeriği karşılaştırılır
        for ((size, group) in files.filter { it.second in 1..HASH_LIMIT }.groupBy { it.second }) {
            if (group.size < 2) continue
            val seen = HashMap<String, DocumentFile>()
            for ((doc, _) in group) {
                val hash = hash(doc) ?: continue
                val keeper = seen.putIfAbsent(hash, doc)
                if (keeper != null) copies.add(Found(doc, doc.name ?: "?", size, keeper))
            }
        }
        return ScanResult(files.size, large, copies.sortedByDescending { it.size })
    }

    /** Silinenleri döndürür. Kopyalar silinmeden önce aslıyla yeniden karşılaştırılır. */
    fun delete(items: List<Found>): List<Found> = items.filter { f ->
        try {
            if (f.keeper != null) {
                val original = hash(f.keeper)
                if (original == null || original != hash(f.doc)) return@filter false
            } else if (f.doc.length() != f.size) return@filter false
            f.doc.delete()
        } catch (_: Exception) { false }
    }

    private fun hash(doc: DocumentFile): String? = try {
        resolver.openInputStream(doc.uri)?.use { input ->
            val digest = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(65536)
            while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) { null }

    companion object { const val MAX_FILES = 2500; const val LARGE = 100L shl 20; const val HASH_LIMIT = 80L shl 20 }
}
