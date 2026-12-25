package app.camara2004

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

enum class Key {
    SHUTTER, TELE, WIDE, UP, DOWN, LEFT, RIGHT, OK, MENU, PLAY, TRASH, LENS, MODEL, FLASH, TIMER, SHARE, IMPORT, POWER, TONE, MUTE, STAMP, VIDEO,
}

enum class Screen { BOOT, SHOOT, MENU, WRITING, REVIEW, PLAY, DELETE, IMPORT, ABOUT }

/** What the machine needs from Android. Every call happens on the main thread. */
interface Host {
    fun redraw()
    fun modelChanged()
    /** The casing has to be painted again. */
    fun bodyChanged()
    /** Develops [src] and answers with JPEG and a bitmap to show; runs in the background. */
    fun develop(src: Bitmap, model: Model, flash: Boolean, done: (ByteArray?, Bitmap?) -> Unit)
    /** Shoots, develops and saves. [printed] is null if something failed. */
    fun shoot(flash: Boolean, done: (uri: Uri?, printed: Bitmap?) -> Unit)
    /** Whether the microphone may be used; [ask] shows Android's question if it was not answered yet. */
    fun mic(ask: Boolean): Boolean
    fun startVideo(done: (Boolean) -> Unit)
    /** Closes and saves the video. [cover] is its first picture. */
    fun stopVideo(done: (uri: Uri?, cover: Bitmap?) -> Unit)
    fun play(uri: Uri, ended: () -> Unit)
    fun stopPlaying()
    fun save(jpeg: ByteArray, done: (Uri?) -> Unit)
    fun list(done: (List<Uri>) -> Unit)
    fun load(uri: Uri, done: (Bitmap?) -> Unit)
    fun delete(uri: Uri, done: (Boolean) -> Unit)
    fun share(uri: Uri)
    fun decorate(uri: Uri)
    fun pickPhoto()
    fun askPermission()
    fun screenFlash(on: Boolean)
    fun quit()
}

/** The firmware: which screen is showing and what each key does. */
class Machine(val settings: Settings, val sounds: Sounds, val cam: Cam, private val host: Host) {
    private val h = Handler(Looper.getMainLooper())
    var screen = Screen.BOOT; private set
    var since = SystemClock.uptimeMillis(); private set
    var problem: String? = null
    var needsPermission = false

    // Shooting
    var focusX = .5f; private set
    var focusY = .5f; private set
    var focused = false; private set
    var focusUntil = 0L; private set
    var countdown = 0; private set
    var blackout = false; private set
    var zoomShownUntil = 0L; private set
    var hintUntil = 0L; private set
    var hint = ""; private set
    var chargingUntil = 0L; private set
    private var armed = false
    private var zoomDir = 0

    // Filming
    var video = false; private set
    var recording = false; private set
    var light = false; private set
    var hasMic = true; private set
    /** Milliseconds of video so far. */
    var recorded: () -> Long = { 0L }
    private var away = false
    val playing get() = playingUri != null
    private var playingUri: Uri? = null
    private val current get() = if (screen == Screen.REVIEW || screen == Screen.DELETE && back == Screen.SHOOT) last else photos.getOrNull(index)
    val onVideo get() = current?.let(Store::isVideo) == true

    // Looking at photos
    var photos: List<Uri> = emptyList(); private set
    var index = 0; private set
    var photo: Bitmap? = null; private set
    var loading = false; private set
    var photoZoom = 1f; private set
    var panX = 0f; var panY = 0f
    private var last: Uri? = null
    private var back = Screen.SHOOT

    // Importing
    private var source: Bitmap? = null
    private var printed: ByteArray? = null
    var importFlash = false; private set

    var menuIndex = 0; private set

    class Item(val label: String, val value: () -> String, val change: ((Int) -> Unit)?, val enter: (() -> Unit)? = null)

    val menu = listOf(
        Item("MODELO", { settings.model.title }, { setModel(it) }),
        Item("FLASH", { settings.flash.title }, { settings.flash = turn(FlashMode.entries, settings.flash, it) }),
        Item("FECHA", { settings.stamp.title }, { settings.stamp = turn(Stamp.entries, settings.stamp, it) }),
        Item("DISPARADOR 10 SEG", { yes(settings.timer) }, { settings.timer = !settings.timer }),
        Item("SONIDOS", { settings.sound.title }, { settings.sound = turn(SoundMode.entries, settings.sound, it); host.bodyChanged() }),
        Item("GUARDAR ORIGINAL", { yes(settings.original) }, { settings.original = !settings.original }),
        Item("LENTE", { if (cam.front) "SELFIE" else "ATRÁS" }, { swapLens() }),
        Item("USAR FOTO DEL CELU", { "" }, null, { host.pickPhoto() }),
        Item("ACERCA DE", { "" }, null, { go(Screen.ABOUT) }),
    )

    private fun yes(b: Boolean) = if (b) "SÍ" else "NO"
    private fun <T> turn(all: List<T>, v: T, d: Int) = all[(all.indexOf(v) + d + all.size) % all.size]

    fun boot() {
        go(Screen.BOOT)
        sounds.play(sounds.boot)
        h.postDelayed({ if (screen == Screen.BOOT) go(Screen.SHOOT) }, 2000)
    }

    private fun go(s: Screen) {
        screen = s; if (s != Screen.PLAY) stopPlaying(); cam.live = s == Screen.SHOOT || s == Screen.MENU; since = SystemClock.uptimeMillis()
        host.redraw()
    }

    /** The app went to the background: nothing may stay half pressed. */
    fun pause() {
        away = true
        zoomEnd(); cancelTimer(); host.screenFlash(false); stopPlaying()
        if (recording) stopFilm()
        if (light) { light = false; cam.torch(false) }
    }

    fun resume() { away = false; if (video) hasMic = host.mic(false) }

    fun down(k: Key) {
        if (screen == Screen.BOOT || screen == Screen.WRITING || armed) return
        if (recording) {
            when (k) {
                Key.SHUTTER, Key.OK, Key.POWER -> stopFilm()
                Key.TELE -> zoomBegin(1)
                Key.WIDE -> zoomBegin(-1)
                Key.TONE -> {}
                else -> say("PRIMERO PARÁ DE GRABAR")
            }
            return
        }
        if (k == Key.POWER) { sounds.play(sounds.off); host.quit(); return }
        if (k == Key.TONE) return
        if (k == Key.MUTE) { // works on every screen
            settings.toggleMute(); if (settings.muted) sounds.zoomStop()
            host.bodyChanged(); say(if (settings.muted) "SIN SONIDO" else "SONIDO: ${settings.sound.title}")
            return
        }
        if (countdown > 0) { cancelTimer(); sounds.play(sounds.error); return }
        when (screen) {
            Screen.SHOOT -> shootKey(k)
            Screen.MENU -> menuKey(k)
            Screen.REVIEW -> if (k == Key.TRASH) askDelete(Screen.SHOOT) else if (k == Key.SHARE) shareCurrent() else {
                leavePhoto(); if (k == Key.PLAY) openPlay() else if (k == Key.DOWN) last?.let(::decorate) else if (k != Key.OK) shootKey(k)
            }
            Screen.PLAY -> playKey(k)
            Screen.DELETE -> when (k) {
                Key.OK, Key.TRASH -> reallyDelete()
                else -> { beep(); go(back) ; if (back == Screen.SHOOT) leavePhoto() }
            }
            Screen.IMPORT -> importKey(k)
            Screen.ABOUT -> { beep(); go(Screen.MENU) }
            else -> {}
        }
    }

    fun up(k: Key) { if (k == Key.TELE || k == Key.WIDE) zoomEnd() }

    private fun beep() = sounds.play(sounds.beep)

    private fun say(s: String) { hint = s; hintUntil = SystemClock.uptimeMillis() + 1600; host.redraw(); h.postDelayed({ host.redraw() }, 1650) }

    // ---- shooting

    private fun shootKey(k: Key) {
        when (k) {
            Key.SHUTTER, Key.OK -> if (needsPermission) host.askPermission() else if (settings.timer) startTimer() else fire()
            Key.TELE -> zoomBegin(1)
            Key.WIDE -> zoomBegin(-1)
            Key.UP, Key.FLASH -> {
                beep()
                if (settings.model == Model.WEBCAM) say("LA WEBCAM NO TIENE FLASH")
                else if (video) {
                    if (!cam.hasFlash) say("ESTE LENTE NO TIENE LUZ") else { light = !light; cam.torch(light); say(if (light) "LUZ PRENDIDA" else "LUZ APAGADA") }
                }
                else { settings.flash = turn(FlashMode.entries, settings.flash, 1); say("FLASH: ${settings.flash.title}") }
            }
            Key.LEFT, Key.TIMER -> { beep(); settings.timer = !settings.timer; say(if (settings.timer) "DISPARO EN 10 SEG" else "DISPARO NORMAL") }
            Key.RIGHT, Key.STAMP -> { beep(); settings.stamp = turn(Stamp.entries, settings.stamp, 1); say("FECHA: ${settings.stamp.title}") }
            Key.DOWN, Key.LENS -> { beep(); swapLens() }
            Key.MODEL -> { beep(); setModel(1) }
            Key.MENU -> { beep(); menuIndex = 0; go(Screen.MENU) }
            Key.PLAY, Key.SHARE, Key.TRASH -> { beep(); openPlay() }
            Key.IMPORT -> { beep(); host.pickPhoto() }
            Key.VIDEO -> { beep(); setVideo(!video) }
            else -> {}
        }
    }

    // ---- filming

    private fun setVideo(on: Boolean) {
        video = on; cam.video = on
        if (!on && light) { light = false; cam.torch(false) }
        if (on) hasMic = host.mic(true)
        host.bodyChanged(); say(if (on) "MODO VIDEO" else "MODO FOTO")
    }

    private fun startFilm() {
        if (problem != null) { sounds.play(sounds.error); return }
        armed = true; focused = false
        sounds.play(sounds.focus)
        hasMic = host.mic(false)
        // Let the beep die before the microphone opens
        h.postDelayed({
            sounds.zoomStop(); sounds.quiet = true
            host.startVideo { ok ->
                armed = false
                if (!ok) { sounds.quiet = false; sounds.play(sounds.error); say("NO PUDE GRABAR") } else {
                    recording = true; hintUntil = 0
                    host.bodyChanged()
                    if (away) stopFilm()
                }
            }
        }, if (settings.sound == SoundMode.ALL) 300 else 30)
    }

    fun stopFilm() {
        if (!recording) return
        recording = false; zoomEnd()
        host.bodyChanged(); go(Screen.WRITING)
        host.stopVideo { uri, cover ->
            sounds.quiet = false
            if (uri == null) { sounds.play(sounds.error); go(Screen.SHOOT); say("ERROR DE TARJETA") } else {
                sounds.play(sounds.beep)
                last = uri; photo = cover; photoZoom = 1f
                go(Screen.REVIEW)
                h.postDelayed({ if (screen == Screen.REVIEW && last == uri) leavePhoto() }, 2200)
            }
        }
    }

    // ---- playing a video on the LCD

    private fun togglePlay() {
        val u = current ?: return
        if (playing) { stopPlaying(); host.redraw(); return }
        playingUri = u; photoZoom = 1f; panX = 0f; panY = 0f
        host.play(u) { if (playingUri == u) { playingUri = null; host.redraw() } }
        host.redraw()
    }

    private fun stopPlaying() { if (playing) { playingUri = null; host.stopPlaying() } }

    private fun decorate(u: Uri) { if (Store.isVideo(u)) { sounds.play(sounds.error); say("SOLO SE DECORAN FOTOS") } else host.decorate(u) }

    private fun setModel(d: Int) {
        settings.model = turn(Model.entries, settings.model, d)
        cam.look = settings.model.look
        if (light && settings.model == Model.WEBCAM) { light = false; cam.torch(false) }
        host.modelChanged()
        say(settings.model.title)
        if (screen == Screen.IMPORT) reprint()
    }

    private fun swapLens() { light = false; if (!cam.flip()) sounds.play(sounds.error) else say(if (cam.front) "SELFIE" else "LENTE DE ATRÁS") }

    fun tapFocus(x: Float, y: Float) {
        if (screen != Screen.SHOOT || armed || countdown > 0) return
        if (needsPermission) { host.askPermission(); return }
        focusX = x; focusY = y; focused = false
        focusUntil = SystemClock.uptimeMillis() + 4000
        cam.focus(x, y)
        h.postDelayed({ if (screen == Screen.SHOOT) { focused = true; sounds.play(sounds.focus); host.redraw() } }, 450)
        h.postDelayed({ if (SystemClock.uptimeMillis() >= focusUntil) { focused = false; focusX = .5f; focusY = .5f; host.redraw() } }, 4050)
        host.redraw()
    }

    private fun zoomBegin(d: Int) {
        if (cam.maxZoom <= 1.01f) { sounds.play(sounds.error); return }
        zoomDir = d
        if ((d > 0 && cam.zoom < cam.maxZoom) || (d < 0 && cam.zoom > 1f)) sounds.zoomStart(d > 0)
        zoomStep()
    }

    private fun zoomStep() {
        if (zoomDir == 0) return
        // The lens moves in small jerks, like a little motor would
        cam.setZoom(cam.zoom * (if (zoomDir > 0) 1.045f else 1 / 1.045f))
        zoomShownUntil = SystemClock.uptimeMillis() + 1500
        host.redraw()
        if (cam.zoom >= cam.maxZoom && zoomDir > 0 || cam.zoom <= 1f && zoomDir < 0) sounds.zoomStop()
        h.postDelayed(::zoomStep, 70)
    }

    private fun zoomEnd() { zoomDir = 0; sounds.zoomStop() }

    private val tick = object : Runnable {
        override fun run() {
            countdown--
            host.redraw()
            if (countdown <= 0) { countdown = 0; fire() } else {
                sounds.play(sounds.tick, if (countdown <= 3) 1.35f else 1f)
                h.postDelayed(this, 1000)
            }
        }
    }

    private fun startTimer() { countdown = 10; sounds.play(sounds.tick); host.redraw(); h.postDelayed(tick, 1000) }
    private fun cancelTimer() { h.removeCallbacks(tick); countdown = 0; host.redraw() }

    private fun fire() {
        if (video) { startFilm(); return }
        if (problem != null) { sounds.play(sounds.error); return }
        armed = true; focused = true; focusUntil = SystemClock.uptimeMillis() + 2000
        sounds.play(sounds.focus)
        host.redraw()
        val flash = settings.model != Model.WEBCAM &&
            (settings.flash == FlashMode.ON || settings.flash == FlashMode.AUTO && cam.brightness < 70f)
        val lamp = flash && !cam.hasFlash
        if (lamp) host.screenFlash(true)
        h.postDelayed({
            host.shoot(flash) { uri, bmp ->
                armed = false
                if (lamp) host.screenFlash(false)
                if (uri == null || bmp == null) { sounds.play(sounds.error); go(Screen.SHOOT); say("ERROR DE TARJETA") } else {
                    last = uri; photo = bmp; photoZoom = 1f
                    if (flash) { chargingUntil = SystemClock.uptimeMillis() + 3500; sounds.play(sounds.charge) }
                    go(Screen.REVIEW)
                    h.postDelayed({ if (screen == Screen.REVIEW && last == uri) leavePhoto() }, 2600)
                }
            }
        }, if (lamp) 420 else 260)
    }

    /** The exposure is over: the LCD goes black and the camera starts writing. */
    fun exposed() {
        sounds.play(sounds.shutter)
        focused = false; blackout = true
        go(Screen.WRITING)
        h.postDelayed({ blackout = false; host.redraw() }, 260)
    }

    private fun leavePhoto() { photo = null; go(Screen.SHOOT) }

    // ---- menu

    private fun menuKey(k: Key) {
        val item = menu[menuIndex]
        when (k) {
            Key.UP -> { beep(); menuIndex = (menuIndex + menu.size - 1) % menu.size }
            Key.DOWN -> { beep(); menuIndex = (menuIndex + 1) % menu.size }
            Key.LEFT -> { beep(); item.change?.invoke(-1) }
            Key.RIGHT -> { beep(); if (item.change != null) item.change.invoke(1) else item.enter?.invoke() }
            Key.OK -> { beep(); if (item.enter != null) item.enter.invoke() else item.change?.invoke(1) }
            Key.MENU, Key.SHUTTER -> { beep(); go(Screen.SHOOT) }
            Key.PLAY -> { beep(); openPlay() }
            Key.MODEL -> { beep(); setModel(1) }
            else -> {}
        }
        host.redraw()
    }

    fun tapMenu(row: Int) {
        if (row !in menu.indices) return
        menuIndex = row
        menuKey(Key.OK)
    }

    // ---- playback

    private fun openPlay() {
        photo = null; loading = true; photos = emptyList()
        go(Screen.PLAY)
        host.list { all ->
            photos = all; index = all.size - 1
            if (all.isEmpty()) { loading = false; host.redraw() } else show()
        }
    }

    private fun show() {
        stopPlaying()
        val u = photos.getOrNull(index) ?: return
        loading = true; photoZoom = 1f; panX = 0f; panY = 0f
        host.redraw()
        host.load(u) { b ->
            if (photos.getOrNull(index) == u && screen != Screen.SHOOT) { photo = b; loading = false; host.redraw() }
        }
    }

    private fun playKey(k: Key) {
        if (onVideo) when (k) {
            Key.OK -> { togglePlay(); return }
            Key.TELE, Key.WIDE -> return
            else -> stopPlaying()
        }
        when (k) {
            Key.LEFT -> step(-1)
            Key.RIGHT -> step(1)
            Key.UP, Key.SHARE -> shareCurrent()
            Key.TRASH -> if (photo != null) askDelete(Screen.PLAY) else sounds.play(sounds.error)
            Key.TELE -> { beep(); photoZoom = (photoZoom * 1.6f).coerceAtMost(6f) }
            Key.WIDE -> { beep(); photoZoom = (photoZoom / 1.6f).coerceAtLeast(1f); if (photoZoom < 1.05f) { photoZoom = 1f; panX = 0f; panY = 0f } }
            Key.SHUTTER, Key.PLAY, Key.MENU, Key.OK -> { beep(); leavePhoto() }
            Key.DOWN -> { val u = photos.getOrNull(index); if (u == null) sounds.play(sounds.error) else { beep(); decorate(u) } }
            Key.IMPORT -> { beep(); host.pickPhoto() }
            Key.MODEL -> { beep(); leavePhoto(); setModel(1) }
            Key.VIDEO -> { leavePhoto(); shootKey(k) }
            else -> {}
        }
        host.redraw()
    }

    fun step(d: Int) {
        if (screen != Screen.PLAY || photos.size < 2) { sounds.play(sounds.error); return }
        beep(); index = (index + d + photos.size) % photos.size; show()
    }

    private fun shareCurrent() {
        val u = if (screen == Screen.REVIEW) last else photos.getOrNull(index)
        if (u == null) sounds.play(sounds.error) else { beep(); host.share(u) }
    }

    private fun askDelete(from: Screen) { beep(); back = from; go(Screen.DELETE) }

    private fun reallyDelete() {
        val u = (if (back == Screen.SHOOT) last else photos.getOrNull(index)) ?: return
        host.delete(u) { ok ->
            if (!ok) sounds.play(sounds.error) else beep()
            if (back == Screen.SHOOT) leavePhoto() else {
                if (ok) photos = photos - u
                index = index.coerceAtMost(photos.size - 1).coerceAtLeast(0)
                photo = null
                go(Screen.PLAY)
                if (photos.isNotEmpty()) show()
            }
        }
    }

    // ---- a photo that was already on the phone

    fun import(b: Bitmap?) {
        if (b == null) { sounds.play(sounds.error); go(Screen.SHOOT); say("NO PUDE ABRIR LA FOTO"); return }
        cancelTimer(); source = b; importFlash = false; photoZoom = 1f; panX = 0f; panY = 0f
        photo = null
        go(Screen.IMPORT)
        reprint()
    }

    private fun reprint() {
        val s = source ?: return
        val m = settings.model; val f = importFlash
        loading = true; printed = null; host.redraw()
        host.develop(s, m, f) { jpeg, b ->
            if (screen == Screen.IMPORT && source === s && settings.model == m && importFlash == f) {
                printed = jpeg; photo = b; loading = false; host.redraw()
            }
        }
    }

    private fun importKey(k: Key) {
        when (k) {
            Key.LEFT -> { beep(); setModel(-1) }
            Key.RIGHT, Key.MODEL -> { beep(); setModel(1) }
            Key.UP, Key.FLASH -> if (settings.model == Model.WEBCAM) sounds.play(sounds.error) else { beep(); importFlash = !importFlash; reprint() }
            Key.TELE -> { beep(); photoZoom = (photoZoom * 1.6f).coerceAtMost(6f) }
            Key.WIDE -> { beep(); photoZoom = (photoZoom / 1.6f).coerceAtLeast(1f); if (photoZoom < 1.05f) { photoZoom = 1f; panX = 0f; panY = 0f } }
            Key.OK, Key.SHUTTER -> {
                val j = printed
                if (j == null) { sounds.play(sounds.error); return }
                sounds.play(sounds.shutter); go(Screen.WRITING)
                host.save(j) { u ->
                    source = null; printed = null
                    if (u == null) { sounds.play(sounds.error); leavePhoto(); say("ERROR DE TARJETA") } else openPlay()
                }
            }
            Key.MENU, Key.PLAY, Key.TRASH -> { beep(); source = null; printed = null; leavePhoto() }
            else -> {}
        }
        host.redraw()
    }

    /** Back from another screen: there may be new pictures. */
    fun refresh() { if (screen == Screen.PLAY) openPlay() }

    /** Android's back gesture. True if it was used. */
    fun goBack(): Boolean {
        if (recording) { stopFilm(); return true }
        if (playing) { stopPlaying(); host.redraw(); return true }
        if (countdown > 0) { cancelTimer(); return true }
        when (screen) {
            Screen.MENU -> go(Screen.SHOOT)
            Screen.ABOUT -> go(Screen.MENU)
            Screen.PLAY, Screen.REVIEW, Screen.IMPORT -> { source = null; leavePhoto() }
            Screen.DELETE -> if (back == Screen.PLAY) go(Screen.PLAY) else leavePhoto()
            Screen.WRITING -> {}
            else -> return false
        }
        return true
    }
}
