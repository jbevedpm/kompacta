package app.camara2004

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A key drawn on the body. [touch] may be larger than what is painted. */
class Btn(val key: Key, val touch: RectF, val round: Boolean = false, val tone: Int = 0, val paint: (Canvas, Boolean) -> Unit)

/**
 * One of the three casings. Everything is measured in units: the screen is always 360 wide and [height] tall.
 * The background is painted once; keys are painted on top and again while pressed.
 */
abstract class Body(val height: Float, val top: Float, val bottom: Float, val pixel: Typeface) {
    val lcd = RectF()
    val buttons = ArrayList<Btn>()
    var muted = false
    /** Video mode, and whether it is filming right now: the shutter key shows a red dot or a square. */
    var video = false
    var filming = false
    protected val a = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val sans: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    protected val sansItalic: Typeface = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)

    abstract fun background(c: Canvas)

    protected fun fill(color: Int): Paint = a.apply { reset(); isAntiAlias = true; this.color = color }
    protected fun vgrad(t: Float, b: Float, vararg colors: Int): Paint =
        fill(Color.WHITE).apply { shader = LinearGradient(0f, t, 0f, b, colors, null, Shader.TileMode.CLAMP) }
    protected fun hgrad(l: Float, r: Float, vararg colors: Int): Paint =
        fill(Color.WHITE).apply { shader = LinearGradient(l, 0f, r, 0f, colors, null, Shader.TileMode.CLAMP) }
    protected fun line(color: Int, w: Float): Paint = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    protected fun rr(l: Float, t: Float, r: Float, b: Float) = RectF(l, t, r, b)

    protected fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = sans, align: Paint.Align = Paint.Align.CENTER, spacing: Float = 0f) {
        val p = fill(color); p.typeface = face; p.textSize = size; p.textAlign = align; p.letterSpacing = spacing
        c.drawText(s, x, y, p)
    }

    protected fun shadow(c: Canvas, r: RectF, rad: Float, blur: Float, alpha: Int, dy: Float) {
        val p = fill(Color.argb(alpha, 0, 0, 0)); p.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(rr(r.left, r.top + dy, r.right, r.bottom + dy), rad, rad, p)
    }

    protected fun trigger(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        val red = fill(Color.rgb(222, 36, 36))
        if (!video) glyph(c, Key.SHUTTER, x, y, s, color)
        else if (filming) c.drawRoundRect(rr(x - s * .75f, y - s * .75f, x + s * .75f, y + s * .75f), s * .15f, s * .15f, red)
        else c.drawCircle(x, y, s * .85f, red)
    }

    /** Little drawings for keys, centred at x,y inside a box of about 2*s. */
    protected fun glyph(c: Canvas, k: Key, x: Float, y: Float, s: Float, color: Int) {
        val st = line(color, s * .22f)
        val pa = Path()
        when (k) {
            Key.UP, Key.FLASH -> {
                pa.moveTo(x + s * .25f, y - s); pa.lineTo(x - s * .55f, y + s * .15f); pa.lineTo(x - s * .02f, y + s * .15f)
                pa.lineTo(x - s * .25f, y + s); pa.lineTo(x + s * .55f, y - s * .2f); pa.lineTo(x + s * .02f, y - s * .2f); pa.close()
                c.drawPath(pa, fill(color))
            }
            Key.LEFT, Key.TIMER -> {
                c.drawCircle(x, y, s * .8f, st); c.drawLine(x, y, x, y - s * .5f, st); c.drawLine(x, y, x + s * .4f, y, st)
            }
            Key.DOWN, Key.LENS -> { // two arrows chasing each other
                c.drawArc(rr(x - s * .8f, y - s * .8f, x + s * .8f, y + s * .8f), 200f, 130f, false, st)
                c.drawArc(rr(x - s * .8f, y - s * .8f, x + s * .8f, y + s * .8f), 20f, 130f, false, st)
                pa.moveTo(x + s * .95f, y - s * .75f); pa.lineTo(x + s * .75f, y - s * .1f); pa.lineTo(x + s * .25f, y - s * .5f); pa.close()
                pa.moveTo(x - s * .95f, y + s * .75f); pa.lineTo(x - s * .75f, y + s * .1f); pa.lineTo(x - s * .25f, y + s * .5f); pa.close()
                c.drawPath(pa, fill(color))
            }
            Key.RIGHT -> { // calendar
                c.drawRoundRect(rr(x - s * .75f, y - s * .6f, x + s * .75f, y + s * .8f), s * .15f, s * .15f, st)
                c.drawLine(x - s * .75f, y - s * .15f, x + s * .75f, y - s * .15f, st)
                c.drawLine(x - s * .35f, y - s * .9f, x - s * .35f, y - s * .5f, st); c.drawLine(x + s * .35f, y - s * .9f, x + s * .35f, y - s * .5f, st)
            }
            Key.PLAY -> {
                c.drawRoundRect(rr(x - s, y - s * .75f, x + s, y + s * .75f), s * .2f, s * .2f, st)
                pa.moveTo(x - s * .3f, y - s * .4f); pa.lineTo(x + s * .45f, y); pa.lineTo(x - s * .3f, y + s * .4f); pa.close(); c.drawPath(pa, fill(color))
            }
            Key.TRASH -> {
                c.drawLine(x - s * .8f, y - s * .6f, x + s * .8f, y - s * .6f, st); c.drawLine(x - s * .25f, y - s * .9f, x + s * .25f, y - s * .9f, st)
                pa.moveTo(x - s * .6f, y - s * .6f); pa.lineTo(x - s * .45f, y + s * .9f); pa.lineTo(x + s * .45f, y + s * .9f); pa.lineTo(x + s * .6f, y - s * .6f); c.drawPath(pa, st)
                c.drawLine(x - s * .15f, y - s * .2f, x - s * .12f, y + s * .5f, st); c.drawLine(x + s * .15f, y - s * .2f, x + s * .12f, y + s * .5f, st)
            }
            Key.SHUTTER -> {
                c.drawRoundRect(rr(x - s, y - s * .55f, x + s, y + s * .75f), s * .2f, s * .2f, st)
                c.drawCircle(x, y + s * .1f, s * .35f, st); c.drawLine(x - s * .4f, y - s * .8f, x + s * .1f, y - s * .8f, st)
            }
            Key.VIDEO -> { // camcorder
                c.drawRoundRect(rr(x - s, y - s * .6f, x + s * .3f, y + s * .6f), s * .2f, s * .2f, st)
                pa.moveTo(x + s * .45f, y); pa.lineTo(x + s, y - s * .5f); pa.lineTo(x + s, y + s * .5f); pa.close(); c.drawPath(pa, fill(color)); c.drawPath(pa, line(color, s * .15f))
            }
            Key.POWER -> {
                c.drawArc(rr(x - s * .8f, y - s * .7f, x + s * .8f, y + s * .9f), -55f, 290f, false, st); c.drawLine(x, y - s, x, y - s * .1f, st)
            }
            Key.MUTE -> { // loudspeaker, with waves or crossed out
                pa.moveTo(x - s, y - s * .35f); pa.lineTo(x - s * .55f, y - s * .35f); pa.lineTo(x, y - s * .85f); pa.lineTo(x, y + s * .85f); pa.lineTo(x - s * .55f, y + s * .35f); pa.lineTo(x - s, y + s * .35f); pa.close()
                c.drawPath(pa, fill(color))
                val w = line(color, s * .2f)
                if (muted) { c.drawLine(x + s * .35f, y - s * .4f, x + s * 1.05f, y + s * .4f, w); c.drawLine(x + s * 1.05f, y - s * .4f, x + s * .35f, y + s * .4f, w) }
                else for (r in floatArrayOf(.45f, .85f)) c.drawArc(rr(x - s * r + s * .1f, y - s * r, x + s * r + s * .1f, y + s * r), -45f, 90f, false, w)
            }
            else -> {}
        }
    }

    companion object {
        fun of(m: Model, height: Float, top: Float, bottom: Float, font: Typeface): Body = when (m) {
            Model.COMPACT -> CompactBody(height, top, bottom, font)
            Model.FLIP -> FlipBody(height, top, bottom, font)
            Model.WEBCAM -> WebcamBody(height, top, bottom, font)
        }
        val INK = Color.rgb(52, 58, 68)
    }
}

/** The back of a silver compact camera. */
class CompactBody(height: Float, top: Float, bottom: Float, font: Typeface) : Body(height, top, bottom, font) {
    private val y0 = top + 40f
    private val free: Float

    init {
        lcd.set(20f, y0 + 14f, 340f, y0 + 254f)
        val ctl = lcd.bottom + 30f
        free = max(0f, height - bottom - ctl - 286f)
        val g = free / 4
        btnPower(30f, top + 21f)
        // MODELO, mute and zoom sit in the same place in the three casings
        var y = ctl + 2f
        dial(20f, y)
        mute(180f, y + 23f)
        rocker(206f, y + 1f)
        y += 46f + 14f + g * 1.4f
        val px = 262f; val py = y + 68f
        dpad(px, py)
        small(Key.MENU, 22f, y + 8f, "MENÚ"); small(Key.PLAY, 104f, y + 8f, "VER")
        small(Key.TRASH, 22f, y + 78f, "BORRAR"); small(Key.IMPORT, 104f, y + 78f, "TU FOTO")
        y += 136f + 8f + g
        shutter(180f, y + 38f)
        mode(24f, y + 21f)
    }

    override fun background(c: Canvas) {
        c.drawColor(Color.rgb(20, 21, 24))
        val b = rr(3f, 3f, 357f, height - 3f)
        c.save()
        val clip = Path().apply { addRoundRect(b, 34f, 34f, Path.Direction.CW) }
        c.clipPath(clip)
        c.drawRect(b, vgrad(0f, height, Color.rgb(236, 239, 243), Color.rgb(205, 210, 217), Color.rgb(188, 194, 203), Color.rgb(214, 218, 224), Color.rgb(168, 174, 184)))
        val rnd = java.util.Random(2004)
        var y = 0f
        while (y < height) { // brushed metal
            val v = if (rnd.nextBoolean()) 255 else 60
            c.drawRect(0f, y, 360f, y + .6f, fill(Color.argb(rnd.nextInt(17), v, v, v))); y += .6f
        }
        c.drawRect(b, hgrad(0f, 360f, Color.argb(90, 40, 45, 55), 0, 0, 0, 0, 0, 0, Color.argb(100, 40, 45, 55)))
        c.restore()
        c.drawRoundRect(rr(4.2f, 4.2f, 355.8f, height - 4.2f), 33f, 33f, line(Color.argb(170, 255, 255, 255), 1.4f))
        // Header
        label(c, "Kompacta", 180f, top + 29f, 23f, Color.rgb(36, 54, 110), sansItalic, spacing = -.02f)
        label(c, "2.0", 316f, top + 22f, 15f, INK, sans); label(c, "MEGA PIXELS", 316f, top + 31f, 6.5f, INK, sans)
        // LCD frame
        val f = rr(8f, y0, 352f, lcd.bottom + 26f)
        c.drawRoundRect(rr(f.left - 1.5f, f.top - 1.5f, f.right + 1.5f, f.bottom + 2f), 15f, 15f, vgrad(f.top, f.bottom, Color.rgb(120, 126, 136), Color.rgb(250, 251, 253)))
        c.drawRoundRect(f, 14f, 14f, vgrad(f.top, f.bottom, Color.rgb(44, 46, 52), Color.rgb(14, 15, 18), Color.rgb(24, 25, 29)))
        c.drawRect(rr(lcd.left - 2, lcd.top - 2, lcd.right + 2, lcd.bottom + 2), fill(Color.BLACK))
        label(c, "LCD COLOR 1.8\"", 24f, lcd.bottom + 17f, 9f, Color.rgb(150, 156, 168), sans, Paint.Align.LEFT)
        label(c, "ZOOM DIGITAL 3x", 336f, lcd.bottom + 17f, 9f, Color.rgb(150, 156, 168), sans, Paint.Align.RIGHT)
        // Grip dots, only if there is room at the bottom
        val gy = height - bottom - 40f
        for (i in 0..2) for (j in 0..4) {
            c.drawCircle(300f + j * 9f, gy - 16f + i * 9f, 2.6f, fill(Color.argb(120, 60, 66, 76))); c.drawCircle(300f + j * 9f, gy - 15.2f + i * 9f, 2.2f, fill(Color.rgb(226, 229, 234)))
        }
        if (free > 60f) { label(c, "TARJETA SD", 26f, gy - 9f, 7.5f, INK, sans, Paint.Align.LEFT); label(c, "64 MB", 26f, gy + 2f, 10f, INK, sans, Paint.Align.LEFT) }
    }

    private fun raised(c: Canvas, r: RectF, rad: Float, pressed: Boolean) {
        if (!pressed) shadow(c, r, rad, 2.5f, 110, 1.8f)
        c.drawRoundRect(rr(r.left - 1f, r.top - 1f, r.right + 1f, r.bottom + 1f), rad + 1, rad + 1, fill(Color.rgb(118, 124, 134)))
        c.drawRoundRect(r, rad, rad, if (pressed) vgrad(r.top, r.bottom, Color.rgb(160, 166, 175), Color.rgb(196, 201, 208)) else vgrad(r.top, r.bottom, Color.rgb(252, 253, 254), Color.rgb(212, 216, 222), Color.rgb(180, 186, 195)))
        if (!pressed) c.drawRoundRect(rr(r.left + 1f, r.top + 1f, r.right - 1f, r.bottom - 1f), rad, rad, line(Color.argb(150, 255, 255, 255), 1f))
    }

    private fun btnPower(x: Float, y: Float) = buttons.add(Btn(Key.POWER, rr(x - 24, y - 21, x + 34, y + 19), true) { c, p ->
        raised(c, rr(x - 11, y - 11, x + 11, y + 11), 11f, p); glyph(c, Key.POWER, x, y, 5.5f, Color.rgb(40, 120, 60))
        c.drawCircle(x + 21f, y, 3f, fill(Color.rgb(60, 230, 90))); c.drawCircle(x + 20.2f, y - .8f, 1f, fill(Color.WHITE))
    })

    private fun dial(x: Float, y: Float) {
        val r = rr(x, y, x + 136f, y + 46f)
        buttons.add(Btn(Key.MODEL, rr(r.left, r.top - 8, r.right, r.bottom + 4)) { c, p ->
            c.drawRoundRect(rr(r.left, r.top, r.right, r.bottom), 23f, 23f, fill(Color.argb(60, 40, 46, 56)))
            val k = rr(r.left + 3, r.top + 3, r.left + 43, r.top + 43)
            raised(c, k, 20f, p)
            c.save(); c.rotate(if (p) 40f else 0f, k.centerX(), k.centerY())
            for (i in 0 until 24) {
                val t = Math.toRadians(i * 15.0); val cx = k.centerX(); val cy = k.centerY()
                c.drawLine(cx + 16.5f * cos(t).toFloat(), cy + 16.5f * sin(t).toFloat(), cx + 19.5f * cos(t).toFloat(), cy + 19.5f * sin(t).toFloat(), line(Color.argb(150, 80, 86, 96), 1f))
            }
            glyph(c, Key.SHUTTER, k.centerX(), k.centerY(), 8f, Color.rgb(36, 54, 110)); c.restore()
            label(c, "MODELO", r.left + 49f, r.top + 20f, 11f, INK, sans, Paint.Align.LEFT)
            label(c, "COMPACTA", r.left + 49f, r.top + 35f, 13f, Color.rgb(36, 54, 110), sans, Paint.Align.LEFT)
        })
    }

    private fun mute(x: Float, y: Float) = buttons.add(Btn(Key.MUTE, rr(x - 21, y - 31, x + 21, y + 27)) { c, p ->
        raised(c, rr(x - 18, y - 18, x + 18, y + 18), 18f, p); glyph(c, Key.MUTE, x - 1f, y, 8.5f, if (muted) Color.rgb(190, 40, 40) else INK)
    })

    private fun rocker(x: Float, y: Float) {
        val all = rr(x, y, x + 134f, y + 44f)
        fun half(k: Key, l: Float, r: Float, t: String) = buttons.add(Btn(k, rr(l, y - 9, r, y + 49)) { c, p ->
            c.save(); c.clipRect(l, y - 6, r, y + 52); raised(c, all, 12f, p); c.restore()
            label(c, t, (l + r) / 2, y + 28f, 18f, INK); if (k == Key.TELE) c.drawLine(l, y + 6, l, y + 38, line(Color.argb(140, 90, 96, 106), 1.2f))
        })
        half(Key.WIDE, x - 2, x + 67f, "W"); half(Key.TELE, x + 67f, x + 136f, "T")
    }

    private fun small(k: Key, x: Float, y: Float, t: String) {
        val r = rr(x, y, x + 70f, y + 34f)
        buttons.add(Btn(k, rr(x - 5, y - 5, x + 75, y + 58)) { c, p ->
            raised(c, r, 17f, p)
            val col = if (k == Key.TRASH) Color.rgb(180, 40, 40) else if (k == Key.PLAY) Color.rgb(30, 90, 190) else INK
            when (k) {
                Key.MENU -> for (i in -1..1) c.drawLine(r.centerX() - 8, r.centerY() + i * 5, r.centerX() + 8, r.centerY() + i * 5, line(col, 2f))
                Key.IMPORT -> { // a picture with an arrow going in
                    c.drawRoundRect(rr(r.centerX() - 10, r.centerY() - 7, r.centerX() + 10, r.centerY() + 8), 2f, 2f, line(col, 1.8f))
                    c.drawPath(Path().apply { moveTo(r.centerX() - 7, r.centerY() + 5); lineTo(r.centerX() - 2, r.centerY() - 1); lineTo(r.centerX() + 2, r.centerY() + 3); lineTo(r.centerX() + 4, r.centerY() + 1); lineTo(r.centerX() + 7, r.centerY() + 5) }, line(col, 1.6f))
                }
                else -> glyph(c, k, r.centerX(), r.centerY(), 8f, col)
            }
            label(c, t, r.centerX(), r.bottom + 14f, 10f, INK)
        })
    }

    private fun dpad(x: Float, y: Float) {
        val big = 66f; val ok = 25f
        buttons.add(Btn(Key.OK, rr(x - ok - 2, y - ok - 2, x + ok + 2, y + ok + 2), true) { c, p ->
            shadow(c, rr(x - big, y - big, x + big, y + big), big, 3f, 110, 2f)
            c.drawCircle(x, y, big + 1.2f, fill(Color.rgb(118, 124, 134)))
            c.drawCircle(x, y, big, vgrad(y - big, y + big, Color.rgb(250, 251, 252), Color.rgb(206, 211, 218), Color.rgb(176, 182, 191)))
            c.drawCircle(x, y, big - 1.5f, line(Color.argb(140, 255, 255, 255), 1.2f))
            glyph(c, Key.UP, x, y - 45, 8f, INK); glyph(c, Key.DOWN, x, y + 45, 8f, INK); glyph(c, Key.LEFT, x - 45, y, 8f, INK); glyph(c, Key.RIGHT, x + 45, y, 8f, INK)
            c.drawCircle(x, y, ok + 2f, fill(Color.rgb(110, 116, 126)))
            c.drawCircle(x, y, ok, if (p) vgrad(y - ok, y + ok, Color.rgb(150, 156, 166), Color.rgb(190, 195, 203)) else vgrad(y - ok, y + ok, Color.WHITE, Color.rgb(196, 202, 210)))
            label(c, "OK", x, y + 5.5f, 15f, INK)
        })
        fun side(k: Key, dx: Float, dy: Float) = buttons.add(Btn(k, rr(x + dx - 27, y + dy - 27, x + dx + 27, y + dy + 27), true) { c, p ->
            if (p) c.drawCircle(x + dx, y + dy, 19f, fill(Color.argb(60, 30, 36, 48)))
        })
        side(Key.UP, 0f, -46f); side(Key.DOWN, 0f, 46f); side(Key.LEFT, -46f, 0f); side(Key.RIGHT, 46f, 0f)
    }

    private fun shutter(x: Float, y: Float) = buttons.add(Btn(Key.SHUTTER, rr(x - 60, y - 44, x + 60, y + 44), true) { c, p ->
        val r = rr(x - 56, y - 33, x + 56, y + 33)
        shadow(c, r, 33f, 4f, 130, 3f)
        c.drawRoundRect(rr(r.left - 2, r.top - 2, r.right + 2, r.bottom + 2), 35f, 35f, vgrad(r.top, r.bottom, Color.rgb(110, 116, 126), Color.rgb(236, 238, 242)))
        val d = if (p) 1.5f else 0f
        c.drawRoundRect(r, 33f, 33f, if (p) vgrad(r.top, r.bottom, Color.rgb(140, 146, 156), Color.rgb(200, 205, 212)) else vgrad(r.top, r.bottom, Color.WHITE, Color.rgb(222, 226, 231), Color.rgb(160, 166, 176)))
        c.drawOval(rr(r.left + 14, r.top + 4 + d, r.right - 14, r.top + 26 + d), vgrad(r.top + 4, r.top + 26, Color.argb(if (p) 60 else 210, 255, 255, 255), 0))
        trigger(c, x, y + d, 13f, Color.rgb(36, 54, 110))
    })

    /** A little switch between photo and video. */
    private fun mode(x: Float, y: Float) = buttons.add(Btn(Key.VIDEO, rr(x - 8, y - 14, x + 90, y + 56)) { c, p ->
        val r = rr(x, y, x + 80f, y + 34f)
        c.drawRoundRect(rr(r.left, r.top, r.right, r.bottom + 1.2f), 17f, 17f, fill(Color.argb(170, 255, 255, 255)))
        c.drawRoundRect(r, 17f, 17f, fill(Color.rgb(150, 156, 166)))
        val k = if (video) rr(r.centerX(), r.top + 2, r.right - 2, r.bottom - 2) else rr(r.left + 2, r.top + 2, r.centerX(), r.bottom - 2)
        raised(c, k, 15f, p)
        val on = Color.rgb(36, 54, 110); val off = Color.rgb(96, 102, 112)
        glyph(c, Key.SHUTTER, r.left + 21f, r.centerY(), 8f, if (video) off else on); glyph(c, Key.VIDEO, r.right - 21f, r.centerY(), 8f, if (video) Color.rgb(200, 30, 30) else off)
        label(c, if (video) "VIDEO" else "FOTO", r.centerX(), r.bottom + 14f, 10f, INK)
    })
}

/** An open flip phone: screen on the lid, lit keypad below the hinge. */
class FlipBody(height: Float, top: Float, bottom: Float, font: Typeface) : Body(height, top, bottom, font) {
    private val hinge: Float
    /** Lowers the screen on tall phones so that the row below it lines up with the other casings. */
    private val dy = ((height - top - bottom - 614f) / 2).coerceIn(0f, 22f)
    private val shell = intArrayOf(Color.rgb(196, 30, 58), Color.rgb(140, 12, 36), Color.rgb(92, 4, 22))

    init {
        lcd.set(20f, top + 38f + dy, 340f, top + 278f + dy)
        val room = height - bottom - lcd.bottom
        hinge = lcd.bottom + (75f + max(0f, room - 390f) * .08f)
        strip(lcd.bottom + 28f)
        val y = hinge + 26f
        val avail = height - bottom - 8f - y
        val padR = min(62f, avail * .165f + 6f)
        nav(y, padR)
        val ky = y + padR * 2 + 8f
        val rowH = min(68f, (height - bottom - 12f - ky) / 4)
        val cells = listOf(
            Triple("1", "FECHA", Key.STAMP), Triple("2", "ZOOM +", Key.TELE), Triple("3", "LENTE", Key.LENS),
            Triple("4", "FLASH", Key.FLASH), Triple("5", "TU FOTO", Key.IMPORT), Triple("6", "TIMER", Key.TIMER),
            Triple("7", "BORRAR", Key.TRASH), Triple("8", "ZOOM -", Key.WIDE), Triple("9", "ENVIAR", Key.SHARE),
            Triple("*", "", Key.TONE), Triple("0", "VIDEO", Key.VIDEO), Triple("#", "", Key.TONE),
        )
        cells.forEachIndexed { i, (n, t, k) -> pad(20f + i % 3 * 108f, ky + i / 3 * rowH, 104f, rowH - 5f, n, t, k, i) }
    }

    override fun background(c: Canvas) {
        c.drawColor(Color.rgb(14, 12, 14))
        // Lid
        val lid = rr(4f, 4f, 356f, hinge - 2f)
        c.drawRoundRect(lid, 30f, 30f, hgrad(4f, 356f, shell[2], shell[0], shell[1], shell[0], shell[2]))
        c.drawRoundRect(lid, 30f, 30f, vgrad(lid.top, lid.bottom, Color.argb(130, 255, 255, 255), 0, 0, 0, Color.argb(110, 0, 0, 0)))
        c.drawRoundRect(rr(5f, 5f, 355f, hinge - 3f), 29f, 29f, line(Color.argb(120, 255, 210, 215), 1.2f))
        c.drawRoundRect(rr(9f, lcd.top - 11f, 351f, lcd.bottom + 16f), 12f, 12f, vgrad(top, lcd.bottom, Color.rgb(52, 52, 58), Color.rgb(8, 8, 10), Color.rgb(20, 20, 24)))
        c.drawRect(rr(lcd.left - 2, lcd.top - 2, lcd.right + 2, lcd.bottom + 2), fill(Color.BLACK))
        for (i in 0..6) c.drawRoundRect(rr(150f + i * 9f, top + 13f + dy / 2, 155f + i * 9f, top + 20f + dy / 2), 2.5f, 2.5f, fill(Color.rgb(50, 4, 14)))
        label(c, "Kompacta", 40f, top + 21f + dy / 2, 13f, Color.rgb(255, 225, 228), sansItalic, Paint.Align.LEFT); label(c, "VGA camera", 320f, top + 20f + dy / 2, 10f, Color.rgb(255, 205, 210), sans, Paint.Align.RIGHT)
        // Keypad half
        val base = rr(4f, hinge + 12f, 356f, height - 4f)
        c.drawRoundRect(base, 30f, 30f, vgrad(base.top, base.bottom, Color.rgb(58, 60, 68), Color.rgb(30, 31, 37), Color.rgb(18, 18, 22)))
        c.drawRoundRect(rr(5f, hinge + 13f, 355f, height - 5f), 29f, 29f, line(Color.argb(70, 255, 255, 255), 1.2f))
        // Hinge
        c.drawRoundRect(rr(50f, hinge - 6f, 310f, hinge + 16f), 9f, 9f, vgrad(hinge - 6f, hinge + 16f, Color.rgb(100, 102, 112), Color.rgb(232, 234, 240), Color.rgb(120, 122, 132), Color.rgb(40, 41, 47)))
        for (x in floatArrayOf(92f, 268f)) c.drawRect(x, hinge - 6f, x + 1.4f, hinge + 16f, fill(Color.argb(140, 0, 0, 0)))
    }

    private fun key(c: Canvas, r: RectF, rad: Float, p: Boolean) {
        val glow = fill(Color.argb(if (p) 210 else 95, 80, 170, 255)); glow.maskFilter = BlurMaskFilter(if (p) 7f else 4f, BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(r, rad, rad, glow)
        c.drawRoundRect(r, rad, rad, if (p) vgrad(r.top, r.bottom, Color.rgb(120, 190, 255), Color.rgb(60, 120, 210)) else vgrad(r.top, r.bottom, Color.rgb(94, 98, 112), Color.rgb(50, 53, 63), Color.rgb(38, 40, 49)))
        c.drawRoundRect(rr(r.left + .7f, r.top + .7f, r.right - .7f, r.bottom - .7f), rad, rad, line(Color.argb(80, 200, 225, 255), 1f))
    }

    private fun strip(y: Float) {
        val h = 38f
        fun one(k: Key, l: Float, r: Float, paint: (Canvas, RectF, Int) -> Unit) {
            val q = rr(l, y, r, y + h)
            buttons.add(Btn(k, rr(l - 3, y - 6, r + 3, y + h + 12)) { c, p ->
                c.drawRoundRect(rr(l - 1, y - 1, r + 1, y + h + 1.5f), 12f, 12f, fill(Color.rgb(60, 2, 14)))
                c.drawRoundRect(q, 11f, 11f, if (p) vgrad(y, y + h, Color.rgb(170, 174, 184), Color.rgb(210, 213, 220)) else vgrad(y, y + h, Color.WHITE, Color.rgb(218, 221, 228), Color.rgb(168, 172, 182)))
                paint(c, q, Color.rgb(110, 10, 32))
            })
        }
        one(Key.MODEL, 20f, 156f) { c, q, ink ->
            glyph(c, Key.SHUTTER, q.left + 20f, q.centerY(), 9f, ink)
            label(c, "MODELO", q.left + 38f, q.top + 16f, 10.5f, Body.INK, sans, Paint.Align.LEFT); label(c, "TAPITA", q.left + 38f, q.top + 30f, 13f, ink, sans, Paint.Align.LEFT)
        }
        one(Key.MUTE, 161f, 199f) { c, q, ink -> glyph(c, Key.MUTE, q.centerX() - 1f, q.centerY(), 8.5f, if (muted) Color.rgb(200, 30, 30) else Body.INK) }
        one(Key.WIDE, 206f, 270f) { c, q, _ -> label(c, "W", q.centerX(), q.centerY() + 6f, 17f, Body.INK) }
        one(Key.TELE, 276f, 340f) { c, q, _ -> label(c, "T", q.centerX(), q.centerY() + 6f, 17f, Body.INK) }
    }

    private fun pad(x: Float, y: Float, w: Float, h: Float, n: String, t: String, k: Key, i: Int) {
        val r = rr(x, y, x + w, y + h)
        buttons.add(Btn(k, rr(x - 2, y - 2, x + w + 2, y + h + 3), tone = i + 1) { c, p ->
            key(c, r, 10f, p)
            val ink = if (p) Color.rgb(10, 30, 70) else Color.rgb(170, 220, 255)
            if (t.length < 2) label(c, n, r.centerX(), r.centerY() + 8f, 23f, ink)
            else { label(c, n, r.left + 20f, r.centerY() + 8f, 23f, ink); label(c, if (k == Key.VIDEO && video) "FOTO" else t, r.left + 65f, r.centerY() + 4.5f, 11.5f, ink) }
        })
    }

    private fun nav(y: Float, r: Float) {
        val x = 180f; val cy = y + r; val ok = r * .42f
        fun soft(k: Key, l: Float, t: Float, b: Float, s: String, icon: Key?) {
            val q = rr(l, t, l + 82f, b)
            buttons.add(Btn(k, rr(q.left - 4, q.top - 3, q.right + 4, q.bottom + 3)) { c, p ->
                key(c, q, 12f, p); val ink = if (p) Color.rgb(10, 30, 70) else if (icon == Key.SHUTTER) Color.rgb(120, 255, 150) else if (icon == Key.POWER) Color.rgb(255, 110, 110) else Color.rgb(170, 220, 255)
                if (icon == Key.SHUTTER) trigger(c, q.centerX(), q.centerY(), 9f, ink) else if (icon != null) glyph(c, icon, q.centerX(), q.centerY(), 9f, ink) else label(c, s, q.centerX(), q.centerY() + 5f, 14f, ink)
            })
        }
        soft(Key.MENU, 18f, y, cy - 4f, "MENÚ", null); soft(Key.PLAY, 260f, y, cy - 4f, "FOTOS", null)
        soft(Key.SHUTTER, 18f, cy + 4f, y + 2 * r, "", Key.SHUTTER); soft(Key.POWER, 260f, cy + 4f, y + 2 * r, "", Key.POWER)
        buttons.add(Btn(Key.OK, rr(x - ok, cy - ok, x + ok, cy + ok), true) { c, p ->
            c.drawCircle(x, cy, r, vgrad(cy - r, cy + r, Color.rgb(246, 247, 250), Color.rgb(170, 174, 184), Color.rgb(110, 114, 124)))
            c.drawCircle(x, cy, r - 2.5f, vgrad(cy - r, cy + r, Color.rgb(190, 194, 202), Color.rgb(224, 227, 232), Color.rgb(160, 164, 174)))
            val d = r * .71f; val g = r * .13f; val ink = Color.rgb(60, 64, 74)
            glyph(c, Key.UP, x, cy - d, g, ink); glyph(c, Key.DOWN, x, cy + d, g, ink); glyph(c, Key.LEFT, x - d, cy, g, ink); glyph(c, Key.RIGHT, x + d, cy, g, ink)
            c.drawCircle(x, cy, ok + 1.5f, fill(Color.rgb(90, 94, 104)))
            c.drawCircle(x, cy, ok, if (p) fill(Color.rgb(120, 190, 255)) else vgrad(cy - ok, cy + ok, Color.WHITE, Color.rgb(184, 189, 198)))
            label(c, "OK", x, cy + 5f, 14f, ink)
        })
        val e = r * .72f; val z = r * .36f
        fun side(k: Key, dx: Float, dy: Float) = buttons.add(Btn(k, rr(x + dx - z, cy + dy - z, x + dx + z, cy + dy + z), true) { c, p ->
            if (p) c.drawCircle(x + dx, cy + dy, z * .8f, fill(Color.argb(120, 80, 170, 255)))
        })
        side(Key.UP, 0f, -e); side(Key.DOWN, 0f, e); side(Key.LEFT, -e, 0f); side(Key.RIGHT, e, 0f)
    }
}

/** The capture window of a webcam on an old computer desktop. */
class WebcamBody(height: Float, top: Float, bottom: Float, font: Typeface) : Body(height, top, bottom, font) {
    private val win = RectF()
    private val bar: Float

    init {
        bar = height - bottom - 34f
        val room = bar - top
        val gap = ((room - 580f) / 2).coerceIn(2f, 26f)
        win.set(6f, top + gap, 354f, top + gap + 572f)
        lcd.set(20f, win.top + 52f, 340f, win.top + 292f)
        val y0 = lcd.bottom + 12f; val y = y0 + 48f
        fun cell(k: Key, l: Float, t: Float, w: Float, h: Float, s: String, big: Boolean = false, more: Float = 2f, now: () -> String = { s }) {
            val r = rr(l, t, l + w, t + h)
            buttons.add(Btn(k, rr(l - 2, t - more, l + w + 2, t + h + min(more, 5f))) { c, p ->
                bevel(c, r, p); label(c, now(), r.centerX() + (if (p) 1f else 0f), r.centerY() + (if (big) 6f else 4.5f) + (if (p) 1f else 0f), if (big) 17f else 13f, Color.BLACK, if (big) sans else Typeface.SANS_SERIF)
            })
        }
        cell(Key.MODEL, 20f, y0, 136f, 40f, "Modelo: webcam", more = 8f)
        val q0 = rr(161f, y0, 199f, y0 + 40f)
        buttons.add(Btn(Key.MUTE, rr(159f, y0 - 8, 201f, y0 + 45f)) { c, p -> bevel(c, q0, p); glyph(c, Key.MUTE, q0.centerX() - 1f, q0.centerY(), 8.5f, if (muted) Color.rgb(190, 0, 0) else Color.BLACK) })
        cell(Key.SHUTTER, 20f, y, 212f, 48f, "", true) { if (!video) "Sacar foto" else if (filming) "Parar" else "Grabar video" }
        cell(Key.VIDEO, 240f, y, 100f, 48f, "") { if (video) "Modo foto" else "Modo video" }
        cell(Key.WIDE, 206f, y0, 64f, 40f, "Zoom -", more = 8f); cell(Key.TELE, 276f, y0, 64f, 40f, "Zoom +", more = 8f)
        val h = 36f; val y2 = y + 56f
        cell(Key.MENU, 20f, y2, 96f, h, "Menú"); cell(Key.PLAY, 124f, y2, 96f, h, "Mis fotos")
        cell(Key.STAMP, 20f, y2 + h + 8, 96f, h, "Fecha"); cell(Key.IMPORT, 124f, y2 + h + 8, 96f, h, "Abrir foto")
        cell(Key.TRASH, 20f, y2 + 2 * h + 16, 96f, h, "Borrar"); cell(Key.LENS, 124f, y2 + 2 * h + 16, 96f, h, "Lente")
        val s = 40f; val x = 224f + 1f; val ay = y2 + 3f
        fun arrow(k: Key, l: Float, t: Float, rot: Float) {
            val r = rr(l, t, l + s - 2, t + s - 2)
            buttons.add(Btn(k, r) { c, p ->
                bevel(c, r, p); c.save(); c.rotate(rot, r.centerX(), r.centerY())
                c.drawPath(Path().apply { moveTo(r.centerX(), r.centerY() - 6); lineTo(r.centerX() + 8, r.centerY() + 4); lineTo(r.centerX() - 8, r.centerY() + 4); close() }, fill(Color.BLACK)); c.restore()
            })
        }
        arrow(Key.UP, x + s, ay, 0f); arrow(Key.LEFT, x, ay + s, 270f); arrow(Key.RIGHT, x + 2 * s, ay + s, 90f); arrow(Key.DOWN, x + s, ay + 2 * s, 180f)
        cell(Key.OK, x + s, ay + s, s - 2, s - 2, "OK")
        val q = rr(win.right - 28f, win.top + 5f, win.right - 6f, win.top + 25f)
        buttons.add(Btn(Key.POWER, rr(q.left - 14, q.top - 8, q.right + 6, q.bottom + 8)) { c, p ->
            bevel(c, q, p); val st = line(Color.BLACK, 2.2f); c.drawLine(q.left + 7, q.top + 6, q.right - 7, q.bottom - 6, st); c.drawLine(q.right - 7, q.top + 6, q.left + 7, q.bottom - 6, st)
        })
    }

    private fun bevel(c: Canvas, r: RectF, pressed: Boolean, face: Int = Color.rgb(214, 210, 200)) {
        c.drawRect(r, fill(if (pressed) Color.rgb(196, 192, 182) else face))
        val hi = fill(Color.WHITE).color; val lo = Color.rgb(90, 88, 82)
        val a1 = if (pressed) lo else hi; val a2 = if (pressed) hi else lo
        c.drawRect(r.left, r.top, r.right, r.top + 1.5f, fill(a1)); c.drawRect(r.left, r.top, r.left + 1.5f, r.bottom, fill(a1))
        c.drawRect(r.left, r.bottom - 1.5f, r.right, r.bottom, fill(a2)); c.drawRect(r.right - 1.5f, r.top, r.right, r.bottom, fill(a2))
        if (!pressed) { c.drawRect(r.left + 1.5f, r.bottom - 3f, r.right - 1.5f, r.bottom - 1.5f, fill(Color.rgb(160, 156, 146))); c.drawRect(r.right - 3f, r.top + 1.5f, r.right - 1.5f, r.bottom - 1.5f, fill(Color.rgb(160, 156, 146))) }
    }

    override fun background(c: Canvas) {
        c.drawRect(0f, 0f, 360f, height, vgrad(0f, height, Color.rgb(14, 92, 104), Color.rgb(26, 128, 132), Color.rgb(12, 84, 98)))
        // A pixelated star tile as wallpaper
        for (j in 0..(height / 60).toInt()) for (i in 0..6) {
            val x = i * 60f + (if (j % 2 == 0) 0f else 30f); val y = j * 60f + 12f; val p = fill(Color.argb(38, 255, 255, 255))
            c.drawRect(x - 2, y - 8, x + 2, y + 8, p); c.drawRect(x - 8, y - 2, x + 8, y + 2, p)
        }
        shadow(c, win, 2f, 6f, 120, 4f)
        bevel(c, win, false)
        c.drawRect(win.left + 3, win.top + 3, win.right - 3, win.top + 27, hgrad(win.left, win.right, Color.rgb(16, 32, 130), Color.rgb(70, 140, 220)))
        val e = win.left + 16f; val m = win.top + 15f // eye-ball webcam
        c.drawCircle(e, m, 8f, fill(Color.rgb(230, 232, 238))); c.drawCircle(e, m, 4.5f, fill(Color.rgb(30, 34, 50))); c.drawCircle(e - 1.4f, m - 1.4f, 1.4f, fill(Color.WHITE))
        label(c, "Kompacta WebCam - conectada", win.left + 30f, win.top + 20f, 13.5f, Color.WHITE, sans, Paint.Align.LEFT)
        label(c, "Archivo    Ver    Cámara    Ayuda", win.left + 14f, win.top + 42f, 12f, Color.BLACK, Typeface.SANS_SERIF, Paint.Align.LEFT)
        val f = rr(lcd.left - 3, lcd.top - 3, lcd.right + 3, lcd.bottom + 3); bevel(c, f, true, Color.BLACK)
        val sb = rr(win.left + 6, win.bottom - 25, win.right - 6, win.bottom - 6); bevel(c, sb, true, Color.rgb(214, 210, 200))
        label(c, "320 x 240     USB 1.1     ${if (video) 24 else 15} fps", sb.left + 8, sb.bottom - 6, 11f, Color.BLACK, Typeface.SANS_SERIF, Paint.Align.LEFT)
        // The webcam itself sits on the desktop when there is room
        val free = bar - win.bottom
        if (free > 110f) {
            val x = 180f; val y = win.bottom + free * .44f; val r = min(46f, free * .3f)
            c.drawPath(Path().apply { moveTo(x + r * .5f, y + r * 1.05f); cubicTo(x + r * 2.4f, y + r * 1.5f, x + r * 1.6f, y - r * .6f, 362f, y + r * .2f) }, line(Color.rgb(40, 42, 50), 3.4f))
            c.drawOval(rr(x - r * 1.1f, y + r * .85f, x + r * 1.1f, y + r * 1.4f), fill(Color.argb(70, 0, 0, 0)))
            c.drawRoundRect(rr(x - r * .85f, y + r * .75f, x + r * .85f, y + r * 1.22f), r * .2f, r * .2f, vgrad(y + r * .75f, y + r * 1.22f, Color.rgb(120, 126, 140), Color.rgb(54, 58, 70)))
            c.drawCircle(x, y, r, fill(Color.WHITE).apply { shader = RadialGradient(x - r * .35f, y - r * .4f, r * 1.5f, intArrayOf(Color.WHITE, Color.rgb(214, 218, 228), Color.rgb(120, 126, 142)), null, Shader.TileMode.CLAMP) })
            c.drawCircle(x, y + r * .05f, r * .5f, fill(Color.rgb(70, 74, 88))); c.drawCircle(x, y + r * .05f, r * .42f, fill(Color.rgb(16, 18, 28)))
            c.drawCircle(x, y + r * .05f, r * .24f, fill(Color.rgb(44, 58, 130))); c.drawCircle(x - r * .12f, y - r * .08f, r * .09f, fill(Color.WHITE))
            c.drawCircle(x, y - r * .7f, r * .07f, fill(Color.rgb(70, 255, 110)))
        }
        // Taskbar
        c.drawRect(0f, bar, 360f, height, fill(Color.rgb(214, 210, 200))); c.drawRect(0f, bar, 360f, bar + 1.5f, fill(Color.WHITE))
        val s = rr(4f, bar + 5, 78f, bar + 30); bevel(c, s, false)
        c.save(); c.translate(s.left + 13, s.centerY()); val st = fill(Color.rgb(230, 120, 20)); c.drawRect(-1.5f, -7f, 1.5f, 7f, st); c.drawRect(-7f, -1.5f, 7f, 1.5f, st); c.drawRect(-3.5f, -3.5f, 3.5f, 3.5f, st); c.restore()
        label(c, "Inicio", s.left + 25, s.bottom - 7, 13.5f, Color.BLACK, sans, Paint.Align.LEFT)
        val t = rr(84f, bar + 5, 236f, bar + 30); bevel(c, t, true); label(c, "Kompacta WebCam", t.left + 8, t.bottom - 8, 12f, Color.BLACK, sans, Paint.Align.LEFT)
        val k = rr(292f, bar + 5, 354f, bar + 30); bevel(c, k, true)
        val n = Calendar.getInstance(); label(c, String.format(Locale.US, "%02d:%02d", n.get(Calendar.HOUR_OF_DAY), n.get(Calendar.MINUTE)), k.centerX(), k.bottom - 8, 13f, Color.BLACK, Typeface.SANS_SERIF)
    }
}
