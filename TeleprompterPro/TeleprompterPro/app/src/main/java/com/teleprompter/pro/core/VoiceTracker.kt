package com.teleprompter.pro.core

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Paylaşılan PCM yolu: kamera kaydı sırasında AudioTee buraya ses basar. */
object AudioBus {
    @Volatile var external = false
    @Volatile var sink: ((ShortArray, Int) -> Unit)? = null
}

/** Vosk modelini (assets/model-tr) bir kez açar ve önbellekte tutar. */
object VoskModel {
    @Volatile private var model: Model? = null
    private val waiters = ArrayList<(Model?, String?) -> Unit>()
    private var loading = false

    fun get(ctx: Context, cb: (Model?, String?) -> Unit) {
        model?.let { cb(it, null); return }
        synchronized(waiters) {
            waiters.add(cb)
            if (loading) return
            loading = true
        }
        StorageService.unpack(ctx.applicationContext, "model-tr", "model",
            { m -> model = m; done(m, null) },
            { e -> done(null, e.message ?: "Model açılamadı") })
    }

    private fun done(m: Model?, err: String?) {
        val list = synchronized(waiters) { loading = false; ArrayList(waiters).also { waiters.clear() } }
        list.forEach { it(m, err) }
    }
}

/**
 * Vosk ile çevrimdışı, düşük gecikmeli konuşma takibi.
 * Tanıyıcıya yalnızca metnin benzersiz kelimelerinden oluşan grammar verilir.
 * [AudioBus.external] açıksa sesi dışarıdan ([feed]) alır, değilse kendi AudioRecord'unu açar.
 */
class VoiceTracker(
    private val ctx: Context,
    @Suppress("unused") private val lang: String,
    private val words: List<ScriptWord>,
    private val onIndex: (Int) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var cur = 0
    private val queue = LinkedBlockingQueue<ShortArray>(200)
    private var worker: Thread? = null
    private var mic: Thread? = null
    private val external = AudioBus.external

    fun start(from: Int) {
        running = true
        cur = from.coerceIn(0, maxOf(0, words.size))
        onStatus("Model yükleniyor…")
        VoskModel.get(ctx) { m, err ->
            main.post {
                if (!running) return@post
                if (m == null) { onStatus("Ses modeli yok: $err"); return@post }
                begin(m)
            }
        }
    }

    fun stop() {
        running = false
        if (AudioBus.sink === sinkFn) AudioBus.sink = null
        worker?.interrupt(); mic?.interrupt()
        worker = null; mic = null
    }

    fun feed(buf: ShortArray, len: Int) {
        if (running) queue.offer(buf.copyOf(len))
    }

    private val sinkFn: (ShortArray, Int) -> Unit = { b, n -> feed(b, n) }

    private fun grammar(): String {
        val arr = JSONArray()
        words.map { it.norm }.distinct().forEach { arr.put(it) }
        arr.put("[unk]")
        return arr.toString()
    }

    private fun begin(model: Model) {
        val g = grammar()
        worker = Thread({
            val rec = runCatching { Recognizer(model, SAMPLE_RATE.toFloat(), g) }
                .getOrElse { Recognizer(model, SAMPLE_RATE.toFloat()) }
            try {
                main.post { if (running) onStatus("Dinleniyor…") }
                while (running) {
                    val b = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                    if (rec.acceptWaveForm(b, b.size)) {
                        process(JSONObject(rec.result).optString("text"))
                    } else {
                        process(JSONObject(rec.partialResult).optString("partial"))
                    }
                }
            } catch (_: InterruptedException) {
            } finally {
                rec.close()
            }
        }, "vosk").apply { start() }

        if (external) AudioBus.sink = sinkFn else startMic()
    }

    @SuppressLint("MissingPermission")
    private fun startMic() {
        mic = Thread({
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val ar = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 4))
            }.getOrNull()
            if (ar == null || ar.state != AudioRecord.STATE_INITIALIZED) {
                main.post { onStatus("Mikrofon açılamadı (izin?)") }
                ar?.release(); return@Thread
            }
            val buf = ShortArray(CHUNK)
            try {
                ar.startRecording()
                while (running) {
                    val n = ar.read(buf, 0, buf.size)
                    if (n > 0) feed(buf, n)
                }
            } finally {
                runCatching { ar.stop() }; ar.release()
            }
        }, "vosk-mic").apply { start() }
    }

    private fun process(text: String) {
        if (text.isBlank()) return
        val heard = text.split(' ').filter { it.isNotEmpty() && it != "[unk]" }.map { ScriptText.norm(it) }
        val next = ScriptText.advance(heard, cur, words)
        if (next != cur) {
            cur = next
            main.post { onIndex(next) }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val CHUNK = 800 // 50 ms
    }
}
