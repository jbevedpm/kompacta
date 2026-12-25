package app.camara2004

import android.content.Context

/** The three cameras. Sizes are for a horizontal photo; [upscale] enlarges the saved file with visible softness. */
enum class Model(
    val title: String, val look: Look, val w: Int, val h: Int,
    val upscale: Int, val quality: Int, val sizeLabel: String,
) {
    COMPACT("COMPACTA", Looks.COMPACT, 1600, 1200, 1, 84, "2M"),
    FLIP("TAPITA", Looks.FLIP, 640, 480, 1, 52, "VGA"),
    WEBCAM("WEBCAM", Looks.WEBCAM, 320, 240, 2, 34, "320"),
}

enum class FlashMode(val title: String) { AUTO("AUTO"), ON("SIEMPRE"), OFF("NO") }

enum class Stamp(val title: String) { REAL("HOY"), Y2004("EN 2004"), OFF("NO") }

enum class SoundMode(val title: String) { SHUTTER("SOLO FOTO"), ALL("TODOS"), OFF("NO") }

class Settings(c: Context) {
    private val p = c.getSharedPreferences("camara", Context.MODE_PRIVATE)

    var model: Model
        get() = pick(Model.entries, "model", Model.COMPACT)
        set(v) = put("model", v)
    var flash: FlashMode
        get() = pick(FlashMode.entries, "flash", FlashMode.AUTO)
        set(v) = put("flash", v)
    var stamp: Stamp
        get() = pick(Stamp.entries, "stamp", Stamp.REAL)
        set(v) = put("stamp", v)
    var timer: Boolean
        get() = p.getBoolean("timer", false)
        set(v) = p.edit().putBoolean("timer", v).apply()
    var sound: SoundMode
        get() = pick(SoundMode.entries, "sounds", SoundMode.SHUTTER)
        set(v) { if (v != SoundMode.OFF) put("soundsOn", v); put("sounds", v) }
    val muted get() = sound == SoundMode.OFF

    /** The mute key: silence, or back to whatever sounded before. */
    fun toggleMute() { sound = if (muted) pick(SoundMode.entries, "soundsOn", SoundMode.SHUTTER) else SoundMode.OFF }
    var original: Boolean
        get() = p.getBoolean("original", false)
        set(v) = p.edit().putBoolean("original", v).apply()

    fun nextNumber(): Int {
        val n = p.getInt("counter", 0) % 9999 + 1
        p.edit().putInt("counter", n).apply()
        return n
    }

    private fun <T : Enum<T>> pick(all: List<T>, key: String, def: T): T {
        val name = p.getString(key, null)
        return all.firstOrNull { it.name == name } ?: def
    }

    private fun put(key: String, v: Enum<*>) = p.edit().putString(key, v.name).apply()
}
