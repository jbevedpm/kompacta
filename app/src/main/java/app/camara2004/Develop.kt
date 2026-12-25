package app.camara2004

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Typeface
import android.media.FaceDetector
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns a clean bitmap into the finished JPEG of one of the models. */
object Develop {
    fun run(src: Bitmap, model: Model, flash: Boolean, stamp: Stamp, pixelFont: Typeface, seed: Int): ByteArray {
        val s = model.w.toFloat() / max(src.width, src.height)
        val w = max(8, (src.width * s).roundToInt()) and -2
        val h = max(8, (src.height * s).roundToInt()) and -2
        val b = shrink(src, w, h)
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        Darkroom.develop(px, w, h, model.look, if (flash) aimFlash(b) else null, seed)
        b.setPixels(px, 0, w, 0, 0, w, h)
        if (stamp != Stamp.OFF) DateStamp.draw(b, model, stamp, pixelFont)
        val first = jpeg(b, model.quality)
        if (model.upscale == 1) return first
        // Tiny sensors: the blocks of the first JPEG stay visible in the enlarged file.
        val small = BitmapFactory.decodeByteArray(first, 0, first.size)
        return jpeg(Bitmap.createScaledBitmap(small, w * model.upscale, h * model.upscale, true), 86)
    }

    fun jpeg(b: Bitmap, q: Int): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()

    /** Halves first, so that strong reductions do not alias. Always returns a new mutable bitmap. */
    private fun shrink(src: Bitmap, w: Int, h: Int): Bitmap {
        var b = src
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        while (b.width >= w * 2 && b.height >= h * 2) {
            val t = Bitmap.createBitmap(b.width / 2, b.height / 2, Bitmap.Config.ARGB_8888)
            Canvas(t).drawBitmap(b, null, Rect(0, 0, t.width, t.height), p)
            b = t
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, null, Rect(0, 0, w, h), p)
        return out
    }

    /** The flash burns whatever is close, and that is usually people: aim it at the faces if there are any. */
    private fun aimFlash(b: Bitmap): Flash = try {
        val w = 320; val h = max(2, b.height * 320 / b.width)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(small).drawBitmap(b, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        val faces = arrayOfNulls<FaceDetector.Face>(6)
        val n = FaceDetector(w, h, faces.size).findFaces(small, faces)
        if (n == 0) Flash() else {
            var x = 0f; var y = 0f; val m = PointF()
            for (i in 0 until n) { faces[i]!!.getMidPoint(m); x += m.x; y += m.y + faces[i]!!.eyesDistance() }
            x /= n; y /= n
            var spread = 0f
            for (i in 0 until n) { faces[i]!!.getMidPoint(m); spread = max(spread, hypot(m.x - x, m.y - y) + faces[i]!!.eyesDistance() * 2.4f) }
            Flash(x / w, y / h, (spread / max(w, h)).coerceIn(.34f, .62f))
        }
    } catch (_: RuntimeException) { Flash() }

    /** Cuts the horizontal 4:3 strip the LCD showed out of an upright portrait frame, then turns it for a sideways phone. */
    fun frame(b: Bitmap, sensorRotation: Int, deviceRotation: Int): Bitmap {
        val sideways = sensorRotation % 180 != 0
        val uw = if (sideways) b.height else b.width; val uh = if (sideways) b.width else b.height
        val cw = min(uw, uh * 4 / 3); val ch = cw * 3 / 4
        val r = if (sideways) Rect((b.width - ch) / 2, (b.height - cw) / 2, (b.width + ch) / 2, (b.height + cw) / 2)
        else Rect((b.width - cw) / 2, (b.height - ch) / 2, (b.width + cw) / 2, (b.height + ch) / 2)
        val m = Matrix().apply { postRotate(((sensorRotation + deviceRotation) % 360).toFloat()) }
        return Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height(), m, true)
    }
}

/** The orange date in the corner, burnt into the picture. */
object DateStamp {
    // a b c d e f g
    private val SEG = intArrayOf(0b1111110, 0b0110000, 0b1101101, 0b1111001, 0b0110011, 0b1011011, 0b1011111, 0b1110000, 0b1111111, 0b1111011)

    /** Only the date, transparent around it, for a video frame that will be shown turned by [turn] degrees clockwise. */
    fun overlay(w: Int, h: Int, turn: Int, model: Model, stamp: Stamp, pixelFont: Typeface): IntArray? {
        if (stamp == Stamp.OFF) return null
        val side = turn % 180 != 0
        val up = Bitmap.createBitmap(if (side) h else w, if (side) w else h, Bitmap.Config.ARGB_8888)
        draw(up, model, stamp, pixelFont)
        val b = if (turn == 0) up else Bitmap.createBitmap(up, 0, 0, up.width, up.height, Matrix().apply { postRotate(-turn.toFloat()) }, false)
        return IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
    }

    fun draw(b: Bitmap, model: Model, stamp: Stamp, pixelFont: Typeface) {
        val now = Calendar.getInstance()
        val year = if (stamp == Stamp.Y2004) 2004 else now.get(Calendar.YEAR)
        val d = now.get(Calendar.DAY_OF_MONTH); val mo = now.get(Calendar.MONTH) + 1
        val c = Canvas(b)
        if (model == Model.WEBCAM) {
            val t = String.format(Locale.US, "%02d/%02d/%04d %02d:%02d", d, mo, year, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
            val p = Paint().apply { typeface = pixelFont; textSize = 16f; isAntiAlias = false }
            val x = 6f; val y = b.height - 7f
            p.color = Color.BLACK; c.drawText(t, x + 1, y + 1, p)
            p.color = Color.rgb(250, 250, 210); c.drawText(t, x, y, p)
            return
        }
        val text = String.format(Locale.US, "%02d %02d '%02d", d, mo, year % 100)
        val h = max(b.width, b.height) * (if (model == Model.FLIP) .036f else .030f)
        val path = Path()
        val width = layout(text, h, path)
        path.offset(b.width - width - h * 1.5f, b.height - h * 2.35f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        p.strokeWidth = h * .42f; p.color = Color.argb(38, 255, 60, 0); c.drawPath(path, p)
        p.strokeWidth = h * .27f; p.color = Color.argb(110, 255, 84, 0); c.drawPath(path, p)
        p.strokeWidth = h * .13f; p.color = Color.rgb(255, 170, 60); c.drawPath(path, p)
    }

    private fun layout(t: String, h: Float, out: Path): Float {
        val w = h * .56f; val g = h * .34f; val k = h * .07f; val sl = .10f
        var x = 0f
        for (ch in t) {
            when (ch) {
                ' ' -> x += h * .42f
                '\'' -> { seg(out, x + h * .1f, 0f, x + h * .02f, h * .26f, h, sl); x += h * .30f }
                else -> {
                    val s = SEG[ch - '0']; val m = h / 2
                    if (s and 64 != 0) seg(out, x + k, 0f, x + w - k, 0f, h, sl)
                    if (s and 32 != 0) seg(out, x + w, k, x + w, m - k, h, sl)
                    if (s and 16 != 0) seg(out, x + w, m + k, x + w, h - k, h, sl)
                    if (s and 8 != 0) seg(out, x + k, h, x + w - k, h, h, sl)
                    if (s and 4 != 0) seg(out, x, m + k, x, h - k, h, sl)
                    if (s and 2 != 0) seg(out, x, k, x, m - k, h, sl)
                    if (s and 1 != 0) seg(out, x + k, m, x + w - k, m, h, sl)
                    x += w + g
                }
            }
        }
        return x - g
    }

    private fun seg(p: Path, x0: Float, y0: Float, x1: Float, y1: Float, h: Float, slant: Float) {
        p.moveTo(x0 + (h - y0) * slant, y0); p.lineTo(x1 + (h - y1) * slant, y1)
    }
}
