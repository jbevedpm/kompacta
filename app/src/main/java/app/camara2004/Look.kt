package app.camara2004

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Pure Kotlin image pipeline that degrades a clean photo into a mid-2000s one. No Android classes here. */
class Look(
    val exposure: Float,
    val contrast: Float,
    val shoulder: Float,
    val blackLift: Float,
    val wbR: Float, val wbG: Float, val wbB: Float,
    val shadowR: Float, val shadowG: Float, val shadowB: Float,
    val saturation: Float,
    val barrel: Float,
    val aberration: Float,
    val vignette: Float,
    val blur: Int,
    val sharpen: Float,
    val sharpenRadius: Int,
    val lumaNoise: Float,
    val chromaNoise: Float,
    val chromaCell: Int,
    val bloom: Float,
    val smear: Float,
    val rowNoise: Float,
    val flashPower: Float,
    val flashAmbient: Float,
)

/** Where the flash lands, in 0..1 coordinates; radius is relative to the long side. */
class Flash(val x: Float = .5f, val y: Float = .48f, val radius: Float = .5f)

object Looks {
    val COMPACT = Look(
        exposure = 1.10f, contrast = .56f, shoulder = .82f, blackLift = 7f,
        wbR = 1.0f, wbG = 1.0f, wbB = 1.035f, shadowR = 1f, shadowG = 0f, shadowB = 5f,
        saturation = 1.2f, barrel = .035f, aberration = .0016f, vignette = .16f,
        blur = 1, sharpen = 1.15f, sharpenRadius = 2,
        lumaNoise = 9f, chromaNoise = 11f, chromaCell = 6,
        bloom = .30f, smear = .5f, rowNoise = 0f, flashPower = 1.62f, flashAmbient = .46f,
    )
    val WEBCAM = Look(
        exposure = 1.16f, contrast = .20f, shoulder = .70f, blackLift = 17f,
        wbR = .95f, wbG = 1.04f, wbB = 1.02f, shadowR = -2f, shadowG = 3f, shadowB = 8f,
        saturation = .72f, barrel = .05f, aberration = .0022f, vignette = .30f,
        blur = 1, sharpen = 1.1f, sharpenRadius = 1,
        lumaNoise = 8f, chromaNoise = 9f, chromaCell = 4,
        bloom = .42f, smear = 0f, rowNoise = 2.2f, flashPower = 1.2f, flashAmbient = .7f,
    )
    val FLIP = Look(
        exposure = 1.04f, contrast = .10f, shoulder = .74f, blackLift = 22f,
        wbR = 1.05f, wbG = 1.0f, wbB = .92f, shadowR = 7f, shadowG = 0f, shadowB = 7f,
        saturation = .86f, barrel = .03f, aberration = .003f, vignette = .34f,
        blur = 2, sharpen = 1.5f, sharpenRadius = 2,
        lumaNoise = 6f, chromaNoise = 10f, chromaCell = 7,
        bloom = .38f, smear = .8f, rowNoise = 1f, flashPower = 1.42f, flashAmbient = .56f,
    )
}

/** Arrays kept from one small frame to the next, one set per thread: video would otherwise fill the memory with rubbish. */
private class Shelf {
    private val kept = arrayOfNulls<FloatArray>(12)
    fun get(slot: Int, n: Int): FloatArray {
        if (n > 480 * 360) return FloatArray(n) // photos are big and rare
        return kept[slot]?.takeIf { it.size == n } ?: FloatArray(n).also { kept[slot] = it }
    }
}

object Darkroom {
    private val shelves = object : ThreadLocal<Shelf>() { override fun initialValue() = Shelf() }

    /** Processes [px] (ARGB, w*h) in place. */
    fun develop(px: IntArray, w: Int, h: Int, k: Look, flash: Flash?, seed: Int) {
        val n = w * h
        val sh = shelves.get()!!
        val r = sh.get(0, n); val g = sh.get(1, n); val b = sh.get(2, n)
        val mean = meanLuma(px, n)
        // A cheap meter pulls towards mid grey, but only half way.
        val auto = (118f / mean).pow(.35f).coerceIn(.86f, 1.35f)
        // In daylight the flash barely shows; in a dark room it is the only light.
        val night = ((150f - mean) / 80f).coerceIn(.12f, 1f)
        lens(px, w, h, k, flash, auto, night, r, g, b)
        light(r, g, b, w, h, k, flash == null)
        for (p in arrayOf(r, g, b)) {
            if (k.blur > 0) boxBlur(p, w, h, k.blur)
        }
        sharpen(r, g, b, w, h, k)
        tone(r, g, b, px, w, h, k, seed)
    }

    /** Average brightness, as the meter of the camera sees it. */
    private fun meanLuma(px: IntArray, n: Int): Float {
        var s = 0L; var c = 0
        var i = 0
        while (i < n) {
            val p = px[i]
            s += ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 150 + (p and 255) * 29) shr 8
            c++; i += 13
        }
        return max(12f, s.toFloat() / c)
    }

    private fun lens(px: IntArray, w: Int, h: Int, k: Look, flash: Flash?, auto: Float, night: Float, r: FloatArray, g: FloatArray, b: FloatArray) {
        val cx = (w - 1) / 2f; val cy = (h - 1) / 2f
        val inv = 1f / (cx * cx + cy * cy)
        val long = max(w, h).toFloat()
        val amb = auto + (k.flashAmbient - auto) * night
        val pow = auto * 1.04f + (k.flashPower - auto * 1.04f) * night
        val norm = 1f + k.barrel // keeps the corners inside the frame
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                val r2 = (dx * dx + dy * dy) * inv
                val s = (1f + k.barrel * r2) / norm
                val ca = k.aberration * r2
                var gain = k.exposure * (1f - k.vignette * r2 * (.35f + .65f * r2))
                if (flash != null) {
                    val fx = (x - flash.x * w) / long; val fy = (y - flash.y * h) / long
                    val d2 = (fx * fx + fy * fy) / (flash.radius * flash.radius)
                    gain *= amb + (pow - amb) / (1f + .35f * d2 + .45f * d2 * d2)
                } else gain *= auto
                val i = y * w + x
                r[i] = sample(px, w, h, cx + dx * s * (1f + ca), cy + dy * s * (1f + ca), 16) * gain * k.wbR * (if (flash != null) .985f else 1f)
                g[i] = sample(px, w, h, cx + dx * s, cy + dy * s, 8) * gain * k.wbG
                b[i] = sample(px, w, h, cx + dx * s * (1f - ca), cy + dy * s * (1f - ca), 0) * gain * k.wbB * (if (flash != null) 1.03f else 1f)
            }
        }
    }

    private fun sample(px: IntArray, w: Int, h: Int, fx: Float, fy: Float, sh: Int): Float {
        val x = fx.coerceIn(0f, w - 1.001f); val y = fy.coerceIn(0f, h - 1.001f)
        val x0 = x.toInt(); val y0 = y.toInt()
        val ax = x - x0; val ay = y - y0
        val i = y0 * w + x0
        val a = (px[i] shr sh and 255).toFloat(); val bb = (px[i + 1] shr sh and 255).toFloat()
        val c = (px[i + w] shr sh and 255).toFloat(); val d = (px[i + w + 1] shr sh and 255).toFloat()
        val t = a + (bb - a) * ax
        return t + (c + (d - c) * ax - t) * ay
    }

    /** Glow around blown areas plus the vertical streak of an overloaded CCD. */
    private fun light(r: FloatArray, g: FloatArray, b: FloatArray, w: Int, h: Int, k: Look, streaks: Boolean) {
        val q = 4; val lw = (w + q - 1) / q; val lh = (h + q - 1) / q
        val hi = shelves.get()!!.get(3, lw * lh)
        for (y in 0 until lh) for (x in 0 until lw) {
            val i = min(h - 1, y * q + 1) * w + min(w - 1, x * q + 1)
            val l = r[i] * .3f + g[i] * .59f + b[i] * .11f
            hi[y * lw + x] = max(0f, l - 222f)
        }
        val streak = FloatArray(lw)
        if (streaks && k.smear > 0f) for (x in 0 until lw) {
            var c = 0; var s = 0f
            for (y in 0 until lh) { val v = hi[y * lw + x]; if (v > 26f) { c++; s += min(v, 90f) } }
            val part = c.toFloat() / lh
            // small, very bright spots smear; a whole bright sky does not
            if (part > .004f && part < .10f) streak[x] = k.smear * min(26f, s / c * .45f) * (1f - part * 10f)
        }
        val rad = max(2, max(lw, lh) / 60)
        repeat(2) { boxBlur(hi, lw, lh, rad) }
        for (y in 0 until h) for (x in 0 until w) {
            val lx = x / q; val i = y * w + x
            val gl = bil(hi, lw, lh, (x + .5f) / q - .5f, (y + .5f) / q - .5f) * k.bloom
            val st = streak[lx]
            r[i] += gl + st; g[i] += gl * .92f + st * .72f; b[i] += gl * 1.08f + st
        }
    }

    private fun bil(p: FloatArray, w: Int, h: Int, fx: Float, fy: Float): Float {
        val x = fx.coerceIn(0f, w - 1.001f); val y = fy.coerceIn(0f, h - 1.001f)
        val x0 = x.toInt(); val y0 = y.toInt(); val ax = x - x0; val ay = y - y0; val i = y0 * w + x0
        val t = p[i] + (p[i + 1] - p[i]) * ax
        val u = p[i + w] + (p[i + w + 1] - p[i + w]) * ax
        return t + (u - t) * ay
    }

    fun boxBlur(p: FloatArray, w: Int, h: Int, rad: Int) {
        val d = 1f / (2 * rad + 1)
        val line = FloatArray(max(w, h))
        for (y in 0 until h) {
            val o = y * w
            var s = p[o] * (rad + 1)
            for (x in 1..rad) s += p[o + min(w - 1, x)]
            for (x in 0 until w) {
                line[x] = s * d
                s += p[o + min(w - 1, x + rad + 1)] - p[o + max(0, x - rad)]
            }
            System.arraycopy(line, 0, p, o, w)
        }
        // Vertical pass keeps running sums for a whole row, so it walks memory in order.
        val sum = FloatArray(w); val src = shelves.get()!!.get(if (p.size > 480 * 360 / 8) 4 else 5, p.size); System.arraycopy(p, 0, src, 0, p.size)
        for (x in 0 until w) sum[x] = src[x] * (rad + 1)
        for (y in 1..rad) { val o = min(h - 1, y) * w; for (x in 0 until w) sum[x] += src[o + x] }
        for (y in 0 until h) {
            val o = y * w; val a = min(h - 1, y + rad + 1) * w; val z = max(0, y - rad) * w
            for (x in 0 until w) { p[o + x] = sum[x] * d; sum[x] += src[a + x] - src[z + x] }
        }
    }

    /** In-camera sharpening: one luma halo for the three channels, visibly overdone. */
    private fun sharpen(r: FloatArray, g: FloatArray, b: FloatArray, w: Int, h: Int, k: Look) {
        if (k.sharpen <= 0f) return
        val n = w * h; val l = shelves.get()!!.get(6, n); val s = shelves.get()!!.get(7, n)
        for (i in 0 until n) l[i] = min(255f, r[i] * .3f + g[i] * .59f + b[i] * .11f)
        System.arraycopy(l, 0, s, 0, n)
        boxBlur(s, w, h, k.sharpenRadius)
        for (i in l.indices) {
            val e = l[i] - s[i]
            // ignore tiny differences, limit the big ones
            val v = (if (abs(e) < 1.2f) 0f else e * k.sharpen).coerceIn(-42f, 42f)
            r[i] += v; g[i] += v; b[i] += v
        }
    }

    private fun tone(r: FloatArray, g: FloatArray, b: FloatArray, px: IntArray, w: Int, h: Int, k: Look, seed: Int) {
        val lut = FloatArray(1025)
        for (i in lut.indices) {
            var v = i / 1024f * 2f // input range 0..510
            v = if (v < k.shoulder) v else { // short shoulder, then hard clip
                val t = (v - k.shoulder) / (1f - k.shoulder)
                k.shoulder + (1f - k.shoulder) * min(1f, t * (1.42f - .42f * min(1f, t)))
            }
            val s = v * v * (3f - 2f * v)
            v += (s - v) * k.contrast
            lut[i] = k.blackLift + v * (255f - k.blackLift)
        }
        val rnd = Noise(seed)
        val c = k.chromaCell; val cw = w / c + 3; val ch = h / c + 3
        val cr = FloatArray(cw * ch) { rnd.gauss() }; val cb = FloatArray(cw * ch) { rnd.gauss() }
        val scale = max(1f, sqrt(w * h / 480000f)) // finer grain on bigger frames needs a bit more strength
        var prev = 0f
        for (y in 0 until h) {
            val row = if (k.rowNoise > 0f) rnd.gauss() * k.rowNoise else 0f
            for (x in 0 until w) {
                val i = y * w + x
                val rr = lut[(max(0f, r[i]) * 2.0079f).toInt().coerceAtMost(1024)]
                val gg = lut[(max(0f, g[i]) * 2.0079f).toInt().coerceAtMost(1024)]
                val bb = lut[(max(0f, b[i]) * 2.0079f).toInt().coerceAtMost(1024)]
                val l = rr * .3f + gg * .59f + bb * .11f
                val dark = 1f - l / 255f
                val sh = dark * dark * dark
                // sensors are noisiest in the shadows and clean where the image is burnt
                val amp = (.25f + .95f * dark) * min(1f, .45f + l / 60f) * (if (l > 246f) .15f else 1f)
                val fine = rnd.gauss()
                val ln = (fine * .72f + prev * .5f) * k.lumaNoise * amp * min(1.25f, scale) + row * amp
                prev = fine
                val gx = x.toFloat() / c; val gy = y.toFloat() / c
                val cn = k.chromaNoise * amp
                val nr = bil(cr, cw, ch, gx, gy) * cn; val nb = bil(cb, cw, ch, gx, gy) * cn
                val sat = k.saturation * (if (l > 232f) max(.35f, 1f - (l - 232f) / 34f) else 1f)
                val or = l + (rr - l) * sat + k.shadowR * sh + ln + nr
                val og = l + (gg - l) * sat + k.shadowG * sh + ln - (nr + nb) * .3f
                val ob = l + (bb - l) * sat + k.shadowB * sh + ln + nb
                px[i] = -0x1000000 or (cl(or) shl 16) or (cl(og) shl 8) or cl(ob)
            }
        }
    }

    private fun cl(v: Float): Int = if (v <= 0f) 0 else if (v >= 255f) 255 else (v + .5f).toInt()
}

/** Small fast generator; the photo noise needs a couple of million values. */
class Noise(seed: Int) {
    private var s = if (seed == 0) 0x1234567 else seed
    private companion object { val table = java.util.Random(2004).let { j -> FloatArray(4096) { j.nextGaussian().toFloat() } } }
    fun next(): Int { s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5); return s }
    fun gauss(): Float = table[next() ushr 20]
}
