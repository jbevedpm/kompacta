package app.camara2004

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Films with the look of a model. Every camera frame is developed on its own, several at a time on different cores,
 * and then encoded in order together with the microphone. The file is always 640x480, whatever size was developed.
 */
class Recorder(
    val file: File, private val look: Look, private val fine: Boolean, turn: Int, private val front: Boolean, private val mic: Boolean,
    /** The date for a frame of that size, as ARGB with transparency, or null. Asked again every few seconds. */
    private val stamp: (Int, Int) -> IntArray?,
    /** A finished 320x240 frame for the LCD. */
    private val onFrame: (IntArray) -> Unit,
    /** The phone is running out of space. */
    private val onFull: () -> Unit,
) {
    companion object {
        const val W = 640; const val H = 480; const val FPS = 24
        private const val RATE = 44100
        private const val PERIOD = 1_000_000_000L / FPS
    }

    private class Shot { val px = IntArray(W * H); val out = IntArray(W * H); var w = 0; var h = 0; var pts = 0L }
    private class Sample(val data: ByteBuffer, val pts: Long, val flags: Int)
    private inner class Track { var came = 0; var put = 0; var format: MediaFormat? = null; val waiting = ArrayList<Sample>(); var id = -1; var over = false; var last = -1L }

    private val cores = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 4)
    private val labs = Executors.newFixedThreadPool(cores)
    private val free = ArrayBlockingQueue<Shot>(cores + 3).apply { repeat(cores + 3) { add(Shot()) } }
    private val line = LinkedBlockingQueue<Future<Shot?>>()
    private val mux = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).apply { setOrientationHint(turn) }
    private val video = Track(); private val audio = Track()
    private var muxing = false
    private val codec: MediaCodec
    private val eye = Thread(::film, "video"); private val ear = Thread(::listen, "audio")

    @Volatile private var stop = false
    @Volatile private var arrival = 0L
    private var first = -1L; private var due = 0L; private var seed = 1
    private var small = !fine
    private var fed = 0
    private var tried = 0; private var missed = 0
    /** Frames taken and frames lost because the phone was busy. */
    @Volatile var taken = 0; private set
    @Volatile var lost = 0; private set

    /** Whether the next frame would be taken; only the tests wait for it. */
    val ready get() = free.isNotEmpty()

    /** When the first frame came in, on the clock of [System.nanoTime]; 0 before that. */
    val since get() = arrival

    init {
        val f = MediaFormat.createVideoFormat("video/avc", W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, if (fine) 3_500_000 else 2_200_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        var c: MediaCodec? = null
        try {
            c = MediaCodec.createEncoderByType("video/avc")
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start()
        } catch (e: Exception) { c?.release(); mux.release(); labs.shutdown(); throw e }
        codec = c
        audio.over = !mic
        eye.start(); if (mic) ear.start()
    }

    /** Called for every camera frame, always from the same thread; [grab] copies it, not mirrored, at the size asked for. */
    fun frame(time: Long, grab: (IntArray, Int, Int) -> Unit) {
        if (stop) return
        if (first < 0) { first = time; due = time }
        // Cameras give 30: let through the ones closest to an even 24
        if (time < due - 8_000_000L) return
        due = max(due + PERIOD, time - PERIOD)
        tried++
        val s = free.poll()
        if (s == null) { lost++; missed++ } else {
            s.w = if (small) 320 else 480; s.h = s.w * 3 / 4; s.pts = (time - first) / 1000
            grab(s.px, s.w, s.h)
            if (arrival == 0L) arrival = System.nanoTime()
            val n = ++seed * 7919; taken++
            line.add(labs.submit<Shot?> { try { develop(s, n); s } catch (e: Exception) { Log.w("Kompacta", e); free.add(s); null } })
        }
        if (tried == FPS * 2) { // a slower phone: fewer pixels rather than fewer frames
            if (missed > 5) small = true
            tried = 0; missed = 0
            if ((file.parentFile?.usableSpace ?: Long.MAX_VALUE) < 60_000_000L) onFull()
        }
    }

    private class Dated(val w: Int, val at: Long, val px: IntArray?)
    @Volatile private var dated: Dated? = null

    private fun develop(s: Shot, n: Int) {
        Darkroom.develop(s.px, s.w, s.h, look, null, n)
        val now = System.nanoTime()
        var d = dated
        if (d == null || d.w != s.w || now - d.at > 2_000_000_000L) { d = Dated(s.w, now, stamp(s.w, s.h)); dated = d }
        d.px?.let { over(s.px, it) }
        Frames.enlarge(s.px, s.w, s.h, s.out, W, H)
    }

    private fun over(px: IntArray, top: IntArray) {
        for (i in top.indices) {
            val t = top[i]; val a = t ushr 24
            if (a == 0) continue
            val p = px[i]; val b = 255 - a
            px[i] = -0x1000000 or
                (((t shr 16 and 255) * a + (p shr 16 and 255) * b) / 255 shl 16) or
                (((t shr 8 and 255) * a + (p shr 8 and 255) * b) / 255 shl 8) or
                (((t and 255) * a + (p and 255) * b) / 255)
        }
    }

    // ---- picture

    private fun film() {
        val lcd = IntArray(Cam.LW * Cam.LH)
        try {
            while (true) {
                val next = line.poll(20, TimeUnit.MILLISECONDS)
                if (next == null) { if (stop && labs.isTerminated && line.isEmpty()) break; drain(codec, video, false); continue }
                val s = next.get() ?: continue
                try {
                    for (y in 0 until Cam.LH) for (x in 0 until Cam.LW) lcd[y * Cam.LW + x] = s.out[y * 2 * W + (if (front) Cam.LW - 1 - x else x) * 2]
                    if (!stop) onFrame(lcd)
                    var i: Int
                    do { i = codec.dequeueInputBuffer(10_000); drain(codec, video, false) } while (i < 0)
                    val img = codec.getInputImage(i) ?: throw IOException("formato de color")
                    Frames.toYuv(s.out, W, H, img)
                    codec.queueInputBuffer(i, 0, W * H * 3 / 2, s.pts, 0); fed++
                } finally { free.add(s) }
            }
            var i: Int
            do { i = codec.dequeueInputBuffer(10_000); drain(codec, video, false) } while (i < 0)
            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(codec, video, true)
            codec.stop()
        } catch (e: Exception) { Log.w("Kompacta", "video", e) } finally { codec.release() }
    }

    // ---- sound

    @SuppressLint("MissingPermission")
    private fun listen() {
        var rec: AudioRecord? = null; var enc: MediaCodec? = null
        try {
            val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            rec = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(least * 2, RATE / 2))
            if (rec.state != AudioRecord.STATE_INITIALIZED) throw IOException("sin micrófono")
            enc = MediaCodec.createEncoderByType("audio/mp4a-latm")
            enc.configure(MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start(); rec.startRecording()
            val pcm = ByteArray(2048); var count = 0L; var began = 0L
            while (!stop) {
                val n = rec.read(pcm, 0, pcm.size)
                if (n < 0) throw IOException("micrófono: $n")
                // The camera delivers a picture some 60 ms after it happened: that is where the sound begins
                if (n == 0 || count == 0L && (arrival == 0L || System.nanoTime() - n / 2 * 1_000_000_000L / RATE < arrival - 60_000_000L)) continue
                // If the phone was too busy and lost some sound, leave the hole where it was: the rest stays in step with the picture
                val now = System.nanoTime() - n / 2 * 1_000_000_000L / RATE
                if (count == 0L) began = now
                val real = (now - began) / 1000 * RATE / 1_000_000
                if (real - count > RATE / 4) count = real
                var i: Int
                do { i = enc.dequeueInputBuffer(10_000); drain(enc, audio, false) } while (i < 0)
                enc.getInputBuffer(i)!!.apply { clear(); put(pcm, 0, n) }
                enc.queueInputBuffer(i, 0, n, count * 1_000_000 / RATE, 0)
                count += n / 2
                drain(enc, audio, false)
            }
            if (count > 0) {
                var i: Int
                do { i = enc.dequeueInputBuffer(10_000); drain(enc, audio, false) } while (i < 0)
                enc.queueInputBuffer(i, 0, 0, count * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drain(enc, audio, true)
            }
        } catch (e: Exception) { Log.w("Kompacta", "audio", e) } finally {
            try { rec?.stop() } catch (_: IllegalStateException) {}
            rec?.release(); enc?.release()
            synchronized(mux) { audio.over = true; begin(false) }
        }
    }

    // ---- file

    private fun drain(c: MediaCodec, t: Track, toEnd: Boolean) {
        val info = MediaCodec.BufferInfo(); val limit = System.nanoTime() + 20_000_000_000L
        while (true) {
            val o = c.dequeueOutputBuffer(info, if (toEnd) 10_000 else 0)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) synchronized(mux) { t.format = c.outputFormat }
            else if (o >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val b = c.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size)
                    put(t, b, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            } else if (!toEnd) return
            if (toEnd && System.nanoTime() > limit) return
        }
    }

    private fun put(t: Track, b: ByteBuffer, pts: Long, flags: Int) = synchronized(mux) {
        t.came++
        if (pts <= t.last) return // players do not like going back in time
        t.last = pts; t.put++
        if (muxing) { if (t.id >= 0) write(t, b, pts, flags) } else {
            t.waiting.add(Sample(ByteBuffer.allocate(b.remaining()).apply { put(b); flip() }, pts, flags)); begin(false)
        }
    }

    private fun write(t: Track, b: ByteBuffer, pts: Long, flags: Int) =
        mux.writeSampleData(t.id, b, MediaCodec.BufferInfo().apply { set(b.position(), b.remaining(), pts, flags) })

    /** The file starts once there is something of each track, so that none of them ends up empty. */
    private fun begin(force: Boolean) {
        if (muxing || video.waiting.isEmpty() || !force && !audio.over && audio.waiting.isEmpty()) return
        val all = listOf(video, audio).filter { it.format != null && it.waiting.isNotEmpty() }
        for (t in all) t.id = mux.addTrack(t.format!!)
        mux.start(); muxing = true
        for (t in all) { for (s in t.waiting) write(t, s.data, s.pts, s.flags); t.waiting.clear() }
    }

    /** Waits for what is still being developed and closes the file. False if there is no video. Not for the main thread. */
    fun finish(): Boolean {
        stop = true
        labs.shutdown()
        eye.join(60_000); if (mic) ear.join(25_000)
        Log.i("Kompacta", "video: $taken cuadros, $lost perdidos, $fed al codificador, ${video.came} codificados, ${video.put} escritos, ${if (small) 320 else 480} de ancho")
        return try {
            synchronized(mux) { begin(true); if (muxing) mux.stop() }
            muxing
        } catch (e: Exception) { Log.w("Kompacta", "cierre", e); false } finally { try { mux.release() } catch (_: IllegalStateException) {} }
    }
}

/** Plain pixel work shared by the video writers. */
object Frames {
    /** Bilinear enlargement with whole numbers. */
    fun enlarge(src: IntArray, w: Int, h: Int, dst: IntArray, dw: Int, dh: Int) {
        val xs = IntArray(dw); val fx = IntArray(dw)
        for (x in 0 until dw) { val p = ((x * 2 + 1) * w * 128 / dw - 128).coerceIn(0, (w - 1) * 256 - 1); xs[x] = p shr 8; fx[x] = p and 255 }
        for (y in 0 until dh) {
            val p = ((y * 2 + 1) * h * 128 / dh - 128).coerceIn(0, (h - 1) * 256 - 1); val o = (p shr 8) * w; val v = p and 255
            for (x in 0 until dw) {
                val i = o + xs[x]; val u = fx[x]
                val d = u * v shr 8; val b = u - d; val c = v - d; val a = 256 - u - c
                val q = src[i]; val r = src[i + 1]; val s = src[i + w]; val t = src[i + w + 1]
                val rb = (q and 0xff00ff) * a + (r and 0xff00ff) * b + (s and 0xff00ff) * c + (t and 0xff00ff) * d ushr 8 and 0xff00ff
                val g = (q shr 8 and 255) * a + (r shr 8 and 255) * b + (s shr 8 and 255) * c + (t shr 8 and 255) * d and 0xff00
                dst[y * dw + x] = -0x1000000 or rb or g
            }
        }
    }

    /** ARGB to the encoder's 4:2:0 picture (BT.601). */
    fun toYuv(px: IntArray, w: Int, h: Int, img: android.media.Image) {
        val (yp, up, vp) = img.planes
        val row = ByteArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) { val c = px[y * w + x]; row[x] = ((66 * (c shr 16 and 255) + 129 * (c shr 8 and 255) + 25 * (c and 255) + 128 shr 8) + 16).toByte() }
            if (yp.pixelStride == 1) { yp.buffer.position(y * yp.rowStride); yp.buffer.put(row, 0, w) }
            else for (x in 0 until w) yp.buffer.put(y * yp.rowStride + x * yp.pixelStride, row[x])
        }
        for (y in 0 until h / 2) for (x in 0 until w / 2) {
            val i = y * 2 * w + x * 2; val a = px[i]; val b = px[i + 1]; val c = px[i + w]; val d = px[i + w + 1]
            val r = (a shr 16 and 255) + (b shr 16 and 255) + (c shr 16 and 255) + (d shr 16 and 255) shr 2
            val g = (a shr 8 and 255) + (b shr 8 and 255) + (c shr 8 and 255) + (d shr 8 and 255) shr 2
            val l = (a and 255) + (b and 255) + (c and 255) + (d and 255) shr 2
            up.buffer.put(y * up.rowStride + x * up.pixelStride, ((-38 * r - 74 * g + 112 * l + 128 shr 8) + 128).toByte())
            vp.buffer.put(y * vp.rowStride + x * vp.pixelStride, ((112 * r - 94 * g - 18 * l + 128 shr 8) + 128).toByte())
        }
    }
}

/**
 * The time of each camera frame. The sensor's own clock is the steadiest, but some cameras fill it in wrong (other units,
 * jumps): when it drifts away from the real time, the moment of arrival is used from there on.
 */
class FrameClock {
    private var sensor0 = 0L; private var real0 = -1L; private var last = 0L; private var broken = false

    fun time(sensor: Long, real: Long): Long {
        if (real0 < 0) { sensor0 = sensor; real0 = real; return 0 }
        if (!broken && kotlin.math.abs((sensor - sensor0) - (real - real0)) > 300_000_000L) broken = true
        last = max(last, if (broken) real - real0 else sensor - sensor0)
        return last
    }
}
