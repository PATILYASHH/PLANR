package com.exosynk.planr.phone

import android.app.Application
import android.provider.Settings.System
import android.provider.Settings.System.ACCELEROMETER_ROTATION
import android.provider.Settings.System.SCREEN_BRIGHTNESS
import android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.allowChangingSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScreenTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private operator fun get(name: String) = System.getInt(app.contentResolver, name, -1)
    private operator fun set(name: String, value: Int) = System.putInt(app.contentResolver, name, value).let { }

    /** Half way on Android's own slider is far less than half of the light. */
    @Test fun asAndroidsOwnSlider() {
        assertEquals(listOf(1, 15, 22, 255), listOf(0, 40, 50, 100).map(Screen::light))
        val all = (0..100).map(Screen::light)
        assertEquals("never darker for more", all.sorted(), all)
    }

    @Test fun automaticIsOffMeanwhile() {
        this[SCREEN_BRIGHTNESS] = 200
        this[SCREEN_BRIGHTNESS_MODE] = 1
        val before = Screen.level(app)
        Screen.set(app, 40)
        assertEquals(listOf(15, 0), listOf(this[SCREEN_BRIGHTNESS], this[SCREEN_BRIGHTNESS_MODE]))
        Screen.put(app, before!!)
        assertEquals(listOf(200, 1), listOf(this[SCREEN_BRIGHTNESS], this[SCREEN_BRIGHTNESS_MODE]))
    }

    @Test fun turning() {
        this[ACCELEROMETER_ROTATION] = 1
        assertEquals(true, Screen.turns(app))
        this[System.USER_ROTATION] = 3
        Screen.setTurns(app, false)
        assertEquals(false, Screen.turns(app))
        assertEquals("upright, not as it was locked last year", 0, this[System.USER_ROTATION])
    }

    @Test fun onlyIfAllowed() {
        app.allowChangingSettings(false)
        assertFalse(Screen.allowed(app))
        app.allowChangingSettings(true)
        assertTrue(Screen.allowed(app))
    }
}
