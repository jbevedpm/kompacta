package app.camara2004

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

class Sounds(c: Context, private val settings: Settings) {
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ready = HashSet<Int>()
    private var pending = 0
    private var zoomStream = 0
    /** While filming, so that the camera does not hear itself. */
    var quiet = false

    init {
        pool.setOnLoadCompleteListener { p, id, status ->
            if (status == 0) ready.add(id)
            if (id == pending) { pending = 0; p.play(id, 1f, 1f, 1, 0, 1f) }
        }
    }

    val beep = pool.load(c, R.raw.beep, 1)
    val focus = pool.load(c, R.raw.focus, 1)
    val error = pool.load(c, R.raw.error, 1)
    val tick = pool.load(c, R.raw.tick, 1)
    val shutter = pool.load(c, R.raw.shutter, 1)
    val boot = pool.load(c, R.raw.boot, 1)
    val off = pool.load(c, R.raw.off, 1)
    val charge = pool.load(c, R.raw.charge, 1)
    private val zoom = pool.load(c, R.raw.zoom, 1)

    fun play(id: Int, rate: Float = 1f) {
        if (quiet || settings.sound != SoundMode.ALL && (id != shutter || settings.muted)) return
        if (id in ready) pool.play(id, 1f, 1f, 1, 0, rate) else if (id == boot) pending = id
    }

    fun zoomStart(closer: Boolean) {
        if (!quiet && settings.sound == SoundMode.ALL && zoomStream == 0) zoomStream = pool.play(zoom, .8f, .8f, 1, -1, if (closer) 1.08f else .92f)
    }

    fun zoomStop() {
        if (zoomStream != 0) pool.stop(zoomStream)
        zoomStream = 0
    }

    fun release() = pool.release()
}
