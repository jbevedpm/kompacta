package app.camara2004

import android.content.Context
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import kotlin.math.min

/** Plays a video over the fake LCD. Touches go through to the camera below. */
class Player(private val c: Context, private val settings: Settings) : TextureView.SurfaceTextureListener {
    val view = TextureView(c).also { it.visibility = View.INVISIBLE; it.surfaceTextureListener = this; it.isClickable = false }
    private val lcd = RectF()
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var ended: () -> Unit = {}

    fun place(r: RectF) { lcd.set(r); size(4, 3) }

    private fun size(w: Int, h: Int) {
        val k = min(lcd.width() / w, lcd.height() / h)
        val p = FrameLayout.LayoutParams((w * k).toInt(), (h * k).toInt(), Gravity.TOP or Gravity.LEFT)
        p.leftMargin = (lcd.centerX() - w * k / 2).toInt(); p.topMargin = (lcd.centerY() - h * k / 2).toInt()
        view.layoutParams = p
    }

    fun play(u: Uri, done: () -> Unit) {
        stop(); ended = done
        try {
            val m = MediaPlayer(); player = m
            m.setDataSource(c, u)
            m.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) size(w, h) }
            m.setOnPreparedListener { if (player === it) { surface?.let(it::setSurface); volume(); view.visibility = View.VISIBLE; it.start() } }
            m.setOnCompletionListener { finish() }
            m.setOnErrorListener { _, _, _ -> finish(); true }
            m.prepareAsync()
        } catch (e: Exception) { Log.w("Kompacta", e); finish() }
    }

    private fun finish() { stop(); ended() }

    /** The mute key also silences the videos. */
    fun volume() { val v = if (settings.muted) 0f else 1f; player?.setVolume(v, v) }

    fun stop() {
        view.visibility = View.INVISIBLE
        player?.release(); player = null
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { surface = Surface(t); player?.setSurface(surface) }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { player?.setSurface(null); surface?.release(); surface = null; return true }
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
}
