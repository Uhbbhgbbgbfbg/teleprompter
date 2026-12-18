package com.teleprompter.pro.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Android SpeechRecognizer ile konuşulan kelimeleri dinler ve metin içindeki konumu bulur.
 * Tanıyıcı bitince/hata verince otomatik yeniden başlar. Ana iş parçacığında kullanılmalıdır.
 */
class VoiceTracker(
    private val ctx: Context,
    private val lang: String,
    private val words: List<ScriptWord>,
    private val onIndex: (Int) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var running = false
    private var cur = 0

    fun start(from: Int) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            onStatus("Bu cihazda konuşma tanıma servisi yok")
            return
        }
        running = true
        cur = from.coerceIn(0, maxOf(0, words.size))
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).also { it.setRecognitionListener(listener) }
        listen()
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        rec?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        rec = null
    }

    private fun listen() {
        if (!running) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        }
        runCatching { rec?.startListening(i) }
            .onFailure { onStatus("Dinleme başlatılamadı"); scheduleRestart(800) }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!running) return
        handler.postDelayed({
            if (running) {
                runCatching { rec?.cancel() }
                listen()
            }
        }, delayMs)
    }

    private fun process(bundle: Bundle?) {
        val text = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
        val heard = text.split(Regex("\\s+")).map { ScriptText.norm(it) }.filter { it.isNotEmpty() }
        val next = ScriptText.advance(heard, cur, words)
        if (next != cur) {
            cur = next
            onIndex(next)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = onStatus("Dinleniyor…")
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) = process(partialResults)
        override fun onResults(results: Bundle?) {
            process(results)
            scheduleRestart(150)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onStatus("Mikrofon izni gerekli")
                    running = false
                }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleRestart(100)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> scheduleRestart(600)
                else -> {
                    onStatus("Ses tanıma hatası ($error), yeniden deneniyor")
                    scheduleRestart(700)
                }
            }
        }
    }
}
