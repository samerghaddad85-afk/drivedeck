package com.drivedeck.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/** Offline recognition with Vosk. Used when the online recogniser is missing or fails. */
class OfflineVoice(private val ctx: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var service: SpeechService? = null

    fun isReady() = ModelDownloader.isInstalled(ctx)

    /** Loads the model on a worker thread the first time (it takes a few seconds). */
    fun listen(onListening: (Boolean) -> Unit, onResult: (List<String>) -> Unit, onError: (String) -> Unit) {
        stop()
        Thread {
            try {
                if (model == null) {
                    LibVosk.setLogLevel(LogLevel.WARNINGS)
                    model = Model(ModelDownloader.modelDir(ctx).absolutePath)
                }
                val rec = Recognizer(model, 16000.0f)
                val svc = SpeechService(rec, 16000.0f)
                service = svc
                main.post { onListening(true) }
                svc.startListening(object : RecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {}
                    override fun onResult(hypothesis: String?) = finish(hypothesis)
                    override fun onFinalResult(hypothesis: String?) = finish(hypothesis)
                    override fun onError(exception: Exception?) {
                        main.post { onListening(false); onError("خطأ في التعرف دون إنترنت: ${exception?.message}") }
                        stop()
                    }
                    override fun onTimeout() {
                        main.post { onListening(false); onError("لم أسمع شيئاً") }
                        stop()
                    }

                    private fun finish(json: String?) {
                        val text = try { JSONObject(json ?: "{}").optString("text") } catch (e: Exception) { "" }
                        if (text.isBlank()) return
                        stop()
                        main.post { onListening(false); onResult(listOf(text)) }
                    }
                }, 8000)
            } catch (t: Throwable) {
                // Includes OutOfMemoryError when the head unit is short on RAM.
                main.post { onListening(false); onError("تعذر تشغيل التعرف دون إنترنت: ${t.message}") }
            }
        }.start()
    }

    fun stop() {
        service?.stop()
        service?.shutdown()
        service = null
    }
}
