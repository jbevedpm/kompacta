package app.camara2004

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min

/** The little 320x240 screen: live picture or photo below, pixelated texts and icons above. */
class Lcd(private val c: Context, private val m: Machine, font: Typeface) {
    private val live = Bitmap.createBitmap(Cam.LW, Cam.LH, Bitmap.Config.ARGB_8888)
    private val osd = Bitmap.createBitmap(Cam.LW, Cam.LH, Bitmap.Config.ARGB_8888)
    private val o = Canvas(osd)
    private val p = Paint()
    private val big = Paint().apply { typeface = font; textSize = 16f; isAntiAlias = false; isSubpixelText = false }
    private val hard = Paint().apply { isFilterBitmap = false }
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
    private var hasLive = false
    private var battery = 100
    private var batteryAt = 0L

    fun frame(px: IntArray) = synchronized(live) { live.setPixels(px, 0, Cam.LW, 0, 0, Cam.LW, Cam.LH); hasLive = true }
    fun forget() { hasLive = false }

    fun draw(out: Canvas, r: RectF, rotation: Int) {
        out.save(); out.clipRect(r)
        out.drawColor(Color.rgb(8, 9, 12))
        val s = m.screen
        val showsLive = s == Screen.SHOOT || s == Screen.MENU
        if (showsLive && hasLive && !m.blackout) synchronized(live) { out.drawBitmap(live, null, r, hard) }
        val ph = m.photo
        if (ph != null && (s == Screen.PLAY || s == Screen.REVIEW || s == Screen.DELETE || s == Screen.IMPORT)) photo(out, r, ph, if (s == Screen.REVIEW) rotation else 0)
        osd.eraseColor(0)
        when (s) {
            Screen.BOOT -> boot()
            Screen.SHOOT -> shoot()
            Screen.MENU -> menu()
            Screen.WRITING -> if (!m.blackout) writing()
            Screen.REVIEW -> { icon(CARD, 8, 8, WHITE); text(if (m.onVideo) "VIDEO" else m.settings.model.sizeLabel, 28, 22) }
            Screen.PLAY -> play()
            Screen.DELETE -> confirm()
            Screen.IMPORT -> import()
            Screen.ABOUT -> about()
        }
        out.drawBitmap(osd, null, r, hard)
        out.restore()
    }

    private fun photo(out: Canvas, r: RectF, b: Bitmap, rotation: Int) {
        out.save()
        val turned = rotation % 180 != 0
        val bw = (if (turned) b.height else b.width).toFloat(); val bh = (if (turned) b.width else b.height).toFloat()
        val k = min(r.width() / bw, r.height() / bh) * m.photoZoom
        val mx = max(0f, (bw * k - r.width()) / 2); val my = max(0f, (bh * k - r.height()) / 2)
        m.panX = m.panX.coerceIn(-mx, mx); m.panY = m.panY.coerceIn(-my, my)
        out.translate(r.centerX() + m.panX, r.centerY() + m.panY)
        out.rotate(-rotation.toFloat()); out.scale(k, k)
        out.drawBitmap(b, -b.width / 2f, -b.height / 2f, soft)
        out.restore()
    }

    // ---- screens

    private fun boot() {
        o.drawColor(Color.rgb(6, 16, 60))
        val t = SystemClock.uptimeMillis() - m.since
        for (y in 0 until 240 step 4) { p.color = Color.rgb(6 + y / 12, 16 + y / 5, 60 + y / 2); o.drawRect(0f, y.toFloat(), 320f, y + 4f, p) }
        val star = min(1f, max(0f, (t - 350) / 350f))
        if (star > 0f) star(160, 84, (46 * star).toInt())
        if (t > 700) { textC("KOMPACTA", 160, 164, WHITE, 32f) }
        if (t > 1000) textC("CÁMARA DIGITAL", 160, 188, YELLOW)
        if (t > 1000) textC("2.0 MEGA PIXELS", 160, 212, Color.rgb(150, 190, 255))
    }

    private fun star(x: Int, y: Int, s: Int) {
        p.color = WHITE
        for (d in -s..s step 2) { // four points, thick in the middle, stepped like a bitmap
            val w = ((s - kotlin.math.abs(d)).toFloat() / s).let { it * it * s / 3.2f }.toInt() / 2 * 2 + 2
            o.drawRect(x + d.toFloat(), y - w / 2f, x + d + 2f, y + w / 2f, p)
            o.drawRect(x - w / 2f, y + d.toFloat(), x + w / 2f, y + d + 2f, p)
        }
    }

    private fun shoot() {
        val now = SystemClock.uptimeMillis()
        if (m.needsPermission || m.problem != null) {
            panel(20, 78, 300, 166)
            if (m.needsPermission) { textC("FALTA EL PERMISO", 160, 106); textC("DE CÁMARA", 160, 126); textC("OK: DAR PERMISO", 160, 152, YELLOW) }
            else { textC(m.problem!!, 160, 118); textC("APAGÁ Y PRENDÉ", 160, 142, YELLOW) }
            return
        }
        if (m.recording) { filming(now); return }
        icon(if (m.video) FILM else CAMERA, 8, 9, WHITE)
        text(if (m.video) "VIDEO" else m.settings.model.sizeLabel, 32, 22)
        var x = 8
        if (m.video) {
            if (m.light) icon(BOLT, x, 32, YELLOW)
            if (!m.hasMic) textR("SIN AUDIO", 312, 66, RED)
        } else if (m.settings.model != Model.WEBCAM) {
            val charging = now < m.chargingUntil
            if (!charging || now / 250 % 2 == 0L) icon(if (m.settings.flash == FlashMode.OFF) NO_BOLT else BOLT, x, 32, if (charging) RED else if (m.settings.flash == FlashMode.OFF) WHITE else YELLOW)
            if (m.settings.flash == FlashMode.AUTO) text("A", x + 18, 46, YELLOW)
        }
        x = 8
        if (m.settings.timer) icon(CLOCK, x, 56, WHITE)
        battery(280, 9)
        if (m.settings.stamp != Stamp.OFF) { textR("FECHA", 312, 46, ORANGE) }

        if (m.countdown > 0) textC("${m.countdown}", 160, 150, WHITE, 96f)
        else brackets(if (m.focused) GREEN else WHITE)

        if (now < m.zoomShownUntil) zoomBar()
        else if (now < m.hintUntil) { box(0, 204, 320, 236); textC(m.hint, 160, 226) }
        else if (m.cam.zoom > 1.02f) textR(zoomText(), 312, 230)
    }

    private fun filming(now: Long) {
        if (now / 500 % 2 == 0L) { p.color = BLACK; dot(16, 16, 9); p.color = RED; dot(16, 16, 7) }
        text("REC", 32, 22, RED)
        val s = m.recorded() / 1000
        text(String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60), 76, 22)
        battery(280, 9)
        if (!m.hasMic) textR("SIN AUDIO", 312, 46, RED)
        if (now < m.focusUntil) brackets(if (m.focused) GREEN else WHITE)
        if (now < m.zoomShownUntil) zoomBar()
        else if (now < m.hintUntil) { box(0, 204, 320, 236); textC(m.hint, 160, 226) }
        else if (m.cam.zoom > 1.02f) textR(zoomText(), 312, 230)
    }

    /** A round spot made of 2x2 pixels. */
    private fun dot(x: Int, y: Int, r: Int) {
        for (j in -r until r step 2) for (i in -r until r step 2) if ((i + 1) * (i + 1) + (j + 1) * (j + 1) <= r * r) rect(x + i, y + j, x + i + 2, y + j + 2)
    }

    private fun brackets(color: Int) {
        val cx = (m.focusX * 320).toInt().coerceIn(44, 276); val cy = (m.focusY * 240).toInt().coerceIn(34, 206)
        val w = 40; val h = 28; val l = 12
        for (pass in 0..1) {
            p.color = if (pass == 0) BLACK else color
            val d = if (pass == 0) 1 else 0
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                val x = cx + sx * w + d; val y = cy + sy * h + d
                rect(min(x, x - sx * l), y - 1, max(x, x - sx * l), y + 1)
                rect(x - 1, min(y, y - sy * l), x + 1, max(y, y - sy * l))
            }
        }
    }

    private fun zoomText() = String.format(java.util.Locale.US, "%.1fX", m.cam.zoom)

    private fun zoomBar() {
        box(0, 206, 320, 236)
        text("W", 58, 228); text("T", 212, 228)
        p.color = WHITE; rect(78, 216, 206, 218); rect(78, 226, 206, 228); rect(78, 216, 80, 228); rect(204, 216, 206, 228)
        val f = if (m.cam.maxZoom > 1f) (m.cam.zoom - 1f) / (m.cam.maxZoom - 1f) else 0f
        p.color = YELLOW; rect(82, 220, 82 + (120 * f).toInt() / 2 * 2, 224)
        text(zoomText(), 236, 228, YELLOW)
    }

    private fun menu() {
        p.color = Color.argb(205, 8, 14, 46); rect(0, 0, 320, 240)
        p.color = Color.rgb(38, 84, 190); rect(0, 0, 320, 26)
        text("MENÚ", 10, 19); textR("MENÚ: SALIR", 312, 19, Color.rgb(170, 200, 255))
        m.menu.forEachIndexed { i, it ->
            val y = MENU_TOP + i * MENU_ROW
            val sel = i == m.menuIndex
            if (sel) { p.color = ORANGE; rect(4, y, 316, y + MENU_ROW - 1) }
            text(it.label, 12, y + 17, if (sel) BLACK else WHITE, shadow = !sel)
            val v = it.value()
            if (v.isNotEmpty()) textR(v, 308, y + 17, if (sel) BLACK else YELLOW, shadow = !sel)
            else textR(">", 308, y + 17, if (sel) BLACK else YELLOW, shadow = !sel)
        }
    }

    private fun writing() {
        val on = SystemClock.uptimeMillis() / 180 % 2 == 0L
        icon(CARD, 150, 92, if (on) RED else WHITE)
        textC("GRABANDO...", 160, 138)
    }

    private fun play() {
        icon(TRIANGLE, 8, 8, GREEN)
        when {
            m.photos.isEmpty() && !m.loading -> { panel(30, 84, 290, 156); textC("NO HAY FOTOS", 160, 112); textC("¡SACÁ UNA!", 160, 138, YELLOW) }
            m.loading && m.photo == null -> textC("LEYENDO...", 160, 126)
        }
        if (m.photos.isNotEmpty()) textR("${m.index + 1}/${m.photos.size}", 312, 22)
        if (m.photoZoom > 1f) text(String.format(java.util.Locale.US, "%.1fX", m.photoZoom), 28, 22, YELLOW)
        else if (m.photos.isNotEmpty()) { box(0, 212, 320, 240); icon(ARROW_UP, 8, 220, YELLOW); text("ENVIAR", 26, 232); 
            if (m.onVideo) textR("OK: VER", 312, 232) else { icon(ARROW_DOWN, 192, 220, YELLOW); textR("DECORAR", 312, 232) }
        }
        if (m.onVideo && m.photo != null) { // a big play button
            p.color = Color.argb(150, 0, 0, 0); rect(128, 92, 192, 148)
            p.color = WHITE; for (i in 0 until 14) rect(144 + i * 2, 100 + i * 10 / 7 / 2 * 2, 146 + i * 2, 140 - i * 10 / 7 / 2 * 2)
        }
        if (SystemClock.uptimeMillis() < m.hintUntil) { box(0, 180, 320, 210); textC(m.hint, 160, 202) }
    }

    private fun confirm() {
        panel(40, 70, 280, 172)
        textC(if (m.onVideo) "¿BORRAR VIDEO?" else "¿BORRAR FOTO?", 160, 102)
        textC("OK: SÍ", 160, 130, RED); textC("MENÚ: NO", 160, 154, YELLOW)
    }

    private fun import() {
        box(0, 0, 320, 28)
        text("<", 8, 20, YELLOW); textR(">", 312, 20, YELLOW); textC(m.settings.model.title, 160, 20)
        if (m.loading) { box(80, 104, 240, 134); textC("REVELANDO...", 160, 126) }
        if (m.photoZoom <= 1f) {
            box(0, 212, 320, 240)
            if (m.settings.model != Model.WEBCAM) { icon(BOLT, 8, 217, YELLOW); text(if (m.importFlash) "SÍ" else "NO", 24, 232) }
            textR("OK: GUARDAR", 312, 232, YELLOW)
        }
    }

    private fun about() {
        for (y in 0 until 240 step 4) { p.color = Color.rgb(6 + y / 12, 16 + y / 5, 60 + y / 2); rect(0, y, 320, y + 4) }
        star(160, 44, 26)
        textC("KOMPACTA ${version()}", 160, 96)
        textC("CÁMARA DIGITAL", 160, 118, YELLOW)
        textC("TUS FOTOS QUEDAN", 160, 152); textC("EN TU CELU, EN EL", 160, 172); textC("ÁLBUM KOMPACTA", 160, 192)
        textC("OK: VOLVER", 160, 226, YELLOW)
    }

    private fun version(): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    // ---- brushes

    private fun rect(l: Int, t: Int, r: Int, b: Int) = o.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), p)
    private fun box(l: Int, t: Int, r: Int, b: Int) { p.color = Color.argb(120, 0, 0, 0); rect(l, t, r, b) }
    private fun panel(l: Int, t: Int, r: Int, b: Int) {
        p.color = Color.argb(225, 10, 20, 70); rect(l, t, r, b)
        p.color = Color.rgb(120, 160, 255); rect(l, t, r, t + 2); rect(l, b - 2, r, b); rect(l, t, l + 2, b); rect(r - 2, t, r, b)
    }

    private fun text(s: String, x: Int, y: Int, color: Int = WHITE, size: Float = 16f, shadow: Boolean = true) {
        big.textSize = size
        if (shadow) { // outlined, to stay readable over a bright picture
            big.color = BLACK; val d = min(4f, size / 8)
            for (dx in -1..1) for (dy in -1..1) if (dx != 0 || dy != 0) o.drawText(s, x + dx * d, y + dy * d, big)
        }
        big.color = color; o.drawText(s, x.toFloat(), y.toFloat(), big)
    }

    private fun width(s: String, size: Float): Int { big.textSize = size; return (big.measureText(s) / 2).toInt() * 2 }
    private fun textC(s: String, x: Int, y: Int, color: Int = WHITE, size: Float = 16f) = text(s, x - width(s, size) / 2, y, color, size)
    private fun textR(s: String, x: Int, y: Int, color: Int = WHITE, shadow: Boolean = true) = text(s, x - width(s, 16f), y, color, 16f, shadow)

    private fun battery(x: Int, y: Int) {
        val now = SystemClock.uptimeMillis()
        if (now - batteryAt > 30000) {
            batteryAt = now
            battery = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery !in 0..100) battery = 100
        }
        for (d in 1 downTo 0) {
            p.color = if (d == 1) BLACK else WHITE
            val a = x + d * 2; val b = y + d * 2
            rect(a, b, a + 26, b + 2); rect(a, b + 12, a + 26, b + 14); rect(a, b, a + 2, b + 14); rect(a + 26, b, a + 28, b + 14); rect(a + 28, b + 4, a + 31, b + 10)
        }
        p.color = if (battery < 20) RED else WHITE
        for (i in 0 until if (battery > 66) 3 else if (battery > 33) 2 else 1) rect(x + 4 + i * 7, y + 4, x + 9 + i * 7, y + 10)
    }

    private fun icon(art: Array<String>, x: Int, y: Int, color: Int) {
        for (d in intArrayOf(2, 0)) {
            p.color = if (d > 0) BLACK else color
            art.forEachIndexed { j, row -> row.forEachIndexed { i, ch -> if (ch == '#') rect(x + i * 2 - d, y + j * 2 - d, x + i * 2 + 2 + d, y + j * 2 + 2 + d) } }
        }
    }

    companion object {
        const val MENU_TOP = 30
        const val MENU_ROW = 23
        private const val WHITE = Color.WHITE
        private const val BLACK = Color.BLACK
        private val YELLOW = Color.rgb(255, 226, 60)
        private val ORANGE = Color.rgb(255, 150, 30)
        private val GREEN = Color.rgb(70, 255, 90)
        private val RED = Color.rgb(255, 60, 50)
        private val CAMERA = arrayOf("...###...", "#########", "###...###", "##.###.##", "##.###.##", "###...###", "#########")
        private val FILM = arrayOf("######...", "######.##", "#########", "#########", "#########", "######.##", "######...")
        private val BOLT = arrayOf("...##", "..##.", ".##..", "#####", "..##.", ".##..", "##...")
        private val NO_BOLT = arrayOf("#...##..", ".#.##...", "..##....", ".#####..", "..###...", ".##..#..", "##....#.")
        private val CLOCK = arrayOf("..####..", ".#.#..#.", "#..#...#", "#..###.#", "#......#", ".#....#.", "..####..")
        private val CARD = arrayOf("######...", "#.#.#.#..", "#.#.#.##.", "#......##", "#.#####.#", "#.#...#.#", "#.#####.#", "#########")
        private val TRIANGLE = arrayOf("##......", "####....", "######..", "########", "######..", "####....", "##......")
        private val ARROW_DOWN = arrayOf("#######", ".#####.", "..###..", "...#...")
        private val ARROW_UP = arrayOf("...#...", "..###..", ".#####.", "#######")
    }
}
