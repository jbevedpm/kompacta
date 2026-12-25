package app.camara2004

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Minimal animated GIF writer: one shared palette (median cut) and LZW. Pure Kotlin. */
object Gif {
    /** [delay] in hundredths of a second. All frames are w*h ARGB. */
    fun write(frames: List<IntArray>, w: Int, h: Int, delay: Int, o: OutputStream) {
        val pal = palette(frames)
        val map = ByteArray(32768)
        for (i in map.indices) map[i] = nearest(pal, i shr 10 shl 3 or 4, (i shr 5 and 31) shl 3 or 4, (i and 31) shl 3 or 4).toByte()
        o.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(o, w); short(o, h); o.write(0xF7); o.write(0); o.write(0)
        for (c in pal) { o.write(c shr 16 and 255); o.write(c shr 8 and 255); o.write(c and 255) }
        o.write(byteArrayOf(0x21, 0xFF.toByte(), 11)); o.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII)); o.write(byteArrayOf(3, 1, 0, 0, 0))
        val idx = ByteArray(w * h)
        for (f in frames) {
            o.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 4)); short(o, delay); o.write(0); o.write(0)
            o.write(0x2C); short(o, 0); short(o, 0); short(o, w); short(o, h); o.write(0)
            for (i in idx.indices) {
                // A small ordered pattern hides the banding, in the style of the time
                val d = BAYER[(i / w and 3) * 4 + (i % w and 3)]; val c = f[i]
                val r = ((c shr 16 and 255) + d).coerceIn(0, 255) shr 3; val g = ((c shr 8 and 255) + d).coerceIn(0, 255) shr 3; val b = ((c and 255) + d).coerceIn(0, 255) shr 3
                idx[i] = map[r shl 10 or (g shl 5) or b]
            }
            lzw(idx, o)
        }
        o.write(0x3B)
    }

    private val BAYER = intArrayOf(-7, 1, -5, 3, 5, -3, 7, -1, -4, 4, -6, 2, 8, 0, 6, -2)

    private fun short(o: OutputStream, v: Int) { o.write(v and 255); o.write(v shr 8 and 255) }

    private fun nearest(p: IntArray, r: Int, g: Int, b: Int): Int {
        var best = 0; var bd = Int.MAX_VALUE
        for (i in p.indices) {
            val dr = (p[i] shr 16 and 255) - r; val dg = (p[i] shr 8 and 255) - g; val db = (p[i] and 255) - b
            val d = dr * dr * 3 + dg * dg * 5 + db * db * 2
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    private class Cube(val c: IntArray, val n: IntArray) {
        val count = n.sum()
        var axis = 0; var span = 0
        init {
            for (a in intArrayOf(10, 5, 0)) {
                val lo = c.minOf { it shr a and 31 }; val hi = c.maxOf { it shr a and 31 }
                if (hi - lo > span) { span = hi - lo; axis = a }
            }
        }
    }

    fun palette(frames: List<IntArray>): IntArray {
        val hist = IntArray(32768)
        for (f in frames) { var i = 0; while (i < f.size) { val c = f[i]; hist[(c shr 19 and 31) shl 10 or ((c shr 11 and 31) shl 5) or (c shr 3 and 31)]++; i += 3 } }
        val used = hist.indices.filter { hist[it] > 0 }
        val cubes = arrayListOf(Cube(used.toIntArray(), IntArray(used.size) { hist[used[it]] }))
        while (cubes.size < 256) {
            // Weighting by the square root keeps small areas of vivid colour alive
            val q = cubes.filter { it.span > 0 }.maxByOrNull { Math.sqrt(it.count.toDouble()) * it.span } ?: break
            val order = q.c.indices.sortedBy { q.c[it] shr q.axis and 31 }
            var s = 0; var cut = 0
            while (cut < order.size - 1 && s < q.count / 2) s += q.n[order[cut++]]
            cut = cut.coerceIn(1, order.size - 1)
            cubes.remove(q)
            for (part in listOf(order.subList(0, cut), order.subList(cut, order.size))) cubes.add(Cube(IntArray(part.size) { q.c[part[it]] }, IntArray(part.size) { q.n[part[it]] }))
        }
        val out = IntArray(256)
        cubes.forEachIndexed { i, q ->
            var r = 0L; var g = 0L; var b = 0L
            for (k in q.c.indices) { r += (q.c[k] shr 10).toLong() * q.n[k]; g += (q.c[k] shr 5 and 31).toLong() * q.n[k]; b += (q.c[k] and 31).toLong() * q.n[k] }
            fun up(v: Long) = (v * 255 / 31 / q.count).toInt()
            out[i] = up(r) shl 16 or (up(g) shl 8) or up(b)
        }
        return out
    }

    private fun lzw(px: ByteArray, o: OutputStream) {
        o.write(8)
        val buf = ByteArrayOutputStream(px.size / 2)
        var acc = 0; var bits = 0
        fun put(code: Int, size: Int) { acc = acc or (code shl bits); bits += size; while (bits >= 8) { buf.write(acc and 255); acc = acc ushr 8; bits -= 8 } }
        val clear = 256; val end = 257
        val keys = IntArray(8192); val vals = IntArray(8192)
        var next = 258; var size = 9
        fun reset() { keys.fill(-1); next = 258; size = 9 }
        reset(); put(clear, size)
        var cur = px[0].toInt() and 255
        for (i in 1 until px.size) {
            val k = px[i].toInt() and 255; val key = cur shl 8 or k
            var h = (key * -1640531527 ushr 19) and 8191
            while (keys[h] != -1 && keys[h] != key) h = h + 1 and 8191
            if (keys[h] == key) { cur = vals[h]; continue }
            put(cur, size)
            if (next < 4096) {
                keys[h] = key; vals[h] = next
                if (next == 1 shl size) size++
                next++
            } else { put(clear, size); reset() }
            cur = k
        }
        put(cur, size); put(end, size); if (bits > 0) buf.write(acc and 255)
        val all = buf.toByteArray(); var p = 0
        while (p < all.size) { val n = minOf(255, all.size - p); o.write(n); o.write(all, p, n); p += n }
        o.write(0)
    }
}
