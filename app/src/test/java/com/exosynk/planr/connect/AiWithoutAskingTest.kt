package com.exosynk.planr.connect

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeConectr
import com.exosynk.planr.FakeSignatures
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.engine.WakeProvider
import com.exosynk.planr.notes.Note
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.routine.Action
import com.exosynk.planr.routine.DeviceCommand
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.Trigger
import com.exosynk.planr.settle
import com.exosynk.planr.ui.MainActivity
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/** What an AI app suggests: done when the person accepts it, or at once where they allowed that. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, shadows = [FakeSignatures::class])
class AiWithoutAskingTest {

    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val flags = ApplicationProvider.getApplicationContext<PlanrApp>().applicationInfo.flags

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        FakeConectr.install(app)
    }

    @After fun leave() {
        app.applicationInfo.flags = flags
        FakeSignatures.signed.clear()
        FakeConectr.remove(app)
    }

    private fun allow(vararg kinds: AiKind) = runBlocking { PlanrAi.choose(app) { copy(without = kinds.toSet()) } }
    private fun takeIn() = runBlocking { PlanrAi.takeIn(app) }
    private fun alarms() = runBlocking { app.db.alarmDao().getAll() }
    private fun reminders() = runBlocking { app.db.reminderDao().getAll() }
    private val waiting get() = PlanrAi.suggestions.value.map { it.id }
    private val messages get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.filter { it.channelId == "ai" }
    private val Notification.said get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString() + " | " + extras.getCharSequence(Notification.EXTRA_TEXT)
    private val Notification.opens get() = shadowOf(contentIntent).savedIntent.getStringExtra(MainActivity.EXTRA_OPEN)

    private fun early(id: String = "early", from: String? = "Claude") = FakeConectr.suggestion(
        id, "add_alarm", JSONObject().put("name", "Early").put("time", "06:30").put("days", JSONArray(listOf(1, 2, 3, 4, 5))), "Alarm at 06:30", from,
    )
    private val milk = FakeConectr.suggestion("milk", "add_note", JSONObject().put("title", "Milk"), "Note", "Claude")

    // ── Without asking ──────────────────────────────────────────────────

    @Test fun whatIsAllowedHappensAndIsTold() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early(), milk)
        takeIn()
        val alarm = alarms().single()
        assertEquals("Early" to 6, alarm.label to alarm.hour)
        assertEquals("the note waits for an answer", listOf("milk"), waiting)
        assertEquals(listOf("early" to "applied"), FakeConectr.answers)
        assertEquals(alarm.id, FakeConectr.results.getValue("early").getLong("alarmId"))
        val message = messages.single()
        assertEquals("Claude added an alarm | Early, 06:30, Mon to Fri", message.said)
        assertEquals("alarm:${alarm.id}", message.opens)
        assertTrue("AI apps can read it now", FakeConectr.snapshots.last()!!.contains("Early"))
    }

    @Test fun nothingIsAllowedAtFirst() {
        FakeConectr.brings(early(), milk)
        takeIn()
        assertTrue(alarms().isEmpty())
        assertEquals(listOf("early", "milk"), waiting)
        assertTrue(messages.isEmpty())
        assertTrue(FakeConectr.answers.isEmpty())
    }

    @Test fun deletingAndTheLookAlwaysAsk() {
        val id = runBlocking { app.db.reminderDao().upsert(Reminder(title = "Post")) }
        allow(*AiKind.entries.toTypedArray())
        FakeConectr.brings(
            FakeConectr.suggestion("gone", "delete_reminder", JSONObject().put("id", id)), FakeConectr.suggestion("dark", "set_look", JSONObject().put("mode", "dark")),
            FakeConectr.suggestion("all", "delete_all", JSONObject()),
        )
        takeIn()
        assertEquals(1, reminders().size)
        assertEquals(listOf("gone", "dark", "all"), waiting)
    }

    /** That is beyond this phone: whoever tricks an AI app could have it open any page there. */
    @Test fun aStepOnAComputerAlwaysAsks() {
        allow(AiKind.ROUTINES)
        val mine = runBlocking { app.db.routineDao().upsert(Routine.of("Mine", Trigger.Power(), listOf(Action.OnDevice(DeviceCommand.LOCK)))) }
        val volume = """{"type":"media_volume","percent":20}"""
        fun routine(id: String, vararg steps: String, change: Long? = null) = FakeConectr.suggestion(
            id, if (change == null) "add_routine" else "update_routine",
            JSONObject().put("id", change).put("name", id).put("conditions", JSONArray("""[{"type":"charger"}]""")).put("steps", JSONArray(steps.joinToString(prefix = "[", postfix = "]"))), id, "Claude",
        )
        FakeConectr.brings(
            routine("quiet", volume),
            routine("page", volume, """{"type":"on_computer","command":"openUrl","value":"https://a.example"}"""),
            routine("spaces", """{"type":" on_computer ","command":"lockPc"}"""),
            routine("still there", volume, """{"type":"on_computer","command":"lockPc"}""", change = mine),
        )
        takeIn()
        assertEquals(listOf("page", "spaces", "still there"), waiting)
        assertEquals(listOf("quiet" to "applied"), FakeConectr.answers)
        FakeConectr.brings(routine("gone", volume, change = mine))
        takeIn()
        assertEquals("without one it is a routine like any other", listOf("quiet" to "applied", "gone" to "applied"), FakeConectr.answers)
    }

    @Test fun oneAfterTheOther() {
        allow(AiKind.REMINDERS)
        FakeConectr.brings(
            FakeConectr.suggestion("list", "add_list", JSONObject().put("name", "Garden"), from = "Claude"),
            FakeConectr.suggestion("water", "add_reminder", JSONObject().put("title", "Water the plants").put("date", "2027-05-01").put("list", "Garden"), from = "Claude"),
        )
        takeIn()
        val list = runBlocking { app.db.reminderCategoryDao().getAll() }.single()
        assertEquals("the second one finds what the first one made", list.id, reminders().single().categoryId)
        assertEquals(setOf("Claude added a list | Garden. Colour: Blue", "Claude added a reminder | Water the plants. Saturday 1 May 2027, all day, in Garden"), messages.map { it.said }.toSet())
    }

    @Test fun whatCantBeDoneIsAnsweredAndShowsNothing() {
        allow(AiKind.REMINDERS)
        FakeConectr.brings(FakeConectr.suggestion("x", "complete_reminder", JSONObject().put("id", 99)))
        takeIn()
        assertEquals(listOf("x" to "failed"), FakeConectr.answers)
        assertEquals("That reminder isn't in PLANR any more", FakeConectr.results.getValue("x").getString("error"))
        assertTrue(waiting.isEmpty())
        assertTrue(messages.isEmpty())
    }

    @Test fun onceHoweverOftenItIsAsked() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early())
        runBlocking { List(5) { async(Dispatchers.IO) { PlanrAi.takeIn(app) } }.awaitAll() }
        // CONECTR still lists it until the answer has reached its server.
        takeIn()
        assertEquals(1, alarms().size)
        assertEquals(1, messages.size)
        assertEquals(listOf("early" to "applied"), FakeConectr.answers)
    }

    @Test fun aConectrThatSomeoneElseBuiltHasToAsk() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early())
        // As PLANR is released.
        app.applicationInfo.flags = flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
        FakeSignatures.signed[Conectr.PACKAGE] = "00".repeat(32)
        takeIn()
        assertTrue(alarms().isEmpty())
        assertEquals(listOf("early"), waiting)
        runBlocking { PlanrAi.publish(app) }
        assertEquals("AI apps are told so", 0, JSONObject(FakeConectr.snapshots.last()!!).getJSONArray("without").length())
        // The one that ExoSynk Labs signed. Its certificate can be read off CONECTR's releases on GitHub.
        FakeSignatures.signed[Conectr.PACKAGE] = "c2388a9eb1bde3ed6932cabb8f781d4c7c1b33048b58037a20724934bba859da"
        takeIn()
        assertEquals(1, alarms().size)
    }

    @Test fun withoutTheRightToNotifyItHappensAllTheSame() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        allow(AiKind.ALARMS)
        FakeConectr.brings(early())
        takeIn()
        assertEquals(1, alarms().size)
        assertTrue(messages.isEmpty())
    }

    @Test fun withoutANameItOnlySaysWhatHappened() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early(from = null))
        takeIn()
        assertEquals("Added an alarm | Early, 06:30, Mon to Fri", messages.single().said)
    }

    @Test fun nothingHappensOnceSharingIsOff() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early())
        runBlocking { PlanrAi.setOn(app, false) }
        takeIn()
        assertTrue(alarms().isEmpty())
        assertTrue(waiting.isEmpty())
    }

    /** CONECTR knocks, and PLANR looks for itself, though nobody has it open. */
    @Test fun aKnockIsEnough() {
        allow(AiKind.ALARMS)
        FakeConectr.brings(early())
        val door = Robolectric.buildContentProvider(WakeProvider::class.java).create("${app.packageName}.wake").get()
        ShadowBinder.setCallingUid(10_077)
        shadowOf(app.packageManager).setPackagesForUid(10_077, Conectr.PACKAGE)
        shadowOf(door).setCallingPackage(Conectr.PACKAGE)
        assertTrue(door.call("wake", "ai", null)!!.getBoolean("ok"))
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (messages.isNotEmpty()) return@repeat
            Thread.sleep(10)
        }
        assertEquals(1, alarms().size)
        assertEquals(1, messages.size)
    }

    // ── With an answer ──────────────────────────────────────────────────

    @Test fun acceptedOnceAndSaidInAWord() {
        FakeConectr.brings(early())
        takeIn()
        val s = PlanrAi.suggestions.value.single()
        val (first, second) = runBlocking { PlanrAi.accept(app, s) to PlanrAi.accept(app, s) }
        assertEquals("AI apps see it at once", 1, JSONObject(FakeConectr.snapshots.last()!!).getJSONArray("alarms").length())
        assertEquals("Added: Early", first.said)
        assertTrue(first.applied)
        assertEquals("That one is answered already", second.said)
        assertFalse(second.applied)
        assertEquals(1, alarms().size)
        assertTrue(waiting.isEmpty())
        assertTrue("nobody has to be told what they did themselves", messages.isEmpty())
    }

    @Test fun rejectedAndWhy() {
        FakeConectr.brings(early(), milk)
        takeIn()
        val (one, other) = PlanrAi.suggestions.value
        PlanrAi.reject(app, one)
        PlanrAi.reject(app, other, "The note needs a title")
        assertEquals(listOf("early" to "rejected", "milk" to "rejected"), FakeConectr.answers)
        assertNull("the person doesn't have to say why", FakeConectr.results["early"])
        assertEquals("The note needs a title", FakeConectr.results.getValue("milk").getString("error"))
        // CONECTR still lists them until the answers have reached its server.
        takeIn()
        assertTrue(waiting.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test fun acceptedOnConectrsNotification() {
        runBlocking { app.db.noteDao().upsert(Note(title = "Milk")) }
        FakeConectr.brings(early())
        val outcome = runBlocking { PlanrAi.acceptFromNotification(app, "early", "token") }
        assertEquals("Added: Early", outcome?.said)
        assertEquals(1, alarms().size)
        assertEquals("That one is answered already", runBlocking { PlanrAi.acceptFromNotification(app, "early", "token") }?.said)
        assertEquals("PLANR couldn't find that suggestion in CONECTR's list", runBlocking { PlanrAi.acceptFromNotification(app, "other", "token") }?.said)
        assertNull("only CONECTR gives out tokens", runBlocking { PlanrAi.acceptFromNotification(app, "early", "made up") })

        FakeConectr.brings(early("late"))
        runBlocking { PlanrAi.setOn(app, false) }
        assertEquals("Turn on Share with AI in Settings → Connected apps first", runBlocking { PlanrAi.acceptFromNotification(app, "late", "token") }?.said)
        assertEquals(1, alarms().size)
    }

    @Test fun anAlarmIsChangedAndToldSo() {
        val id = runBlocking { app.db.alarmDao().upsert(Alarm(label = "Wake up", hour = 7, daysMask = 0b0011111)) }
        allow(AiKind.ALARMS)
        FakeConectr.brings(FakeConectr.suggestion("x", "update_alarm", JSONObject().put("id", id).put("time", "06:30"), from = "Claude"))
        takeIn()
        assertEquals("Claude changed an alarm | Wake up, 07:00 became 06:30, Mon to Fri", messages.single().said)
    }
}
