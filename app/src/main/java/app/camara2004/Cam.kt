package app.camara2004

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Size
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.min

/** CameraX without a preview surface: the small analysis frames are developed on the CPU and shown on the fake LCD. */
class Cam(private val act: ComponentActivity) {
    companion object { const val LW = 320; const val LH = 240 }

    /** Called on a background thread with a finished 320x240 frame. The array is reused. */
    var onFrame: (IntArray) -> Unit = {}
    /** Called on the main thread: null when it works, a message when it does not. */
    var onState: (String?) -> Unit = {}
    /** Off while another screen covers the viewfinder, to save battery. */
    @Volatile var live = true
    private var lastFrame = 0L
    @Volatile var look: Look = Looks.COMPACT
    /** Average brightness of the scene before any effect. */
    @Volatile var brightness = 128f; private set
    var front = false; private set
    var hasFlash = false; private set
    var maxZoom = 1f; private set
    var zoom = 1f; private set

    private val frames = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var capture: ImageCapture? = null
    private var seed = 1

    fun start() {
        val f = ProcessCameraProvider.getInstance(act)
        f.addListener({
            try { provider = f.get(); bind() } catch (e: Exception) { onState("CÁMARA NO DISPONIBLE") }
        }, ContextCompat.getMainExecutor(act))
    }

    fun flip(): Boolean {
        val p = provider ?: return false
        if (!has(p, !front)) return false
        front = !front
        bind()
        return true
    }

    private fun has(p: ProcessCameraProvider, front: Boolean) = try { p.hasCamera(selector(front)) } catch (_: Exception) { false }

    private fun selector(front: Boolean) = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

    private fun bind() {
        val p = provider ?: return
        if (!has(p, front)) {
            if (has(p, !front)) front = !front else { onState("ESTE CELU NO TIENE CÁMARA"); return }
        }
        val analysis = ImageAnalysis.Builder()
            .setTargetRotation(Surface.ROTATION_0)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(sizes(640, 480)).build()
        analysis.setAnalyzer(frames, ::analyze)
        val cap = ImageCapture.Builder()
            .setTargetRotation(Surface.ROTATION_0)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(sizes(2048, 1536)).build()
        try {
            p.unbindAll()
            val c = p.bindToLifecycle(act, selector(front), cap, analysis)
            camera = c; capture = cap
            hasFlash = c.cameraInfo.hasFlashUnit()
            maxZoom = min(3f, c.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f)
            zoom = 1f
            onState(null)
        } catch (e: Exception) {
            camera = null; capture = null
            onState("ERROR DE LENTE")
        }
    }

    private fun sizes(w: Int, h: Int) = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(ResolutionStrategy(Size(w, h), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
        .build()

    fun setZoom(z: Float) {
        val c = camera ?: return
        zoom = z.coerceIn(1f, maxZoom)
        c.cameraControl.setZoomRatio(zoom)
    }

    /** [x],[y] in 0..1 of the LCD. */
    fun focus(x: Float, y: Float) {
        val c = camera ?: return
        // LCD coordinates -> upright portrait frame (the LCD shows the middle 4:3 strip of a 3:4 frame)
        val uy = .5f + (y - .5f) * (.75f * .75f); val ux = if (front) 1f - x else x
        // The factory works in sensor orientation, which is a quarter turn away from upright.
        val rot = c.cameraInfo.getSensorRotationDegrees(Surface.ROTATION_0)
        val (sx, sy) = when (rot) { 90 -> uy to 1f - ux; 270 -> 1f - uy to ux; 180 -> 1f - ux to 1f - uy; else -> ux to uy }
        try {
            c.cameraControl.startFocusAndMetering(
                FocusMeteringAction.Builder(SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(sx, sy)).build()
            )
        } catch (_: IllegalArgumentException) {}
    }

    /** Delivers the untouched photo on a background thread, or null if the camera failed. */
    fun shoot(flash: FlashMode, done: (Bitmap?, Int) -> Unit) {
        val c = capture
        if (c == null) { done(null, 0); return }
        c.flashMode = if (!hasFlash) ImageCapture.FLASH_MODE_OFF else when (flash) {
            FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashMode.ON -> ImageCapture.FLASH_MODE_ON
            FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        }
        c.takePicture(frames, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val b = try { image.use { it.toBitmap() to it.imageInfo.rotationDegrees } } catch (_: Exception) { null }
                done(b?.first, b?.second ?: 0)
            }
            override fun onError(e: ImageCaptureException) = done(null, 0)
        })
    }

    // ---- video

    @Volatile private var recorder: Recorder? = null
    @Volatile private var clock = FrameClock()
    /** The viewfinder runs faster when it is about to film. */
    @Volatile var video = false
    /** How long this phone takes to develop one viewfinder frame, in ms. */
    @Volatile private var pace = 12f
    /** Whether there is time for a bigger picture: 480x360 has a bit more than twice the pixels. */
    val fast get() = pace * 2.25f / (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 4) < 32f

    /** From now on the frames go to [r]; null goes back to the plain viewfinder. */
    fun record(r: Recorder?) { clock = FrameClock(); recorder = r; steady(r != null) }

    fun torch(on: Boolean) { if (hasFlash) camera?.cameraControl?.enableTorch(on) }

    /** Left alone, phones slow down to 15 or 20 frames in dim light. */
    @SuppressLint("UnsafeOptInUsageError")
    private fun steady(on: Boolean) {
        val c = camera ?: return
        try {
            val all = Camera2CameraInfo.from(c.cameraInfo).getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: return
            val best = all.filter { it.upper in Recorder.FPS..30 }.maxByOrNull { min(it.lower, Recorder.FPS) * 100 - it.upper } ?: return
            val o = CaptureRequestOptions.Builder()
            if (on) o.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, best)
            Camera2CameraControl.from(c.cameraControl).setCaptureRequestOptions(o.build())
        } catch (_: RuntimeException) { /* then whatever the phone gives */ }
    }

    // ---- frames

    private val out = IntArray(LW * LH)
    private var raw = IntArray(0)

    private fun analyze(img: ImageProxy) = img.use {
        val rec = recorder
        if (rec != null) { rec.frame(clock.time(it.imageInfo.timestamp, System.nanoTime())) { px, w, h -> grab(it, px, w, h, false) }; return@use }
        val now = android.os.SystemClock.uptimeMillis()
        // Fifteen frames per second: the pace of those screens, and a cooler phone
        if (!live || now - lastFrame < (if (video) 30 else 55)) return@use
        lastFrame = now
        brightness = grab(it, out, LW, LH, front)
        seed = seed * 31 + 7
        val t = System.nanoTime()
        Darkroom.develop(out, LW, LH, look, null, seed)
        pace += ((System.nanoTime() - t) / 1e6f - pace) * .1f
        onFrame(out)
    }

    /** Copies the middle 4:3 strip, upright, into [to]. Answers with its average brightness. */
    private fun grab(it: ImageProxy, to: IntArray, tw: Int, th: Int, mirror: Boolean): Float {
        val w = it.width; val h = it.height
        val plane = it.planes[0]; val stride = plane.rowStride / 4
        val ib = plane.buffer.order(java.nio.ByteOrder.BIG_ENDIAN).asIntBuffer()
        if (raw.size < ib.remaining()) raw = IntArray(ib.remaining())
        ib.get(raw, 0, ib.remaining())
        val rot = it.imageInfo.rotationDegrees
        val uw = if (rot % 180 != 0) h else w; val uh = if (rot % 180 != 0) w else h
        val cw = min(uw, uh * 4 / 3); val ch = cw * 3 / 4
        val ox = (uw - cw) / 2; val oy = (uh - ch) / 2
        val taps = if (cw * 4 < tw * 5) 1 else 2 // four taps are enough for a 1.5x reduction
        val sh = if (taps == 1) 0 else 2
        var sum = 0L
        for (y in 0 until th) for (x in 0 until tw) {
            val lx = if (mirror) tw - 1 - x else x
            var r = 0; var g = 0; var b = 0
            for (s in 0 until taps * taps) {
                val ux = ox + ((lx * taps + s % taps) * cw + cw / 2) / (tw * taps)
                val uy = oy + ((y * taps + s / taps) * ch + ch / 2) / (th * taps)
                val bx: Int; val by: Int
                when (rot) {
                    90 -> { bx = uy; by = h - 1 - ux }
                    180 -> { bx = w - 1 - ux; by = h - 1 - uy }
                    270 -> { bx = w - 1 - uy; by = ux }
                    else -> { bx = ux; by = uy }
                }
                // R is the first byte, read as big endian
                val p = raw[by * stride + bx]
                r += p ushr 24; g += p ushr 16 and 255; b += p ushr 8 and 255
            }
            sum += (r + 2 * g + b) shr (2 + sh)
            to[y * tw + x] = -0x1000000 or (r shr sh shl 16) or (g shr sh shl 8) or (b shr sh)
        }
        return sum.toFloat() / (tw * th)
    }
}
