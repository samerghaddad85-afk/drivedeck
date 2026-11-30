package com.drivedeck.voice

import android.content.Context
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads the offline Arabic model once. The zip is unpacked while it streams in, so the
 * 318 MB archive never sits on disk next to the unpacked files.
 * State lives here (not in an activity), so the download survives leaving the settings screen.
 */
object ModelDownloader {
    const val MODEL_NAME = "vosk-model-ar-mgb2-0.4"
    const val URL_ZIP = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    const val SIZE_MB = 318
    private const val MIN_FREE_BYTES = 1_500_000_000L

    enum class Phase { IDLE, DOWNLOADING, DONE, FAILED }

    @Volatile var phase: Phase = Phase.IDLE
        private set
    @Volatile var percent: Int = 0
        private set
    @Volatile var error: String = ""
        private set

    fun modelDir(ctx: Context): File = File(File(ctx.filesDir, "vosk"), MODEL_NAME)

    fun isInstalled(ctx: Context): Boolean {
        val d = modelDir(ctx)
        return File(d, "am").isDirectory && File(d, "conf").isDirectory
    }

    fun delete(ctx: Context) {
        modelDir(ctx).deleteRecursively()
        phase = Phase.IDLE
    }

    fun start(ctx: Context) {
        if (phase == Phase.DOWNLOADING) return
        val app = ctx.applicationContext
        phase = Phase.DOWNLOADING
        percent = 0
        error = ""
        Thread {
            try {
                download(app)
                phase = Phase.DONE
            } catch (e: Throwable) {
                error = e.message ?: e.javaClass.simpleName
                phase = Phase.FAILED
            }
        }.start()
    }

    private fun download(ctx: Context) {
        val root = File(ctx.filesDir, "vosk").apply { mkdirs() }
        if (root.usableSpace < MIN_FREE_BYTES) throw IllegalStateException("المساحة الحرة أقل من 1.5 غيغابايت")
        val part = File(root, "$MODEL_NAME.part")
        part.deleteRecursively()
        part.mkdirs()

        val conn = URL(URL_ZIP).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        if (conn.responseCode != 200) throw IllegalStateException("خطأ من الخادم ${conn.responseCode}")
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: (SIZE_MB * 1024L * 1024L)

        var read = 0L
        val counting = object : FilterInputStream(conn.inputStream) {
            override fun read(): Int = super.read().also { if (it >= 0) read++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, len).also { if (it > 0) { read += it; percent = (read * 100 / total).toInt().coerceIn(0, 99) } }
        }

        ZipInputStream(counting).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                // Drop the top folder so files land directly in the model directory.
                val rel = entry.name.substringAfter('/', "")
                if (rel.isNotEmpty()) {
                    val out = File(part, rel)
                    // Zip-slip guard: never write outside the target folder.
                    if (!out.canonicalPath.startsWith(part.canonicalPath + File.separator)) {
                        throw SecurityException("مسار غير آمن داخل الأرشيف")
                    }
                    if (entry.isDirectory) out.mkdirs()
                    else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val target = modelDir(ctx)
        target.deleteRecursively()
        if (!part.renameTo(target)) throw IllegalStateException("تعذر حفظ النموذج")
        percent = 100
    }
}
