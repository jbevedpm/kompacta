package app.camara2004

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import java.io.File
import kotlin.math.sin

/**
 * Films made-up frames that arrive 30 times per "second", however slow the device is, and leaves the videos in the app's
 * external files folder to be looked at with ffprobe. Runs with: am instrument -w app.camara2004.test/app.camara2004.FilmTest
 */
class FilmTest : Instrumentation() {
    private var arguments: Bundle? = null
    override fun onCreate(b: Bundle?) { arguments = b; super.onCreate(b); start() }

    override fun onStart() {
        val c = targetContext; val font = c.resources.getFont(R.font.silkscreen); val res = Bundle()
        try {
            val far = arguments?.getString("lejos") != null
            for ((m, turn) in if (far) listOf(Model.WEBCAM to 0) else listOf(Model.WEBCAM to 0, Model.COMPACT to 90)) {
                var shown = 0
                val f = File(c.getExternalFilesDir(null), "$m.mp4")
                val r = Recorder(f, m.look, m == Model.COMPACT, turn, false, true, { w, h -> DateStamp.overlay(w, h, turn, m, Stamp.Y2004, font) }, { shown++ }, {})
                for (n in 0 until if (far) 8 else 45) {
                    while (!r.ready) Thread.sleep(5)
                    r.frame(1_000_000_000L + n * if (far) 3_000_000_000L else 33_333_333L) { px, w, h ->
                        for (y in 0 until h) for (x in 0 until w) { // a ball crossing colour bars
                            val bar = x * 6 / w; val v = 60 + 130 * y / h
                            val dx = x - w * n / 45f; val dy = y - h * (.5f + .2f * sin(n / 6f))
                            px[y * w + x] = if (dx * dx + dy * dy < w * w / 200f) -0x101 else -0x1000000 or (if (bar and 1 == 0) v shl 16 else 0) or (if (bar and 2 == 0) v shl 8 else 0) or (if (bar and 4 == 0) v else 0)
                        }
                    }
                }
                val ok = r.finish()
                res.putString("$m", "ok=$ok tomados=${r.taken} perdidos=${r.lost} vistos=$shown")
            }
        } catch (e: Throwable) { res.putString("error", e.stackTraceToString()) }
        finish(Activity.RESULT_OK, res)
    }
}
