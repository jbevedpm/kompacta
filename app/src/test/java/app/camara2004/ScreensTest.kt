package app.camara2004

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Draws every screen with real graphics and walks through the keys. Pictures go to build/pantallas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreensTest {
    private val out = File("build/pantallas").apply { mkdirs() }
    private val sample: Bitmap by lazy {
        val f = System.getenv("CAMARA_FOTO")?.let(::File)
        if (f != null && f.exists()) BitmapFactory.decodeFile(f.path) else Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(-0x7f5f3f) }
    }

    private fun write(b: Bitmap, name: String) = File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private inner class Fake(val act: ComponentActivity) : Host {
        lateinit var view: CamView
        var shared = 0; var decorated = 0; var deleted = 0; var saved = 0
        val uris = ArrayList(listOf(Uri.parse("x://1"), Uri.parse("x://2")))
        override fun redraw() {}
        override fun bodyChanged() = view.rebuild()
        override fun modelChanged() = view.rebuild()
        override fun develop(src: Bitmap, model: Model, flash: Boolean, done: (ByteArray?, Bitmap?) -> Unit) {
            val j = Develop.run(src, model, flash, Stamp.Y2004, act.resources.getFont(R.font.silkscreen), 5); done(j, BitmapFactory.decodeByteArray(j, 0, j.size))
        }
        override fun shoot(flash: Boolean, done: (Uri?, Bitmap?) -> Unit) { view.machine.exposed(); done(uris[0], sample) }
        var filmed = 0; var playing: Uri? = null
        override fun mic(ask: Boolean) = true
        override fun startVideo(done: (Boolean) -> Unit) = done(true)
        override fun stopVideo(done: (Uri?, Bitmap?) -> Unit) { filmed++; val u = Uri.parse("x://media/video/$filmed"); uris.add(u); done(u, sample) }
        override fun play(uri: Uri, ended: () -> Unit) { playing = uri }
        override fun stopPlaying() { playing = null }
        override fun save(jpeg: ByteArray, done: (Uri?) -> Unit) { saved++; done(uris[0]) }
        override fun list(done: (List<Uri>) -> Unit) = done(uris.toList())
        override fun load(uri: Uri, done: (Bitmap?) -> Unit) = done(sample)
        override fun delete(uri: Uri, done: (Boolean) -> Unit) { deleted++; uris.remove(uri); done(true) }
        override fun share(uri: Uri) { shared++ }
        override fun decorate(uri: Uri) { decorated++ }
        override fun pickPhoto() {}
        override fun askPermission() {}
        override fun screenFlash(on: Boolean) {}
        override fun quit() {}
    }

    private fun shot(v: View, name: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); write(b, name) }
    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun stage(w: Int, h: Int): Pair<Fake, CamView> {
        val act = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val s = Settings(act); val host = Fake(act); val cam = Cam(act)
        val m = Machine(s, Sounds(act, s), cam, host)
        val font = act.resources.getFont(R.font.silkscreen)
        val v = CamView(act, font); host.view = v; v.machine = m; v.lcd = Lcd(act, m, font)
        val small = Bitmap.createScaledBitmap(sample, 320, 240, true); val px = IntArray(320 * 240); small.getPixels(px, 0, 320, 0, 0, 320, 240)
        Darkroom.develop(px, 320, 240, s.model.look, null, 3); v.lcd.frame(px)
        v.layout(0, 0, w, h)
        return host to v
    }

    @Test fun walk() {
        val (host, v) = stage(1080, 2340); val m = v.machine
        m.boot(); pass(1500); shot(v, "01-arranque"); pass(1000)
        assertEquals(Screen.SHOOT, m.screen); shot(v, "02-compacta")
        m.down(Key.MENU); m.down(Key.DOWN); shot(v, "03-menu"); m.down(Key.MENU)
        m.down(Key.SHUTTER); pass(400); assertEquals(Screen.REVIEW, m.screen); shot(v, "04-recien"); pass(3000); assertEquals(Screen.SHOOT, m.screen)
        m.down(Key.TIMER); m.down(Key.SHUTTER); pass(2500); assertEquals(8, m.countdown); shot(v, "05-cuenta"); m.down(Key.OK); assertEquals(0, m.countdown); m.down(Key.TIMER)
        m.down(Key.PLAY); assertEquals(Screen.PLAY, m.screen); shot(v, "06-ver")
        m.down(Key.UP); assertEquals(1, host.shared); m.down(Key.DOWN); assertEquals(1, host.decorated)
        m.down(Key.TRASH); shot(v, "07-borrar"); m.down(Key.MENU); assertEquals(0, host.deleted); m.down(Key.TRASH); m.down(Key.OK); assertEquals(1, host.deleted); assertEquals(1, m.photos.size)
        m.down(Key.TRASH); m.down(Key.OK); shot(v, "08-vacio"); m.down(Key.OK); assertEquals(Screen.SHOOT, m.screen)
        host.uris.add(Uri.parse("x://3"))
        m.import(sample); assertEquals(Screen.IMPORT, m.screen); m.down(Key.FLASH); assertTrue(m.importFlash); shot(v, "09-traer")
        m.down(Key.RIGHT); assertEquals(Model.FLIP, m.settings.model); shot(v, "10-tapita"); m.down(Key.RIGHT); shot(v, "11-webcam")
        m.down(Key.OK); assertEquals(1, host.saved); assertEquals(Screen.PLAY, m.screen); m.down(Key.OK)
        repeat(8) { m.down(Key.MENU); m.down(Key.UP); m.down(Key.OK); assertEquals(Screen.ABOUT, m.screen); m.down(Key.OK); m.down(Key.MENU) }
        assertEquals(Screen.SHOOT, m.screen)
        for (md in Model.entries) { m.settings.model = md; m.needsPermission = md == Model.FLIP; v.layout(0, 0, 720, 1280); v.rebuild(); shot(v, "12-chico-$md") }
    }

    /** Every key must answer to a touch in its middle, in the three casings and on short and long phones. */
    @Test fun keysAreReachable() {
        for (h in listOf(1836, 1920, 2340, 2520)) for (md in Model.entries) {
            val b = Body.of(md, h / 3f, 0f, 0f, android.graphics.Typeface.DEFAULT)
            for (k in b.buttons) {
                val x = k.touch.centerX(); val y = k.touch.centerY()
                val hit = b.buttons.filter { it.touch.contains(x, y) }.minByOrNull { kotlin.math.hypot(it.touch.centerX() - x, it.touch.centerY() - y) }
                assertEquals("$md $h ${k.key}", k.key, hit?.key)
                assertTrue("$md $h ${k.key} fuera de pantalla", y > 0 && k.touch.bottom <= h / 3f + 8)
                assertTrue("$md ${k.key} sobre el LCD", !b.lcd.contains(x, y))
            }
        }
    }

    /** Pressing the same spot again and again goes through all the models; another spot mutes in all of them. */
    @Test fun sameSpotInEveryCasing() {
        for (h in listOf(1836, 1920, 2340, 2520)) {
            for ((top, bottom) in listOf(0f to 0f, 28f to 16f, 34f to 48f)) {
                val all = Model.entries.map { Body.of(it, h / 3f, top, bottom, android.graphics.Typeface.DEFAULT) }
                for (k in listOf(Key.MODEL, Key.MUTE, Key.WIDE, Key.TELE)) for (from in all) {
                    val t = from.buttons.first { it.key == k }.touch // the middle of the key in one casing must be the same key in the others
                    for (b in all) assertEquals("${from.javaClass.simpleName} > ${b.javaClass.simpleName} $h $top $bottom", k, b.buttons.firstOrNull { it.touch.contains(t.centerX(), t.centerY()) }?.key)
                }
            }
        }
        val (_, v) = stage(1080, 2340); val m = v.machine; m.boot(); pass(2500)
        val seen = List(3) { m.down(Key.MODEL); m.settings.model }.toSet(); assertEquals(3, seen.size)
        assertEquals(SoundMode.SHUTTER, m.settings.sound); m.down(Key.MUTE); assertTrue(m.settings.muted); shot(v, "13-mute"); m.down(Key.MUTE); assertEquals(SoundMode.SHUTTER, m.settings.sound)
        m.settings.sound = SoundMode.ALL; m.down(Key.PLAY); m.down(Key.MUTE); m.down(Key.MUTE); assertEquals(SoundMode.ALL, m.settings.sound)
        m.down(Key.MODEL); assertEquals(Screen.SHOOT, m.screen)
    }

    @Test fun filming() {
        val (host, v) = stage(1080, 2340); val m = v.machine; m.boot(); pass(2500)
        m.recorded = { 83_000L }
        for (md in Model.entries) {
            m.settings.model = md; m.down(Key.VIDEO); assertTrue(m.video); shot(v, "30-video-$md")
            m.down(Key.SHUTTER); pass(500); assertTrue(m.recording)
            m.down(Key.MODEL); assertEquals(md, m.settings.model); pass(1700); shot(v, "31-rec-$md")
            m.down(Key.SHUTTER); assertEquals(Screen.REVIEW, m.screen); if (md == Model.COMPACT) shot(v, "32-recien-video"); pass(2500); assertEquals(Screen.SHOOT, m.screen)
            m.down(Key.VIDEO); assertTrue(!m.video)
        }
        assertEquals(3, host.filmed)
        m.down(Key.PLAY); assertTrue(m.onVideo); shot(v, "33-ver-video")
        m.down(Key.OK); assertTrue(m.playing); m.down(Key.OK); assertTrue(!m.playing)
        m.down(Key.OK); m.down(Key.LEFT); assertEquals(null, host.playing); m.down(Key.DOWN); assertEquals(0, host.decorated)
        m.down(Key.TRASH); shot(v, "34-borrar-video"); m.down(Key.OK); assertEquals(1, host.deleted); m.down(Key.MENU)
        // Leaving the app in the middle saves what there is
        m.down(Key.VIDEO); m.down(Key.SHUTTER); pass(500); m.pause(); assertEquals(4, host.filmed); m.resume(); pass(3000)
        for (md in Model.entries) { m.settings.model = md; v.layout(0, 0, 720, 1280); v.rebuild(); shot(v, "35-chico-$md") }
    }

    /** The date must sit in the same corner as in a photo once the player turns the picture. */
    @Test fun videoPixels() {
        val font = Robolectric.buildActivity(ComponentActivity::class.java).setup().get().resources.getFont(R.font.silkscreen)
        for (t in listOf(0, 90, 180, 270)) {
            val o = DateStamp.overlay(320, 240, t, Model.COMPACT, Stamp.Y2004, font)!!
            val n = o.indices.filter { o[it] ushr 24 > 200 }; val x = n.map { it % 320 }.average() / 320; val y = n.map { it / 320 }.average() / 240
            val (ex, ey) = when (t) { 0 -> 1 to 1; 90 -> 1 to 0; 180 -> 0 to 0; else -> 0 to 1 }
            assertEquals("x $t", ex, if (x > .5) 1 else 0); assertEquals("y $t", ey, if (y > .5) 1 else 0)
        }
        val src = IntArray(320 * 240) { -0x1000000 or (it % 320 * 255 / 319 shl 16) or (it / 320 * 255 / 239 shl 8) or 77 }; val dst = IntArray(640 * 480)
        Frames.enlarge(src, 320, 240, dst, 640, 480)
        for (i in listOf(0, 639, 640 * 479, 640 * 480 - 1, 640 * 240 + 320)) {
            val a = dst[i]; val b = src[i / 640 / 2 * 320 + i % 640 / 2]
            for (sh in listOf(24, 16, 8, 0)) assertTrue("$i $sh", kotlin.math.abs((a ushr sh and 255) - (b ushr sh and 255)) <= 2)
        }
        val big = IntArray(480 * 360) { src[it / 480 * 2 / 3 * 320 + it % 480 * 2 / 3] }
        for ((w, base) in listOf(320 to src, 480 to big)) {
            val t = (0 until 60).map { val p = base.copyOf(); val a = System.nanoTime(); Darkroom.develop(p, w, w * 3 / 4, Looks.COMPACT, null, it); (System.nanoTime() - a) / 1e6 }.drop(30).average()
            println("revelado $w: %.1f ms".format(t))
        }
    }

    @Test fun clock() {
        val ms = 1_000_000L
        val good = FrameClock(); val g = (0..60).map { good.time(5_000 * ms + it * 33 * ms, 90_000 * ms + it * 33 * ms + it % 3 * 20 * ms) }
        assertEquals((0..60).map { it * 33 * ms }, g) // arrival jitter does not matter
        val micro = FrameClock(); val m = (0..60).map { micro.time(5_000_000L + it * 33_000L, it * 33 * ms) }
        assertEquals(60 * 33 * ms, m.last()); assertTrue(m.zipWithNext().all { (a, b) -> b >= a })
        val jump = FrameClock(); val j = (0..60).map { jump.time(if (it < 5) it * 33 * ms else 900_000 * ms, it * 33 * ms) }
        assertEquals(60 * 33 * ms, j.last())
    }

    @Test fun flog() {
        val act = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val f = Flog(sample, Lettering(act.resources.getFont(R.font.silkscreen)))
        Theme.entries.forEachIndexed { i, t ->
            f.theme = t; f.frame = Frame.entries[i + 1]; f.sparkles = 2; f.items.clear()
            if (i == 0) Art.ALL.forEachIndexed { k, a -> f.items.add(Item(a, "", Ink.PINK, .12f + k % 5 * .19f, .25f + k / 5 * .13f, .15f)) }
            else { f.items.add(Item(Art.ALL[i], "", Ink.PINK, .2f, .3f, .22f, -12f)); f.items.add(Item(null, "lAs PiBaS", Ink.entries[i], .5f, .62f, .7f, -6f)) }
            write(f.render(720, i), "20-flog-$t")
        }
        f.story = false; f.frame = Frame.NEON; write(f.render(720, 1), "21-solo-foto")
        val frames = (0 until Flog.FRAMES).map { t -> f.render(480, t).let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } } }
        File(out, "flog.gif").outputStream().use { Gif.write(frames, 480, frames[0].size / 480, 12, it) }
    }
}
