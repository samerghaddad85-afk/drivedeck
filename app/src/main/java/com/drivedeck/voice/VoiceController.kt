package com.drivedeck.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * One tap on the mic button = one spoken command.
 * Online recognition through the system recogniser. When the head unit has none
 * (or it fails), [onUnavailable] is called so the offline Vosk engine can take over.
 */
class VoiceController(
    private val activity: Activity,
    private val onListening: (Boolean) -> Unit,
    private val onResult: (List<String>) -> Unit,
    private val onUnavailable: (String) -> Unit,
    /** Called when the in-app recogniser breaks; the caller opens the system dialog instead. */
    private val onFallback: () -> Unit = {},
) {
    private var recognizer: SpeechRecognizer? = null

    fun isSupported(): Boolean = SpeechRecognizer.isRecognitionAvailable(activity)

    fun start() {
        if (!isSupported()) { onUnavailable("لا يوجد محرك تعرف على الكلام في هذه الشاشة"); return }
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onListening(true)
            override fun onResults(results: Bundle?) {
                onListening(false)
                val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                if (all.isEmpty()) onUnavailable("لم أسمع شيئاً") else onResult(all)
            }
            override fun onError(error: Int) {
                onListening(false)
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        onUnavailable("لم أسمع أمراً واضحاً، حاول مرة ثانية")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        onUnavailable("لا يوجد اتصال بالإنترنت للتعرف على الصوت")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        onUnavailable("إذن المايكروفون غير ممنوح")
                    // Client side failures (5), busy (8), server (4, 11, 12): try the system dialog.
                    else -> onFallback()
                }
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activity.packageName)
        })
    }

    /** The system's own dialog. Works on phones and head units that have the Google app. */
    fun systemDialogIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA")
        putExtra(RecognizerIntent.EXTRA_PROMPT, "قل الأمر")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}
