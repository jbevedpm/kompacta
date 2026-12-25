package app.camara2004

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException

/** Repeats a few frames as an H.264 video, because stories do not play GIFs. */
object Mp4 {
    private fun encoder(w: Int, h: Int): String? =
        MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(MediaFormat.createVideoFormat("video/avc", w, h))

    /** The widest of a few sizes this phone can encode, for a picture [ratio] times taller than wide. */
    fun width(ratio: Float): Int =
        intArrayOf(720, 540, 480, 360, 240, 160).firstOrNull { encoder(it, (it * ratio).toInt() and -2) != null } ?: throw IOException("sin codificador")

    fun write(frames: List<IntArray>, w: Int, h: Int, fps: Int, loops: Int, out: File) {
        val f = MediaFormat.createVideoFormat("video/avc", w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 5_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val name = encoder(w, h) ?: throw IOException("sin codificador")
        val codec = MediaCodec.createByCodecName(name)
        val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        try {
            codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo(); val total = frames.size * loops
            var n = 0; var done = false; val deadline = System.nanoTime() + 180_000_000_000L
            while (!done) {
                if (System.nanoTime() > deadline) throw IOException("el codificador no responde")
                if (n <= total) {
                    val i = codec.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val pts = n * 1_000_000L / fps
                        if (n == total) codec.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM) else {
                            val img = codec.getInputImage(i) ?: throw IOException("formato de color")
                            Frames.toYuv(frames[n % frames.size], w, h, img)
                            codec.queueInputBuffer(i, 0, w * h * 3 / 2, pts, 0)
                        }
                        n++
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = mux.addTrack(codec.outputFormat); mux.start() }
                else if (o >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && track >= 0) mux.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                    codec.releaseOutputBuffer(o, false)
                    done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                }
            }
            codec.stop()
            mux.stop()
        } finally { codec.release(); try { mux.release() } catch (_: IllegalStateException) {} }
    }
}
