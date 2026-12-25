package app.camara2004

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity(), Host {
    private lateinit var settings: Settings
    private lateinit var sounds: Sounds
    private lateinit var cam: Cam
    private lateinit var store: Store
    private lateinit var machine: Machine
    private lateinit var view: CamView
    private lateinit var lcd: Lcd
    private lateinit var player: Player
    private var recorder: Recorder? = null
    private var filmTurn = 0
    private val font by lazy { resources.getFont(R.font.silkscreen) }
    private val work = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var turn = 0
    private var decorating = false
    @Volatile private var developing = 0
    private lateinit var tilt: OrientationEventListener

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checkCamera(false) }
    private val micQuestion = registerForActivityResult(ActivityResultContracts.RequestPermission()) { machine.resume(); redraw() }
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) import(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        settings = Settings(this); sounds = Sounds(this, settings); cam = Cam(this); store = Store(this)
        machine = Machine(settings, sounds, cam, this)
        lcd = Lcd(this, machine, font)
        view = CamView(this, font)
        view.machine = machine; view.lcd = lcd
        view.setOnApplyWindowInsetsListener { _, i ->
            val t = i.displayCutout?.safeInsetTop ?: 0; val b = i.displayCutout?.safeInsetBottom ?: 0
            if (t != view.insetTop || b != view.insetBottom) { view.insetTop = t; view.insetBottom = b; view.rebuild() }
            i
        }
        player = Player(this, settings)
        view.onLayout = { player.place(view.lcdPx) }
        setContentView(FrameLayout(this).apply { addView(view); addView(player.view) })
        machine.recorded = { recorder?.since?.let { if (it == 0L) 0L else (System.nanoTime() - it) / 1_000_000 } ?: 0L }
        immersive()

        cam.look = settings.model.look
        cam.onFrame = { px -> lcd.frame(px); view.postInvalidate() }
        cam.onState = { machine.problem = it; redraw() }
        tilt = object : OrientationEventListener(this) {
            override fun onOrientationChanged(o: Int) { if (o != ORIENTATION_UNKNOWN) turn = (o + 45) / 90 % 4 * 90 }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (!machine.goBack()) quit() }
        })
        machine.boot()
        checkCamera(true)
        if (state == null) handle(intent)
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun wanted(): Array<String> =
        if (Build.VERSION.SDK_INT >= 29) arrayOf(Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)

    private var started = false
    private fun checkCamera(ask: Boolean) {
        val missing = wanted().any { !granted(it) }
        if (missing && ask) permissions.launch(wanted())
        machine.needsPermission = missing
        if (!missing && !started) { started = true; cam.start() }
        redraw()
    }

    override fun askPermission() {
        if (wanted().any { !granted(it) && shouldShowRequestPermissionRationale(it) }) permissions.launch(wanted())
        else startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    override fun onResume() { super.onResume(); immersive(); tilt.enable(); machine.resume(); if (machine.needsPermission) checkCamera(false); if (decorating) { decorating = false; machine.refresh() } }
    override fun onPause() { super.onPause(); tilt.disable(); view.release(); machine.pause() }
    override fun onDestroy() { super.onDestroy(); work.shutdown(); sounds.release(); player.stop(); view.close() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) immersive() }

    @Suppress("DEPRECATION")
    private fun immersive() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    @Suppress("DEPRECATION")
    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(::import)
    }

    private fun import(u: Uri) = background({ store.load(u, 2048) }) { machine.import(it) }

    /** Runs [job] off the main thread and answers on it; null means it failed. */
    private fun <T : Any> background(job: () -> T?, done: (T?) -> Unit) {
        if (work.isShutdown) return
        work.execute {
            val r = try { job() } catch (e: Exception) { android.util.Log.w("Kompacta", e); null } catch (e: OutOfMemoryError) { null }
            ui.post { if (!isDestroyed) done(r) }
        }
    }

    // ---- Host

    override fun redraw() = view.invalidate()
    override fun bodyChanged() { view.rebuild(); player.volume() }
    override fun modelChanged() { cam.look = settings.model.look; view.rebuild() }

    override fun develop(src: Bitmap, model: Model, flash: Boolean, done: (ByteArray?, Bitmap?) -> Unit) {
        val mine = ++developing
        background({
            // Pressing keys quickly queues several; only the last one matters
            if (mine != developing) null else {
                val j = Develop.run(src, model, flash, settings.stamp, font, 77)
                j to BitmapFactory.decodeByteArray(j, 0, j.size)
            }
        }) { done(it?.first, it?.second) }
    }

    /** How far a picture has to turn, clockwise, to stand upright. The front camera sees the phone turn the other way. */
    private fun upright() = if (cam.front) (360 - turn) % 360 else turn

    override fun shoot(flash: Boolean, done: (Uri?, Bitmap?) -> Unit) {
        val model = settings.model; val rotation = turn; val upright = upright(); val keep = settings.original
        val mode = if (model == Model.WEBCAM) FlashMode.OFF else settings.flash
        cam.shoot(mode) { raw, sensor ->
            ui.post { machine.exposed() }
            background({
                if (raw == null) null else {
                    val clean = Develop.frame(raw, sensor, upright)
                    val n = "KMP_%04d".format(settings.nextNumber())
                    if (keep) store.save(Develop.jpeg(clean, 95), "${n}_ORIGINAL")
                    val j = Develop.run(clean, model, flash, settings.stamp, font, n.hashCode())
                    store.save(j, n) to BitmapFactory.decodeByteArray(j, 0, j.size)
                }
            }) { view.reviewRotation = rotation; done(it?.first, it?.second) }
        }
    }

    override fun mic(ask: Boolean): Boolean {
        val ok = granted(Manifest.permission.RECORD_AUDIO)
        if (!ok && ask) micQuestion.launch(Manifest.permission.RECORD_AUDIO)
        return ok
    }

    override fun startVideo(done: (Boolean) -> Unit) {
        val model = settings.model; val stamp = settings.stamp; val held = turn; val way = upright(); val front = cam.front
        val fine = model == Model.COMPACT && cam.fast; val mic = mic(false)
        background({
            Recorder(File(cacheDir, "grabando.mp4"), model.look, fine, way, front, mic,
                { w, h -> DateStamp.overlay(w, h, way, model, stamp, font) },
                { px -> lcd.frame(px); view.postInvalidate() }, { ui.post { machine.stopFilm() } })
        }) {
            recorder = it; filmTurn = held
            if (it != null) cam.record(it)
            done(it != null)
        }
    }

    override fun stopVideo(done: (Uri?, Bitmap?) -> Unit) {
        val r = recorder; recorder = null; cam.record(null)
        background({
            try {
                if (r == null || !r.finish()) null else {
                    val u = store.save(r.file.inputStream(), "KMP_%04d".format(settings.nextNumber()), "video/mp4", "mp4")
                    u to try { store.cover(u) } catch (_: RuntimeException) { null }
                }
            } finally { r?.file?.delete() }
        }) { view.reviewRotation = filmTurn; done(it?.first, it?.second) }
    }

    override fun play(uri: Uri, ended: () -> Unit) = player.play(uri, ended)
    override fun stopPlaying() = player.stop()

    override fun save(jpeg: ByteArray, done: (Uri?) -> Unit) = background({ store.save(jpeg, "KMP_%04d".format(settings.nextNumber())) }, done)
    override fun list(done: (List<Uri>) -> Unit) = background({ store.list() }) { done(it ?: emptyList()) }
    override fun load(uri: Uri, done: (Bitmap?) -> Unit) = background({ if (Store.isVideo(uri)) store.cover(uri) else store.load(uri, 1600) }, done)
    override fun delete(uri: Uri, done: (Boolean) -> Unit) = background({ store.delete(uri) }) { done(it == true) }

    override fun share(uri: Uri) {
        val video = Store.isVideo(uri)
        val i = Intent(Intent.ACTION_SEND).setType(if (video) "video/mp4" else "image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(null, uri)
        startActivity(Intent.createChooser(i, if (video) "Enviar video" else "Enviar foto"))
    }

    override fun decorate(uri: Uri) {
        decorating = true
        startActivity(Intent(this, EditorActivity::class.java).setData(uri))
    }

    override fun pickPhoto() { try { picker.launch("image/*") } catch (_: ActivityNotFoundException) { sounds.play(sounds.error) } }

    override fun screenFlash(on: Boolean) {
        view.lamp = on
        window.attributes = window.attributes.apply { screenBrightness = if (on) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        redraw()
    }

    override fun quit() { ui.postDelayed({ finish() }, 350) }

    // ---- the volume keys are the shutter, except while a video plays

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean = if (machine.playing) super.onKeyDown(code, e) else when (code) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_CAMERA -> { if (e.repeatCount == 0) machine.down(Key.SHUTTER); true }
        else -> super.onKeyDown(code, e)
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean = if (machine.playing) super.onKeyUp(code, e) else when (code) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_CAMERA -> true
        else -> super.onKeyUp(code, e)
    }
}
