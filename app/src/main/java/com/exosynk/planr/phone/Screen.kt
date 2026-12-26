package com.exosynk.planr.phone

import android.content.Context
import android.provider.Settings.System
import android.provider.Settings.System.ACCELEROMETER_ROTATION
import android.provider.Settings.System.SCREEN_BRIGHTNESS
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
import android.provider.Settings.System.USER_ROTATION
import android.view.Surface
import kotlin.math.exp
import kotlin.math.roundToInt

/** How bright the screen is, and whether it turns with the phone. */
object Screen {

    /** [light] from 1 to 255, and whether the phone adapts it by itself. */
    data class Level(val light: Int, val automatic: Boolean)

    /** Whether PLANR may change this ("Modify system settings"). */
    fun allowed(c: Context): Boolean = System.canWrite(c)

    /** Null when the phone doesn't say. */
    fun level(c: Context): Level? {
        val light = read(c, SCREEN_BRIGHTNESS) ?: return null
        return Level(light, read(c, SCREEN_BRIGHTNESS_MODE) == SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
    }

    /** As far along Android's own slider as [percent] says. The phone stops adapting it, or it would change right away. */
    fun set(c: Context, percent: Int) = put(c, Level(light(percent), automatic = false))

    fun put(c: Context, level: Level) {
        write(c, SCREEN_BRIGHTNESS_MODE, if (level.automatic) SCREEN_BRIGHTNESS_MODE_AUTOMATIC else SCREEN_BRIGHTNESS_MODE_MANUAL)
        write(c, SCREEN_BRIGHTNESS, level.light)
    }

    fun turns(c: Context): Boolean? = read(c, ACCELEROMETER_ROTATION)?.let { it == 1 }

    fun setTurns(c: Context, on: Boolean) {
        // Without this the screen would jump to however it was locked the last time.
        if (!on) write(c, USER_ROTATION, Surface.ROTATION_0)
        write(c, ACCELEROMETER_ROTATION, if (on) 1 else 0)
    }

    /** Eyes see little light well, so Android's slider gives most of its way to it (the curve of its BrightnessUtils). */
    internal fun light(percent: Int): Int {
        val at = percent.coerceIn(0, 100) / 100f
        val linear = if (at <= R) (at / R) * (at / R) else exp((at - C) / A) + B
        return (DARKEST + (BRIGHTEST - DARKEST) * linear.coerceIn(0f, 12f) / 12f).roundToInt()
    }

    private fun read(c: Context, name: String): Int? = System.getInt(c.contentResolver, name, -1).takeIf { it >= 0 }

    private fun write(c: Context, name: String, value: Int) {
        System.putInt(c.contentResolver, name, value)
    }

    private const val DARKEST = 1
    private const val BRIGHTEST = 255
    private const val R = 0.5f
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f
}
