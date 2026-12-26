package com.exosynk.planr.ui

import android.Manifest
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.Answers
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.FakeSignatures
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.connect.AiChoices
import com.exosynk.planr.connect.AiKind
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlanrAi
import com.exosynk.planr.forgetMessages
import com.exosynk.planr.notes.Note
import com.exosynk.planr.settle
import com.exosynk.planr.ui.settings.AiAppsPage
import com.exosynk.planr.ui.theme.ClassicLight
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Settings, Connected apps, AI apps: what they may change, and what they can see. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSignatures::class])
class AiAppsPageTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val flags = ApplicationProvider.getApplicationContext<PlanrApp>().applicationInfo.flags
    private val main = "Let AI apps use PLANR"
    private val names = "Names of places, networks and devices"

    @Before fun ready() {
        app.settle()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        forgetMessages()
    }

    @After fun leave() {
        app.applicationInfo.flags = flags
        FakeConectr.remove(app)
        forgetMessages()
    }

    @Composable private fun Screen(answers: Answers = Answers { null }) =
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides answers) { AiAppsPage(Modifier.padding(top = 28.dp), {}) }

    private fun screen(answers: Answers = Answers { null }, check: () -> Unit) = phone.show(ClassicLight, height = ALL_OF_IT, content = { Screen(answers) }, check = check)
    private fun press(vararg names: String) = names.forEach { phone.press(it) }
    private val choices get() = PlanrAi.choices(app)
    private val shared get() = JSONObject(FakeConectr.snapshots.last()!!)
    private fun hasRow(row: String) = assertTrue(phone.spoken().toString(), row in phone.spoken())
    private val cake = FakeConectr.suggestion("cake", "add_reminder", JSONObject().put("title", "Buy a cake").put("date", "2099-01-05"))

    // ── Looking ─────────────────────────────────────────────────────────

    @Test fun readableAndReachableInEveryLook() {
        FakeConectr.install(app, cake)
        runBlocking { PlanrAi.choose(app) { copy(without = setOf(AiKind.ALARMS)) } }
        phone.forEachLook({ Screen() }, ALL_OF_IT) { phone.assertAccessible() }
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        phone.forEachLook({ Screen() }, ALL_OF_IT) { phone.assertAccessible() }
    }

    @Test fun drawnInEveryLook() {
        FakeConectr.install(app)
        phone.forEachLook({ Screen() }) { look ->
            phone.assertAccessible()
            shot("AiApps-${look.id}")
        }
    }

    // ── The switch ──────────────────────────────────────────────────────

    @Test fun nothingIsSharedUntilItIsTurnedOnAndNothingAfterItIsTurnedOff() {
        runBlocking { app.db.noteDao().upsert(Note(title = "Milk")) }
        FakeConectr.installApp(app)
        screen {
            phone.find(main).assertIsOff()
            phone.find("Nothing is shared while this is off. You can set what they may change and see before you turn it on.")
            press("Reminders and notes")
            phone.waitTill { !choices.reminders }
            assertTrue("choosing alone shares nothing", FakeConectr.snapshots.isEmpty())

            press(main)
            phone.waitTill { FakeConectr.snapshots.isNotEmpty() }
            phone.find(main).assertIsOn()
            assertEquals("what was turned off before never left the phone", 0, shared.getJSONArray("notes").length())
            press(main)
            phone.waitTill { FakeConectr.snapshots.last() == null }
        }
    }

    @Test fun withoutConectrItSaysSo() = screen {
        phone.find("Not installed on this phone")
        phone.find(main).assertIsNotEnabled()
        phone.find("Alarms").assertIsNotEnabled()
        phone.find(names).assertIsNotEnabled()
        press("Get CONECTR")
        assertEquals(Uri.parse(Conectr.RELEASES), shadowOf(app).nextStartedActivity.data)
    }

    /** What was turned on can be turned off, also once CONECTR has gone. */
    @Test fun canAlwaysBeTurnedOff() {
        runBlocking { PlanrAi.setOn(app, true) }
        screen {
            phone.find(main).assertIsEnabled()
            press(main)
            phone.waitTill { !PlanrAi.isOn(app) }
        }
    }

    // ── What they may change ────────────────────────────────────────────

    @Test fun eachKindAsksFirstUntilItIsAllowed() {
        FakeConectr.install(app)
        screen {
            assertEquals(listOf("Reminders", "Alarms", "Routines", "Notes").map { "$it, Ask me first" }, phone.spoken().filter { it.endsWith("Ask me first") })
            press("Alarms")
            hasRow("Ask me first, You accept or reject each suggestion")
            press("Without asking")
            phone.waitTill { "Alarms, Without asking" in phone.spoken() }
            assertEquals(setOf(AiKind.ALARMS), choices.without)
            phone.waitTill { shared.getJSONArray("without").let { "add_alarm" in it.toString() && "add_reminder" !in it.toString() && "delete_alarm" !in it.toString() } }

            press("Alarms", "Ask me first")
            phone.waitTill { "Alarms, Ask me first" in phone.spoken() }
            assertEquals(emptySet<AiKind>(), choices.without)
        }
    }

    /** It reaches beyond this phone, so it is said where the choice is made. */
    @Test fun aStepOnAComputerStillAsks() {
        FakeConectr.install(app)
        screen {
            press("Routines")
            hasRow("Without asking, It happens by itself, and a notification tells you. Deleting still asks, and so does a step on your computer.")
            press("Ask me first", "Notes")
            hasRow("Without asking, It happens by itself, and a notification tells you. Deleting still asks.")
        }
    }

    @Test fun theChoiceStays() {
        FakeConectr.install(app)
        screen {
            press("Notes", "Without asking")
            phone.waitTill { "Notes, Without asking" in phone.spoken() }
        }
        PlanrAi.forget()
        assertEquals(setOf(AiKind.NOTES), choices.without)
    }

    /** Nobody would learn of it. */
    @Test fun withoutNotificationsItAsksForThem() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        FakeConectr.install(app)
        val answers = Answers { shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS); true }
        screen(answers) {
            assertTrue("not as long as everything asks first", phone.gone("Allow: Notifications"))
            press("Alarms", "Without asking")
            phone.waitTillShown("They tell you what was changed without asking.")
            press("Allow: Notifications")
            phone.waitTill { phone.gone("Allow: Notifications") }
        }
    }

    @Test fun aConectrFromElsewhereAlwaysAsks() {
        FakeConectr.install(app)
        runBlocking { PlanrAi.choose(app) { copy(without = setOf(AiKind.ALARMS)) } }
        // As PLANR is released. This CONECTR isn't signed by ExoSynk Labs.
        app.applicationInfo.flags = flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        screen {
            phone.find("This CONECTR isn't the one from ExoSynk Labs, so PLANR always asks you first.")
            assertEquals(4, phone.spoken().count { it.endsWith("Ask me first") })
            phone.find("Alarms").assertIsNotEnabled()
        }
    }

    // ── What they can see ───────────────────────────────────────────────

    @Test fun whatTheySeeChangesAtOnce() {
        runBlocking {
            app.db.noteDao().upsert(Note(title = "Milk"))
            app.db.alarmDao().upsert(Alarm(label = "Wake up"))
        }
        FakeConectr.install(app)
        screen {
            phone.find("Alarms and routines").assertIsOn()
            hasRow("$names, NFC tags too, so they can use them in a routine")
            phone.find(names).assertIsOff()
            assertEquals(listOf(1, 1), listOf("notes", "alarms").map { shared.getJSONArray(it).length() })
            press("Alarms and routines")
            phone.waitTill { !shared.has("alarms") }
            press("Reminders and notes")
            phone.waitTill { shared.getJSONArray("notes").length() == 0 }
            press(names)
            phone.waitTill { shared.getJSONObject("sees").getBoolean("names") }
            assertEquals(AiChoices(reminders = false, alarms = false, names = true), choices)
        }
    }

    @Test fun twoTapsInARowBothCount() {
        FakeConectr.install(app)
        screen {
            val both = listOf("Alarms and routines", names).map { phone.find(it).fetchSemanticsNode().config[SemanticsActions.OnClick].action!! }
            phone.runOnUiThread { both.forEach { it() } }
            phone.waitTill { !choices.alarms && choices.names }
        }
    }

    // ── What waits ──────────────────────────────────────────────────────

    @Test fun suggestionsAreReviewedHere() {
        FakeConectr.install(app)
        screen {
            assertTrue("nothing waits", phone.gone("Review AI suggestions"))
            FakeConectr.brings(cake)
            runBlocking { PlanrAi.takeIn(app) }
            phone.waitTillShown("1 suggestion is waiting")
            press("Review AI suggestions")
            phone.waitTillShown("Buy a cake")
            press("Accept: Buy a cake")
            phone.waitTill { runBlocking { app.db.reminderDao().getAll() }.map { it.title } == listOf("Buy a cake") }
            // The sheet goes by itself after the last one, a moment later.
            phone.waitTill { phone.gone("AI suggestions") && phone.gone("Review AI suggestions") }
        }
    }
}
