package app.camara2004

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

enum class Move { PULSE, WIGGLE, BLINK, FLOAT }

/** Stickers drawn by hand, one character per pixel. "Half" art is mirrored to the right. */
class Art(val move: Move, private val half: Boolean, private vararg val rows: String) {
    val bitmap: Bitmap by lazy {
        val full = rows.map { if (half) it + it.reversed() else it }
        val w = full.maxOf { it.length }
        val b = Bitmap.createBitmap(w, full.size, Bitmap.Config.ARGB_8888)
        full.forEachIndexed { y, r -> r.forEachIndexed { x, ch -> COLORS[ch]?.let { b.setPixel(x, y, it) } } }
        b
    }

    companion object {
        private val COLORS = mapOf(
            'k' to Color.rgb(20, 10, 24), 'w' to Color.WHITE, 'r' to Color.rgb(235, 30, 50), 'd' to Color.rgb(160, 10, 40),
            'p' to Color.rgb(255, 150, 205), 'f' to Color.rgb(255, 40, 160), 'y' to Color.rgb(255, 232, 60), 'o' to Color.rgb(255, 150, 20),
            'b' to Color.rgb(40, 90, 240), 'c' to Color.rgb(90, 220, 255), 'g' to Color.rgb(80, 220, 60), 'h' to Color.rgb(20, 130, 40),
            'v' to Color.rgb(150, 50, 230), 'n' to Color.rgb(140, 80, 40), 's' to Color.rgb(200, 200, 214),
        )

        val ALL = listOf(
            Art(Move.PULSE, true, // heart
                "..kkk..", ".krrrk.", "krwrrrk", "krwrrrr", "krrrrrr", "krrrrrr", ".krrrrr", "..krrrr", "...krrr", "....krr", ".....kr", "......k"),
            Art(Move.WIGGLE, true, // star
                "......k", ".....ky", ".....ky", "....kyy", "kkkkkyy", "kywyyyy", ".kyyyyy", "..kyyyy", "..kyyyy", ".kyyyyo", ".kyyook", ".kook..", "..kk..."),
            Art(Move.BLINK, true, // sparkle
                ".....w", ".....w", ".....w", "....cw", "...ccw", "wwwwww", "wwwwww", "...ccw", "....cw", ".....w", ".....w", ".....w"),
            Art(Move.FLOAT, true, // butterfly
                ".kkk....", "kfpfk..k", "kfppfk.k", "kfpvpfkk", "kffpvffk", ".kfffffk", "..kkfffk", ".kvvffkk", "kvpvvkkk", "kvvvk..k", ".kkk...."),
            Art(Move.PULSE, true, // lips
                "...kk...", "..krrkk.", ".krrrrrk", "krrwrrrr", "kddddddd", ".krrrrrr", "..krrwrr", "...krrrr", "....kkkk"),
            Art(Move.WIGGLE, false, // cherries
                "........hhh.", ".......hggh.", "......nhhh..", ".....nn.....", "....n.n.....", "...n..n.....", "..kkk..n....", ".krrrk.kkk..", "krwrrkkrrrk.", "krrrrkrwrrrk", "krrrdkrrrrrk", ".kddkkrrrrdk", "..kk..kdddk.", ".......kkk.."),
            Art(Move.WIGGLE, true, // smiley
                "....kkk", "..kkyyy", ".kyyyyy", ".kyykyy", "kyyykyy", "kyyykyy", "kyyyyyy", "kykyyyy", "kyrkkkk", ".kyrrrr", ".kyyrrr", "..kkyyy", "....kkk"),
            Art(Move.WIGGLE, false, // tongue out, winking
                "....kkkkk....", "..kkyyyyykk..", ".kyyyyyyyyyk.", ".kykyyyyyyyk.", "kyykyyykkkyyk", "kyykyyyyyyyyk", "kyyyyyyyyyyyk", "kykyyyyyyykyk", "kyykkkkkkkyyk", ".kyyykffkyyk.", ".kyyykffkyyk.", "..kkyykkykk..", "....kkkkk...."),
            Art(Move.FLOAT, true, // skull with bow colours
                "..kkkkk", ".kwwwww", "kwwwwww", "kwwwwww", "kwkkkww", "kwkfkww", "kwkkkww", "kwwwwwk", ".kwwwww", "..kwkwk", "..kwkwk", "...kkkk"),
            Art(Move.PULSE, true, // crown
                "kk....k", "kyk..ky", "kyyk.ky", "kyyykyy", "kyyyyyy", "kyfyyyc", "kyyyyyy", "koooooo", "kkkkkkk"),
            Art(Move.FLOAT, false, // music notes
                "....kkkkkkkk", "....kvvvvvvk", "....kvvvvvvk", "....kvkkkkvk", "....kvk..kvk", "....kvk..kvk", "....kvk..kvk", ".kkkkvkkkkvk", "kvvvvvkvvvvk", "kvpvvvkvpvvk", "kvvvvkkvvvvk", ".kkkk..kkkk."),
            Art(Move.WIGGLE, false, // bolt
                "......kkkkk", ".....kyyyk.", "....kyyyk..", "...kyyyk...", "..kyyykkkk.", ".kyyyyyyyk.", ".kkkkyyyk..", "....kyyk...", "...kyyk....", "..kyyk.....", ".kyyk......", ".kyk.......", ".kk........"),
            Art(Move.WIGGLE, true, // paw
                "...kk...", "..knnk..", "..knnkkk", "kkknnknn", "knnkkknn", "knnnkkkk", ".knnknnn", "..kknnnn", "...knnnn", "...knnnn", "...knnkk", "....kk.."),
            Art(Move.WIGGLE, true, // flower
                "....kkk", "...kppp", "...kppp", ".kkkppp", "kpppkpk", "kppppky", "kpppkyy", "kppppky", ".kkpkkk", "..kpppp", "..kpppk", "...kkk."),
        )
    }
}

enum class Ink(val a: Int, val b: Int, val c: Int, val edge: Int) {
    PINK(Color.rgb(255, 40, 160), Color.rgb(255, 150, 215), Color.WHITE, Color.BLACK),
    GOLD(Color.rgb(255, 176, 20), Color.rgb(255, 236, 110), Color.WHITE, Color.rgb(80, 30, 0)),
    ICE(Color.rgb(50, 130, 255), Color.rgb(130, 230, 255), Color.WHITE, Color.rgb(0, 10, 70)),
    LIME(Color.rgb(60, 210, 30), Color.rgb(210, 255, 90), Color.WHITE, Color.rgb(0, 40, 0)),
    RAINBOW(0, 0, 0, Color.BLACK),
    SILVER(Color.rgb(150, 150, 170), Color.rgb(215, 215, 230), Color.WHITE, Color.BLACK),
}

/** Bitmap lettering filled with moving glitter. */
class Lettering(font: Typeface) {
    private val p = Paint().apply { typeface = font; textSize = 8f; isAntiAlias = false; color = Color.WHITE }
    private val cache = HashMap<String, Bitmap>()

    fun get(text: String, ink: Ink, t: Int): Bitmap = cache.getOrPut("$ink|$t|$text") { make(text, ink, t) }.also { if (cache.size > 400) cache.clear() }

    private fun make(text: String, ink: Ink, t: Int): Bitmap {
        val lines = text.split('\n')
        val w = lines.maxOf { p.measureText(it) }.toInt().coerceAtLeast(2) + 4; val h = lines.size * 10 + 4
        val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(m)
        lines.forEachIndexed { i, s -> c.drawText(s, ((w - p.measureText(s)) / 2).toInt().toFloat(), 9f + i * 10, p) }
        val src = IntArray(w * h); m.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && src[y * w + x] ushr 24 > 127
        for (y in 0 until h) for (x in 0 until w) {
            out[y * w + x] = if (on(x, y)) glitter(ink, x, y, t)
            else if (on(x - 1, y) || on(x + 1, y) || on(x, y - 1) || on(x, y + 1) || on(x - 1, y - 1) || on(x + 1, y + 1) || on(x - 1, y + 1) || on(x + 1, y - 1)) ink.edge else 0
        }
        m.setPixels(out, 0, w, 0, 0, w, h)
        return m
    }

    companion object {
        private fun hash(x: Int, y: Int): Int { var h = x * 374761393 + y * 668265263; h = (h xor (h ushr 13)) * 1274126177; return (h xor (h ushr 16)) and 0x7fffffff }

        fun glitter(ink: Ink, x: Int, y: Int, t: Int): Int {
            if (ink == Ink.RAINBOW) return Color.HSVToColor(floatArrayOf(((x * 14 + y * 6 - t * 360 / Flog.FRAMES) % 360 + 360) % 360f, .85f, 1f))
            return when ((hash(x, y) + t * 3) % 8) { 0 -> ink.c; 1, 2, 3 -> ink.b; else -> ink.a }
        }
    }
}
