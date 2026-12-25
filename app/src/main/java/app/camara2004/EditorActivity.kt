package app.camara2004

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Decorates one photo the way people did for their photo blogs. */
class EditorActivity : ComponentActivity() {
    private lateinit var store: Store
    private lateinit var letters: Lettering
    private val font by lazy { resources.getFont(R.font.silkscreen) }
    private val work = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var flog: Flog? = null
    private lateinit var stage: Stage
    private lateinit var options: LinearLayout
    private lateinit var scroller: HorizontalScrollView
    private val tabs = ArrayList<PixButton>()
    private var tab = 0
    private var busy: String? = null
    private val dp get() = resources.displayMetrics.density
    private val prefs by lazy { getSharedPreferences("camara", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = Store(this); letters = Lettering(font)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.statusBarColor = BG; window.navigationBarColor = BG
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); fitsSystemWindows = true }
        val top = row()
        top.addView(PixButton(this, font, "< VOLVER") { leave() }, cell(1f))
        lateinit var format: PixButton
        format = PixButton(this, font, "STORY 9:16") { flog?.let { it.story = !it.story; format.label = if (it.story) "STORY 9:16" else "SOLO FOTO"; format.invalidate(); stage.invalidate(); showTab(tab) } }
        top.addView(format, cell(1f))
        root.addView(top)
        stage = Stage(this)
        root.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val bar = row()
        listOf("FIGURAS", "TEXTO", "MARCO", "BRILLO", "TEMA").forEachIndexed { i, s ->
            val b = PixButton(this, font, s, small = true) { showTab(i) }; tabs.add(b); bar.addView(b, cell(1f))
        }
        root.addView(bar)
        options = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scroller = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(options); setBackgroundColor(Color.rgb(52, 18, 62)) }
        root.addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, (70 * dp).toInt()))
        val out = row()
        out.addView(PixButton(this, font, "FOTO", accent = true) { export(Kind.PHOTO) }, cell(1f))
        out.addView(PixButton(this, font, "GIF", accent = true) { export(Kind.GIF) }, cell(1f))
        out.addView(PixButton(this, font, "VIDEO", accent = true) { export(Kind.VIDEO) }, cell(1f))
        root.addView(out)
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = leave() })
        val uri = intent.data
        if (uri == null) { finish(); return }
        work.execute {
            val b = try { store.load(uri, 1600) } catch (e: Exception) { null }
            ui.post {
                if (isDestroyed) return@post
                if (b == null) { finish(); return@post }
                flog = Flog(b, letters).apply {
                    nick = prefs.getString("nick", nick)!!
                    theme = Theme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: theme
                }
                showTab(0); stage.invalidate()
            }
        }
    }

    override fun onDestroy() { super.onDestroy(); work.shutdown() }

    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; val p = (4 * dp).toInt(); setPadding(p, p, p, p) }
    private fun cell(w: Float) = LinearLayout.LayoutParams(0, (46 * dp).toInt(), w).apply { val m = (2 * dp).toInt(); setMargins(m, 0, m, 0) }

    private fun leave() {
        if (busy != null) return
        if (flog?.items.isNullOrEmpty()) { finish(); return }
        dialog().setMessage("¿Salir sin guardar los dibujos?").setPositiveButton("Salir") { _, _ -> finish() }.setNegativeButton("Seguir", null).show()
    }

    private fun dialog() = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

    // ---- options of each tab

    private fun showTab(i: Int) {
        val f = flog ?: return
        tab = i
        tabs.forEachIndexed { k, b -> b.on = k == i; b.invalidate() }
        options.removeAllViews(); scroller.scrollTo(0, 0)
        when (i) {
            0 -> for (a in Art.ALL) option(PixButton(this, font, "", icon = a.bitmap) { add(Item(a, "", Ink.PINK, .5f, .5f, .2f)) }, 62)
            1 -> {
                option(PixButton(this, font, "+ TEXTO", accent = true) { ask("Tu texto", "", 60) { if (it.isNotBlank()) add(Item(null, it, f.theme.ink, .5f, .5f, min(.9f, .06f * it.length + .15f))) } }, 120)
                option(PixButton(this, font, "lOcO") {
                    val s = stage.selected
                    if (s?.art == null && s != null) s.text = crazy(s.text) else { f.caption = crazy(f.caption) }
                    stage.invalidate()
                }, 84)
                if (f.story) {
                    option(PixButton(this, font, "TÍTULO") { ask("Título de tu flog", f.nick, 22) { f.nick = it; prefs.edit().putString("nick", it).apply() } }, 104)
                    option(PixButton(this, font, "FRASE") { ask("Frase de abajo", f.caption, 60) { f.caption = it } }, 96)
                }
                for (k in Ink.entries) option(PixButton(this, font, "", icon = letters.get("Aa", k, 0)) { stage.selected?.let { if (it.art == null) it.ink = k }; stage.invalidate() }, 66)
            }
            2 -> for (k in Frame.entries) option(PixButton(this, font, k.title, isOn = { f.frame == k }) { f.frame = k; refresh() }, 60 + k.title.length * 9)
            3 -> listOf("SIN BRILLOS", "UN POCO", "A FULL").forEachIndexed { n, s -> option(PixButton(this, font, s, isOn = { f.sparkles == n }) { f.sparkles = n; refresh() }, 60 + s.length * 9) }
            else -> for (k in Theme.entries) option(PixButton(this, font, k.title, isOn = { f.theme == k }) { f.theme = k; prefs.edit().putString("theme", k.name).apply(); refresh() }, 60 + k.title.length * 9)
        }
    }

    private fun refresh() { for (i in 0 until options.childCount) options.getChildAt(i).invalidate(); stage.invalidate() }

    private fun option(b: PixButton, width: Int) = options.addView(b, LinearLayout.LayoutParams((width * dp).toInt(), (58 * dp).toInt()).apply { val m = (3 * dp).toInt(); setMargins(m, m * 2, m, m) })

    private fun add(i: Item) {
        val f = flog ?: return
        // Fan new ones out a little, so that two in a row do not hide each other
        i.x = .5f + (f.items.size % 5 - 2) * .1f; i.y = .5f + (f.items.size % 3 - 1) * .08f
        f.items.add(i); stage.selected = i; stage.invalidate()
    }

    /** hOlA cOmO vA */
    private fun crazy(s: String): String { var up = s.firstOrNull { it.isLetter() }?.isUpperCase() ?: false; return s.map { if (it.isLetter()) { up = !up; if (up) it.uppercaseChar() else it.lowercaseChar() } else it }.joinToString("") }

    private fun ask(title: String, value: String, limit: Int, done: (String) -> Unit) {
        val e = EditText(this).apply { setText(value); setSelection(value.length); filters = arrayOf(InputFilter.LengthFilter(limit)); isSingleLine = true }
        val box = LinearLayout(this).apply { val p = (20 * dp).toInt(); setPadding(p, p / 2, p, 0); addView(e, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        val d = dialog().setTitle(title).setView(box).setPositiveButton("Listo") { _, _ -> done(e.text.toString().trim()); stage.invalidate() }.setNegativeButton("Cancelar", null).create()
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show(); e.requestFocus()
    }

    // ---- saving

    private enum class Kind(val mime: String, val ext: String) { PHOTO("image/jpeg", "jpg"), GIF("image/gif", "gif"), VIDEO("video/mp4", "mp4") }

    private fun export(k: Kind) {
        val f = flog ?: return
        if (busy != null) return
        stage.selected = null
        busy = "GUARDANDO..."; stage.invalidate()
        work.execute {
            val uri = try { store.save(make(f, k), "FLOG_%04d".format(Settings(this).nextNumber()), k.mime, k.ext) } catch (e: Exception) { android.util.Log.w("Kompacta", e); null } catch (e: OutOfMemoryError) { null }
            ui.post {
                if (isDestroyed) return@post
                busy = null; stage.invalidate()
                if (uri == null) dialog().setMessage("No se pudo guardar.").setPositiveButton("OK", null).show()
                else dialog().setTitle("¡Listo!").setMessage("Quedó en tu galería, en el álbum Kompacta.").setPositiveButton("Enviar") { _, _ -> share(uri, k.mime) }.setNegativeButton("Seguir", null).show()
            }
        }
    }

    private fun make(f: Flog, k: Kind): ByteArray {
        if (k == Kind.PHOTO) return Develop.jpeg(f.render(1080, 0), 92)
        val frames = ArrayList<IntArray>(); var w = 0; var h = 0
        val size = if (k == Kind.GIF) 480 else Mp4.width(f.height / Flog.W)
        for (t in 0 until Flog.FRAMES) {
            val b = f.render(size, t); w = b.width; h = b.height
            frames.add(IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }); b.recycle()
        }
        if (k == Kind.GIF) return ByteArrayOutputStream().also { Gif.write(frames, w, h, 12, it) }.toByteArray()
        val file = File(cacheDir, "flog.mp4")
        try { Mp4.write(frames, w, h, 8, 8, file); return file.readBytes() } finally { file.delete() }
    }

    private fun share(uri: Uri, mime: String) {
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(null, uri)
        startActivity(Intent.createChooser(i, "Enviar"))
    }

    /** The animated picture. One finger moves, two fingers resize and turn, and the red corner deletes. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class Stage(c: Context) : View(c) {
        var selected: Item? = null
        private val area = RectF()
        private val p = Paint()
        private val text = Paint().apply { typeface = font; textAlign = Paint.Align.CENTER; color = Color.WHITE; textSize = 16 * dp; isAntiAlias = false }
        private var lx = 0f; private var ly = 0f; private var dist = 0f; private var ang = 0f; private var twoFingers = false
        private val bin = RectF()

        override fun onDraw(c: Canvas) {
            val f = flog
            if (f == null) { c.drawText("ABRIENDO...", width / 2f, height / 2f, text); return }
            val k = min((width - 16 * dp) / Flog.W, (height - 12 * dp) / f.height)
            val w = Flog.W * k; val h = f.height * k
            area.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
            c.save(); c.clipRect(area); c.translate(area.left, area.top); c.scale(k, k)
            f.draw(c, (System.currentTimeMillis() / 125 % Flog.FRAMES).toInt(), selected)
            c.restore()
            if (selected != null) {
                val s = 46 * dp; bin.set(width - s - 6 * dp, height - s - 6 * dp, width - 6 * dp, height - 6 * dp)
                p.color = Color.WHITE; c.drawRect(bin, p); p.color = Color.rgb(220, 20, 60); c.drawRect(bin.left + 2 * dp, bin.top + 2 * dp, bin.right - 2 * dp, bin.bottom - 2 * dp, p)
                c.drawText("X", bin.centerX(), bin.centerY() + 6 * dp, text)
            }
            busy?.let { p.color = Color.argb(190, 0, 0, 0); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p); c.drawText(it, width / 2f, height / 2f, text) }
            postInvalidateDelayed(125)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val f = flog ?: return false
            if (busy != null) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (selected != null && bin.contains(e.x, e.y)) { f.items.remove(selected); selected = null; invalidate(); return false }
                    val hit = f.at((e.x - area.left) / area.width(), (e.y - area.top) / area.height())
                    selected = hit
                    if (hit != null) { f.items.remove(hit); f.items.add(hit) }
                    lx = e.x; ly = e.y; twoFingers = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) { dist = spread(e); ang = turn(e); twoFingers = true }
                MotionEvent.ACTION_MOVE -> selected?.let {
                    if (e.pointerCount >= 2) {
                        val d = spread(e); val a = turn(e)
                        it.size = (it.size * d / max(1f, dist)).coerceIn(.06f, 1.4f); it.angle += a - ang; dist = d; ang = a
                    } else if (!twoFingers) {
                        it.x = (it.x + (e.x - lx) / area.width()).coerceIn(0f, 1f); it.y = (it.y + (e.y - ly) / area.height()).coerceIn(0f, 1f); lx = e.x; ly = e.y
                    }
                }
            }
            invalidate()
            return true
        }

        private fun spread(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        private fun turn(e: MotionEvent) = Math.toDegrees(atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)).toDouble()).toFloat()
    }

    companion object { private val BG = Color.rgb(28, 10, 36) }
}

/** A bevelled button with pixel lettering or a pixel picture. */
@SuppressLint("ViewConstructor")
class PixButton(
    c: Context, font: Typeface, var label: String, private val accent: Boolean = false, private val small: Boolean = false,
    private val icon: Bitmap? = null, private val isOn: (() -> Boolean)? = null, click: () -> Unit,
) : View(c) {
    var on = false
    private val p = Paint().apply { isFilterBitmap = false }
    private val dp = resources.displayMetrics.density
    private val t = Paint().apply { typeface = font; textAlign = Paint.Align.CENTER; isAntiAlias = false }

    init { isClickable = true; setOnClickListener { click() }; contentDescription = label.ifEmpty { "figura" } }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val e = 2 * dp
        val lit = on || isOn?.invoke() == true
        val face = if (lit) Color.rgb(255, 60, 170) else if (accent) Color.rgb(190, 255, 40) else Color.rgb(98, 48, 118)
        val hi = Color.argb(150, 255, 255, 255); val lo = Color.argb(150, 0, 0, 0)
        p.color = face; c.drawRect(0f, 0f, w, h, p)
        p.color = if (isPressed) lo else hi; c.drawRect(0f, 0f, w, e, p); c.drawRect(0f, 0f, e, h, p)
        p.color = if (isPressed) hi else lo; c.drawRect(0f, h - e, w, h, p); c.drawRect(w - e, 0f, w, h, p)
        if (icon != null) {
            val k = min((w - 14 * dp) / icon.width, (h - 14 * dp) / icon.height)
            p.color = Color.BLACK
            c.drawBitmap(icon, null, RectF(w / 2 - icon.width * k / 2, h / 2 - icon.height * k / 2, w / 2 + icon.width * k / 2, h / 2 + icon.height * k / 2), p)
        } else {
            t.textSize = (if (small) 11 else 15) * dp
            val m = t.measureText(label); if (m > w - 8 * dp) t.textSize *= (w - 8 * dp) / m
            t.color = if (accent && !lit) Color.BLACK else Color.WHITE
            c.drawText(label, w / 2, h / 2 + t.textSize * .32f, t)
        }
    }
}
