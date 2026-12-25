package app.camara2004

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

/** The whole phone screen: the casing of the current model with its LCD and keys. */
@SuppressLint("ViewConstructor")
class CamView(c: Context, private val font: Typeface) : View(c) {
    lateinit var machine: Machine
    lateinit var lcd: Lcd
    var insetTop = 0; var insetBottom = 0
    /** Quarter turns of the phone when the last photo was taken, so that the review looks upright. */
    var reviewRotation = 0
    var lamp = false

    private var body: Body? = null
    private var cache: Bitmap? = null
    private var unit = 1f
    private var pressed: Btn? = null
    private var pressedPointer = -1
    val lcdPx = RectF()
    var onLayout: () -> Unit = {}
    private var dragX = 0f; private var dragY = 0f; private var downX = 0f; private var onLcd = false
    private val dtmf: ToneGenerator? = try { ToneGenerator(AudioManager.STREAM_MUSIC, 45) } catch (_: RuntimeException) { null }

    fun rebuild() {
        if (width == 0 || height == 0) return
        // Very elongated or very short screens: keep 360 units wide unless the casing would not fit.
        unit = minOf(width / 360f, height / 612f)
        val b = Body.of(machine.settings.model, height / unit, insetTop / unit, insetBottom / unit, font)
        b.muted = machine.settings.muted; b.video = machine.video; b.filming = machine.recording
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        c.translate(left(), 0f); c.scale(unit, unit)
        b.background(c)
        for (k in b.buttons) k.paint(c, false)
        body = b; cache = bmp; pressed = null
        lcdPx.set(b.lcd.left * unit + left(), b.lcd.top * unit, b.lcd.right * unit + left(), b.lcd.bottom * unit)
        onLayout()
        invalidate()
    }

    private fun left() = (width - 360f * unit) / 2

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = rebuild()

    override fun onDraw(c: Canvas) {
        val b = body ?: return
        c.drawBitmap(cache!!, 0f, 0f, null)
        pressed?.let { c.save(); c.translate(left(), 0f); c.scale(unit, unit); it.paint(c, true); c.restore() }
        lcd.draw(c, lcdPx, reviewRotation)
        if (lamp) c.drawColor(Color.WHITE)
        if (machine.screen == Screen.BOOT || machine.screen == Screen.WRITING) postInvalidateDelayed(40)
    }

    private fun hit(x: Float, y: Float): Btn? {
        val ux = (x - left()) / unit; val uy = y / unit
        return body?.buttons?.filter { it.touch.contains(ux, uy) }?.minByOrNull { hypot(it.touch.centerX() - ux, it.touch.centerY() - uy) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pressed != null) return true
                val i = e.actionIndex; val x = e.getX(i); val y = e.getY(i)
                val k = hit(x, y)
                if (k != null) {
                    pressed = k; pressedPointer = e.getPointerId(i)
                    if (!machine.recording) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) // the microphone would hear it
                    if (k.tone > 0 && !machine.recording && machine.settings.sound == SoundMode.ALL) dtmf?.startTone(if (k.tone == 11) ToneGenerator.TONE_DTMF_0 else if (k.tone == 10) ToneGenerator.TONE_DTMF_S else if (k.tone == 12) ToneGenerator.TONE_DTMF_P else ToneGenerator.TONE_DTMF_0 + k.tone, 110)
                    machine.down(k.key)
                } else if (lcdPx.contains(x, y)) { onLcd = true; downX = x; dragX = x; dragY = y }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (onLcd && machine.photoZoom > 1f && machine.photo != null) {
                machine.panX += e.x - dragX; machine.panY += e.y - dragY; dragX = e.x; dragY = e.y; invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (pressed != null && e.getPointerId(e.actionIndex) == pressedPointer) release()
                if (onLcd && e.actionMasked == MotionEvent.ACTION_UP) { onLcd = false; tapLcd(e.x, e.y) }
            }
            MotionEvent.ACTION_CANCEL -> { release(); onLcd = false }
        }
        return true
    }

    fun release() { pressed?.let { machine.up(it.key) }; pressed = null; invalidate() }

    private fun tapLcd(x: Float, y: Float) {
        val lx = (x - lcdPx.left) / lcdPx.width(); val ly = (y - lcdPx.top) / lcdPx.height()
        val swipe = x - downX
        val far = abs(swipe) > lcdPx.width() * .15f
        when (machine.screen) {
            Screen.SHOOT -> if (!far) machine.tapFocus(lx.coerceIn(0f, 1f), ly.coerceIn(0f, 1f))
            Screen.MENU -> if (!far) {
                val py = (ly * 240).toInt()
                if (py >= Lcd.MENU_TOP) machine.tapMenu((py - Lcd.MENU_TOP) / Lcd.MENU_ROW) else machine.down(Key.MENU)
            }
            Screen.PLAY -> if (machine.photoZoom <= 1f) {
                if (far) machine.step(if (swipe < 0) 1 else -1)
                else if (ly > .85f) { if (lx < .5f) machine.down(Key.SHARE) else machine.down(if (machine.onVideo) Key.OK else Key.DOWN) }
                else if (machine.onVideo) machine.down(Key.OK)
            }
            Screen.IMPORT -> if (machine.photoZoom <= 1f) {
                if (far) machine.down(if (swipe < 0) Key.RIGHT else Key.LEFT)
                else if (ly > .85f) machine.down(if (lx < .3f) Key.UP else Key.OK)
                else if (ly < .14f) machine.down(if (lx < .5f) Key.LEFT else Key.RIGHT)
            }
            Screen.DELETE -> if (ly in .46f.. .56f) machine.down(Key.OK) else machine.down(Key.MENU)
            Screen.REVIEW, Screen.ABOUT -> machine.down(Key.OK)
            else -> {}
        }
    }

    fun close() { dtmf?.release() }
}
