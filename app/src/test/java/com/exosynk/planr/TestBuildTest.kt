package com.exosynk.planr

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** The debug build is a separate app: trying it can't replace the real PLANR or touch its data. */
@RunWith(RobolectricTestRunner::class)
class TestBuildTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun installsBesideTheRealApp() {
        assertEquals("com.exosynk.planr.debug", context.packageName)
        assertEquals("PLANR Test", context.getString(R.string.app_name))
    }

    /** About shows it, and a bug report from the test version names it. */
    @Test
    fun saysWhichVersionItIs() {
        val version = File("../VERSION").readText().trim()
        val (major, minor, patch) = version.split('.').map { it.toInt() }
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals(version, installed.versionName)
        assertEquals(major * 10_000L + minor * 100 + patch, installed.longVersionCode)
    }

    @Test
    fun itsWindowsNeverJoinTheRealApps() {
        val activities = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty()
        assertTrue(activities.isNotEmpty())
        activities.forEach {
            val affinity = it.taskAffinity ?: return@forEach
            assertTrue("${it.name} would open in $affinity", affinity.startsWith("com.exosynk.planr.debug"))
        }
    }
}
