package com.turbox.optimizer

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** Cloudflare'in herkese açık hız testi uçlarıyla ölçer. Toplam en fazla 50 MB kullanır. */
class SpeedTest(private val base: String = "https://speed.cloudflare.com", private val limitMs: Long = 7000) {
    val cancelled = AtomicBoolean(false)

    fun download(progress: (Double) -> Unit) = measure(4, progress) { count ->
        val c = open("/__down?bytes=10000000")
        try {
            c.inputStream.use { val buf = ByteArray(32768); while (!stopped()) { val n = it.read(buf); if (n < 0) break; count(n) } }
        } finally { c.disconnect() }
    }

    fun upload(progress: (Double) -> Unit) = measure(2, progress) { count ->
        val c = open("/__up").apply { requestMethod = "POST"; doOutput = true; setChunkedStreamingMode(32768); setRequestProperty("Content-Type", "application/octet-stream") }
        try {
            val buf = ByteArray(32768)
            c.outputStream.use { var sent = 0; while (sent < 5_000_000 && !stopped()) { it.write(buf); sent += buf.size; count(buf.size) } }
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
        } finally { c.disconnect() }
    }

    @Volatile private var deadline = Long.MAX_VALUE
    private fun stopped() = cancelled.get() || System.nanoTime() > deadline
    private fun open(path: String) = (URL(base + path).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000; useCaches = false }

    /** Mbps döndürür; bağlantı kurulamazsa null. Süre ilk veriyle başlar. */
    private fun measure(lines: Int, progress: (Double) -> Unit, job: ((Int) -> Unit) -> Unit): Double? {
        val bytes = AtomicLong(); val first = AtomicLong(); val failed = AtomicLong()
        deadline = Long.MAX_VALUE
        val count = { n: Int ->
            val now = System.nanoTime()
            if (first.compareAndSet(0, now)) deadline = now + limitMs * 1_000_000
            bytes.addAndGet(n.toLong()); Unit
        }
        fun speed() = first.get().let { if (it == 0L) 0.0 else bytes.get() * 8 / 1e6 / ((System.nanoTime() - it) / 1e9).coerceAtLeast(.001) }
        val workers = List(lines) { thread { try { job(count) } catch (_: Exception) { failed.incrementAndGet() } } }
        while (workers.any { it.isAlive }) { Thread.sleep(150); if (!cancelled.get()) progress(speed()) }
        return if (bytes.get() == 0L || failed.get() == lines.toLong() || cancelled.get()) null else speed()
    }
}
