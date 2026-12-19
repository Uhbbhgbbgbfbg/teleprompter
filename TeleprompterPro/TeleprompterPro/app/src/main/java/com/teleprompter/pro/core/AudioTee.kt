package com.teleprompter.pro.core

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer

/**
 * Tek AudioRecord (16 kHz mono PCM16): PCM'i hem [AudioBus.sink]'e (Vosk) verir
 * hem de MediaCodec AAC ile geçici bir .m4a dosyasına yazar.
 */
class AudioTee(private val outFile: File) {
    @Volatile private var running = false
    @Volatile var paused = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        running = true
        thread = Thread({ loop() }, "audio-tee").apply { start() }
    }

    fun stop() {
        running = false
        thread?.join(3000)
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val sr = VoiceTracker.SAMPLE_RATE
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val ar = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, sr, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, VoiceTracker.CHUNK * 8))
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, VoiceTracker.CHUNK * 4)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val mux = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxStarted = false
        val info = MediaCodec.BufferInfo()
        val buf = ShortArray(VoiceTracker.CHUNK)
        var samples = 0L

        fun drain(eos: Boolean) {
            while (true) {
                val i = enc.dequeueOutputBuffer(info, if (eos) 10_000 else 0)
                if (i == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!eos) return else continue }
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.outputFormat); mux.start(); muxStarted = true; continue
                }
                if (i < 0) continue
                val ob = enc.getOutputBuffer(i)!!
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (info.size > 0 && muxStarted) {
                    ob.position(info.offset); ob.limit(info.offset + info.size)
                    mux.writeSampleData(track, ob, info)
                }
                enc.releaseOutputBuffer(i, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }

        try {
            enc.start()
            ar.startRecording()
            while (running) {
                val n = ar.read(buf, 0, buf.size)
                if (n <= 0) continue
                AudioBus.sink?.invoke(buf, n)
                if (paused) continue
                val ii = enc.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    val ib = enc.getInputBuffer(ii)!!
                    ib.clear()
                    ib.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(buf, 0, n)
                    enc.queueInputBuffer(ii, 0, n * 2, samples * 1_000_000L / sr, 0)
                    samples += n
                }
                drain(false)
            }
            val ii = enc.dequeueInputBuffer(10_000)
            if (ii >= 0) enc.queueInputBuffer(ii, 0, 0, samples * 1_000_000L / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
        } finally {
            runCatching { ar.stop() }; ar.release()
            runCatching { enc.stop() }; enc.release()
            runCatching { if (muxStarted) mux.stop() }; runCatching { mux.release() }
        }
    }

    companion object {
        /** Sessiz MP4 + AAC'yi yeniden kodlamadan birleştirip Movies/Teleprompter'a yazar. */
        fun mergeToGallery(ctx: Context, video: File, audio: File, name: String): Uri? {
            val cr = ctx.contentResolver
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Teleprompter")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
            try {
                cr.openFileDescriptor(uri, "rw")!!.use { pfd ->
                    val mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val ve = MediaExtractor().apply { setDataSource(video.absolutePath) }
                    val ae = if (audio.length() > 0) runCatching { MediaExtractor().apply { setDataSource(audio.absolutePath) } }.getOrNull() else null
                    fun pick(e: MediaExtractor, prefix: String): Int {
                        for (t in 0 until e.trackCount) if (e.getTrackFormat(t).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true) { e.selectTrack(t); return t }
                        return -1
                    }
                    val vt = pick(ve, "video/")
                    val vOut = mux.addTrack(ve.getTrackFormat(vt))
                    val at = ae?.let { pick(it, "audio/") } ?: -1
                    val aOut = if (at >= 0) mux.addTrack(ae!!.getTrackFormat(at)) else -1
                    runCatching {
                        val r = ve.getTrackFormat(vt)
                        if (r.containsKey("rotation-degrees")) mux.setOrientationHint(r.getInteger("rotation-degrees"))
                    }
                    mux.start()
                    val bb = ByteBuffer.allocate(4 * 1024 * 1024)
                    val bi = MediaCodec.BufferInfo()
                    fun copy(e: MediaExtractor, out: Int) {
                        var base = -1L
                        while (true) {
                            val sz = e.readSampleData(bb, 0)
                            if (sz < 0) break
                            if (base < 0) base = e.sampleTime
                            bi.set(0, sz, e.sampleTime - base, e.sampleFlags)
                            mux.writeSampleData(out, bb, bi)
                            e.advance()
                        }
                    }
                    copy(ve, vOut)
                    if (aOut >= 0) copy(ae!!, aOut)
                    mux.stop(); mux.release()
                    ve.release(); ae?.release()
                }
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                return uri
            } catch (e: Exception) {
                runCatching { cr.delete(uri, null, null) }
                throw e
            } finally {
                video.delete(); audio.delete()
            }
        }
    }
}
