package com.exosynk.planr.routine

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.hasApp
import com.exosynk.planr.phone.PairedDevices.Kind
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Routines to start from, and the picture on a routine's card. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class ReadyMadeTest {

    private val app = ApplicationProvider.getApplicationContext<PlanrApp>()

    /** Where home is and which car it is, only the person knows. */
    @Test fun whatOnlyThePersonKnowsIsStillToBeChosen() {
        val expected = mapOf(
            "Evening at home" to "Choose the place.", "Leaving home" to "Choose the place.", "In the car" to "Choose the device.",
            "Bedtime" to null, "Good morning" to null, "Pack for tomorrow" to null,
        )
        assertEquals(expected, readyMade(app).associate { it.routine.name to RoutineLogic.missing(it.routine) })
    }

    @Test fun theCarOpensTheMapsThatAreOnThePhone() {
        fun car() = readyMade(app).single { it.routine.name == "In the car" }.let { it.says to it.routine.parsedActions.drop(1) }
        assertEquals("Sound on" to emptyList<Action>(), car())
        app.hasApp("com.maps", "Maps")
        assertEquals("nothing says that it shows places", "Sound on", car().first)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            ComponentName("com.maps", "com.maps.Start"),
            IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("geo") },
        )
        assertEquals("Sound on and your maps open" to listOf(Action.OpenApp("com.maps")), car())
        app.hasApp(PlaceNews.EXOMAPS, "ExoMaps")
        assertEquals("the family's own comes first", listOf(Action.OpenApp(PlaceNews.EXOMAPS)), car().second)
    }

    @Test fun aPictureForWhatStartsIt() {
        fun picture(t: Trigger, kind: Kind? = null) = tile(t) { kind }
        val evening = Trigger.Time(18 * 60, 23 * 60)
        val car = Trigger.Bluetooth("00:11:22:33:44:02", "Car Audio")
        assertEquals(Glyph.SCHEDULE to Hue.BLUE, picture(evening))
        assertEquals("overnight", Glyph.BEDTIME to Hue.PURPLE, picture(Trigger.Time(23 * 60, 7 * 60)))
        assertEquals("all day, whatever its times say", Glyph.SCHEDULE to Hue.BLUE, picture(Trigger.Time(23 * 60, 7 * 60, allDay = true)))
        assertEquals(Glyph.SUN to Hue.ORANGE, picture(Trigger.AlarmDismissed()))
        assertEquals(Glyph.HOME to Hue.GREEN, picture(Trigger.Place("p1", "Home")))
        assertEquals(Glyph.WORK to Hue.ORANGE, picture(Trigger.Place("p2", "The office")))
        assertEquals("a word in a word is another word", Glyph.PLACE to Hue.GREEN, picture(Trigger.Place("p3", "Homestead")))
        assertEquals(Glyph.LEAVE to Hue.ORANGE, picture(Trigger.Place("p1", "Home", there = false)))
        assertEquals(Glyph.BLUETOOTH to Hue.BLUE, picture(car))
        assertEquals(Glyph.CAR to Hue.BLUE, picture(car, Kind.CAR))
        assertEquals(Glyph.HEADPHONES to Hue.PURPLE, picture(car, Kind.HEADPHONES))
        assertEquals(Glyph.SPEAKER to Hue.GREEN, picture(car, Kind.SPEAKER))
        assertEquals(Glyph.WATCH to Hue.ORANGE, picture(car, Kind.WATCH))
        assertEquals(Glyph.WIFI to Hue.PURPLE, picture(Trigger.Wifi("Office")))
        assertEquals(Glyph.CHARGING to Hue.GREEN, picture(Trigger.Power()))
        assertEquals(Glyph.ROUTINE to null, picture(Trigger.Manual))
        assertEquals("the first of several", Glyph.CAR to Hue.BLUE, picture(Trigger.Several(true, listOf(car, evening)), Kind.CAR))
        assertEquals(Glyph.ROUTINE to null, picture(Trigger.Several(true, emptyList())))
    }
}
