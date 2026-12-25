package app.camara2004

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Something the person placed on the picture. Position is relative to the canvas, size is relative to its width. */
class Item(val art: Art?, var text: String, var ink: Ink, var x: Float, var y: Float, var size: Float, var angle: Float = 0f)

enum class Theme(val title: String, val bg: Int, val tile: Int, val panel: Int, val ink: Ink, val a: Int, val b: Int) {
    NOCHE("NOCHE", Color.rgb(16, 8, 20), Color.rgb(80, 14, 62), Color.rgb(34, 16, 42), Ink.PINK, Color.rgb(255, 40, 160), Color.BLACK),
    CHICLE("CHICLE", Color.rgb(255, 176, 220), Color.rgb(255, 214, 238), Color.rgb(255, 238, 248), Ink.PINK, Color.rgb(255, 90, 180), Color.WHITE),
    CIBER("CÍBER", Color.rgb(4, 18, 60), Color.rgb(10, 50, 130), Color.rgb(8, 32, 90), Ink.ICE, Color.rgb(60, 200, 255), Color.rgb(8, 20, 90)),
    ACIDO("ÁCIDO", Color.rgb(24, 24, 24), Color.rgb(60, 90, 10), Color.rgb(12, 12, 12), Ink.LIME, Color.rgb(190, 255, 30), Color.BLACK),
    VIOLETA("VIOLETA", Color.rgb(74, 24, 130), Color.rgb(104, 44, 170), Color.rgb(50, 12, 96), Ink.GOLD, Color.rgb(255, 210, 60), Color.rgb(120, 40, 200)),
}

enum class Frame(val title: String) { NONE("SIN MARCO"), GLITTER("BRILLO"), STARS("ESTRELLAS"), HEARTS("CORAZONES"), CHECKS("DAMERO"), FILM("ROLLO"), NEON("NEÓN") }

/** The decorated picture. Draws any of its [FRAMES] animation steps on any canvas, in units where the width is 360. */
class Flog(val photo: Bitmap, private val letters: Lettering) {
    companion object { const val FRAMES = 8; const val W = 360f }

    var theme = Theme.NOCHE
    var frame = Frame.GLITTER
    var sparkles = 1
    var story = true
    var nick = "mi flog"
    var caption = "aGrEgAmE!! fIrMeN"
    val items = ArrayList<Item>()

    /** Height in units for the current format. */
    val height: Float get() = if (story) 640f else (W * photo.height / photo.width).coerceIn(200f, 640f)

    // Since Android 10 paints smooth bitmaps by default; pixel art must stay sharp
    private val p = Paint().apply { isFilterBitmap = false }
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
    private val spots: List<FloatArray> = findSpots()

    private fun photoRect(): RectF {
        if (!story) return RectF(0f, 0f, W, height)
        val aw = 324f; val ah = 414f
        val k = min(aw / photo.width, ah / photo.height)
        val w = photo.width * k; val h = photo.height * k
        val cy = (640f + 56f - 98f) / 2 - 2f // title, photo and caption are centred as one block
        return RectF((W - w) / 2, cy - h / 2, (W + w) / 2, cy + h / 2)
    }

    /** Glitter goes where the picture shines. */
    private fun findSpots(): List<FloatArray> {
        val w = 48; val h = max(8, 48 * photo.height / photo.width)
        val s = Bitmap.createScaledBitmap(photo, w, h, true); val px = IntArray(w * h); s.getPixels(px, 0, w, 0, 0, w, h)
        val rnd = java.util.Random(5)
        val shine = IntArray(px.size) { val v = px[it]; (v shr 16 and 255) + (v shr 8 and 255) * 2 + (v and 255) + rnd.nextInt(420) }
        val order = px.indices.sortedByDescending { shine[it] }
        val out = ArrayList<FloatArray>()
        for (i in order) {
            val x = (i % w + .5f) / w; val y = (i / w + .5f) / h
            if (out.all { abs(it[0] - x) + abs(it[1] - y) > .10f }) out.add(floatArrayOf(x, y, 2f + rnd.nextInt(3), rnd.nextInt(FRAMES).toFloat()))
            if (out.size >= 46) break
        }
        return out
    }

    fun draw(c: Canvas, t: Int, selected: Item? = null) {
        val r = photoRect()
        if (story) page(c, r, t)
        c.drawBitmap(photo, null, r, soft)
        c.save(); c.clipRect(r)
        sparkle(c, r, t)
        c.restore()
        frame(c, r, t)
        for (i in items) item(c, i, t, i === selected)
    }

    // ---- the page around the photo, for stories

    private fun page(c: Canvas, r: RectF, t: Int) {
        c.drawColor(theme.bg)
        val star = arrayOf("....#....", "...###...", "...###...", "#########", ".#######.", "..#####..", ".###.###.", ".##...##.", "#.......#")
        p.color = theme.tile
        for (j in 0..11) for (i in 0..6) {
            val ox = i * 60f + (if (j % 2 == 0) 6f else 36f); val oy = j * 56f + 10f
            star.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch == '#') c.drawRect(ox + x * 3, oy + y * 3, ox + x * 3 + 3, oy + y * 3 + 3, p) } }
        }
        val top = r.top - 76f
        panel(c, RectF(10f, top, 350f, top + 58f))
        letters(c, nick, theme.ink, t, 180f, top + 29f, 310f, 56f)
        val under = RectF(10f, r.bottom + 18f, 350f, r.bottom + 118f)
        panel(c, under)
        letters(c, caption, if (theme.ink == Ink.PINK) Ink.SILVER else theme.ink, t, 180f, under.top + 30f, 318f, 46f)
        divider(c, under.top + 56f, t)
        letters(c, "visitas: 002004", Ink.LIME, 0, 180f, under.top + 79f, 200f, 22f)
        val b = RectF(r.left - 6, r.top - 6, r.right + 6, r.bottom + 6)
        p.color = theme.a; c.drawRect(b, p); p.color = theme.b; c.drawRect(b.left + 2, b.top + 2, b.right - 2, b.bottom - 2, p)
    }

    private fun panel(c: Canvas, r: RectF) {
        p.color = theme.a; c.drawRect(r, p); p.color = theme.panel; c.drawRect(r.left + 3, r.top + 3, r.right - 3, r.bottom - 3, p)
        p.color = theme.a; for (x in floatArrayOf(r.left - 2, r.right - 6)) for (y in floatArrayOf(r.top - 2, r.bottom - 6)) c.drawRect(x, y, x + 8, y + 8, p)
    }

    private fun divider(c: Canvas, y: Float, t: Int) {
        for (i in 0 until 40) { p.color = Lettering.glitter(theme.ink, i, 3, t); c.drawRect(100f + i * 4, y, 104f + i * 4, y + 4, p) }
    }

    /** Pixel lettering, enlarged by whole steps as far as it fits. */
    private fun letters(c: Canvas, s: String, ink: Ink, t: Int, x: Float, y: Float, maxW: Float, maxH: Float) {
        if (s.isBlank()) return
        val b = letters.get(s, ink, t)
        val k = min(maxW / b.width, maxH / b.height).let { if (it >= 1f) (it * 2).toInt() / 2f else it }
        p.color = Color.BLACK
        c.drawBitmap(b, null, RectF(x - b.width * k / 2, y - b.height * k / 2, x + b.width * k / 2, y + b.height * k / 2), p)
    }

    // ---- on the photo

    private fun sparkle(c: Canvas, r: RectF, t: Int) {
        val n = when (sparkles) { 0 -> 0; 1 -> 18; else -> spots.size }
        for (i in 0 until n) {
            val s = spots[i]
            val phase = (t + s[3].toInt()) % FRAMES
            val grow = when (phase) { 0 -> .4f; 1 -> .8f; 2 -> 1f; 3 -> .7f; 4 -> .3f; else -> 0f }
            if (grow == 0f) continue
            val u = 1.6f; val x = r.left + s[0] * r.width(); val y = r.top + s[1] * r.height()
            val len = (s[2] * 2.6f * grow).toInt()
            p.color = Color.WHITE
            c.drawRect(x - len * u, y - u / 2, x + len * u, y + u / 2, p); c.drawRect(x - u / 2, y - len * u, x + u / 2, y + len * u, p)
            val q = len / 3f * u; c.drawRect(x - q, y - q, x + q, y + q, p)
        }
    }

    private fun frame(c: Canvas, r: RectF, t: Int) {
        val u = 3f; val nx = (r.width() / u).toInt(); val ny = (r.height() / u).toInt()
        fun dot(x: Int, y: Int, color: Int) {
            p.color = color
            c.drawRect(r.left + x * u, r.top + y * u, if (x == nx - 1) r.right else r.left + (x + 1) * u, if (y == ny - 1) r.bottom else r.top + (y + 1) * u, p)
        }
        fun edge(size: Int, paint: (Int, Int, Int) -> Int?) {
            for (y in 0 until ny) for (x in 0 until nx) {
                val d = min(min(x, nx - 1 - x), min(y, ny - 1 - y))
                if (d < size) paint(x, y, d)?.let { dot(x, y, it) }
            }
        }
        when (frame) {
            Frame.NONE -> {}
            Frame.GLITTER -> edge(5) { x, y, d -> if (d == 4 || d == 0) theme.ink.edge else Lettering.glitter(theme.ink, x, y, t) }
            Frame.NEON -> edge(4) { x, y, d -> val on = (x + y + t * 6) / 12 % 4 != 0; if (d == 1 || d == 2) (if (on) theme.a else Color.WHITE) else Color.argb(110, Color.red(theme.a), Color.green(theme.a), Color.blue(theme.a)) }
            Frame.CHECKS -> edge(8) { x, y, _ -> if (((x + t) / 4 + y / 4) % 2 == 0) theme.a else theme.b }
            Frame.FILM -> {
                p.color = Color.rgb(16, 14, 16); val h = 24f
                c.drawRect(r.left, r.top, r.right, r.top + h, p); c.drawRect(r.left, r.bottom - h, r.right, r.bottom, p)
                p.color = Color.rgb(240, 236, 224); var x = r.left + 6f
                while (x < r.right - 6) { c.drawRect(x, r.top + 7, x + 10, r.top + 17, p); c.drawRect(x, r.bottom - 17, x + 10, r.bottom - 7, p); x += 20f }
            }
            Frame.STARS, Frame.HEARTS -> {
                edge(3) { _, _, d -> if (d == 1) Color.WHITE else theme.a }
                val art = Art.ALL[if (frame == Frame.STARS) 1 else 0].bitmap
                val nX = (r.width() / 36).toInt(); val nY = (r.height() / 36).toInt()
                var i = 0
                fun one(x: Float, y: Float) { val s = if ((i++ + t / 2) % 2 == 0) 26f else 20f; stamp(c, art, x, y, s, 0f) }
                for (k in 0..nX) { val x = r.left + 12 + (r.width() - 24) * k / nX; one(x, r.top + 12); one(x, r.bottom - 12) }
                for (k in 1 until nY) { val y = r.top + 12 + (r.height() - 24) * k / nY; one(r.left + 12, y); one(r.right - 12, y) }
            }
        }
    }

    private fun stamp(c: Canvas, b: Bitmap, x: Float, y: Float, w: Float, angle: Float) {
        val h = w * b.height / b.width
        p.color = Color.BLACK // a translucent colour would fade the bitmap
        c.save(); c.translate(x, y); c.rotate(angle); c.drawBitmap(b, null, RectF(-w / 2, -h / 2, w / 2, h / 2), p); c.restore()
    }

    private fun bitmapOf(i: Item, t: Int) = i.art?.bitmap ?: letters.get(i.text, i.ink, t)

    private fun item(c: Canvas, i: Item, t: Int, selected: Boolean) {
        val b = bitmapOf(i, t); var w = i.size * W; var a = i.angle; var y = i.y * height
        val wave = sin(t * 2 * PI / FRAMES).toFloat()
        when (i.art?.move) {
            Move.PULSE -> w *= if (t % 4 < 2) 1.08f else .96f
            Move.WIGGLE -> a += if (t % 4 < 2) 7f else -7f
            Move.BLINK -> w *= floatArrayOf(1f, .8f, .45f, .2f, .1f, .35f, .7f, .95f)[t]
            Move.FLOAT -> y += wave * 5f
            null -> {}
        }
        stamp(c, b, i.x * W, y, w, a)
        if (selected) {
            val bw = i.size * W / 2 + 6; val bh = bw * b.height / b.width + 4
            c.save(); c.translate(i.x * W, i.y * height); c.rotate(i.angle)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = Color.BLACK; c.drawRect(-bw - 1, -bh - 1, bw + 1, bh + 1, p); p.color = Color.WHITE; c.drawRect(-bw, -bh, bw, bh, p)
            p.style = Paint.Style.FILL; c.restore()
        }
    }

    /** Topmost item near a point in 0..1 coordinates. */
    fun at(x: Float, y: Float): Item? = items.lastOrNull {
        val b = bitmapOf(it, 0); val w = max(it.size * W, 44f) / 2 + 8; val h = max(it.size * W * b.height / b.width, 44f) / 2 + 8
        val dx = (x - it.x) * W; val dy = (y - it.y) * height; val r = Math.toRadians(-it.angle.toDouble())
        val rx = dx * Math.cos(r) - dy * Math.sin(r); val ry = dx * Math.sin(r) + dy * Math.cos(r)
        abs(rx) < w && abs(ry) < h
    }

    fun render(width: Int, t: Int): Bitmap {
        val k = width / W
        val b = Bitmap.createBitmap(width and -2, (height * k).toInt() and -2, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.scale(k, k); draw(c, t); return b
    }
}
