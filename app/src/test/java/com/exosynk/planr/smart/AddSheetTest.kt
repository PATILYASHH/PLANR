package com.exosynk.planr.smart

import android.Manifest
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.settle
import com.exosynk.planr.ui.assertAccessible
import com.exosynk.planr.ui.forEachLook
import com.exosynk.planr.ui.shot
import com.exosynk.planr.ui.show
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.waitTill
import com.exosynk.planr.ui.waitTillShown
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboCursor
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AddSheetTest {

    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private var said: String? = null
    private var opened: String? = null
    private var gone = 0

    @Before fun ready() {
        app.settle()
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun sheet(day: LocalDate? = null, text: String = "", check: () -> Unit) = phone.show(
        ClassicLight,
        content = { AddSheet(day, text, onDismiss = { gone++ }, onAdded = { said = it }, onOpen = { opened = it }) },
        check = check,
    )

    private fun type(text: String) {
        phone.onNode(hasSetTextAction() and hasText("What do you want to plan?")).performTextReplacement(text)
        phone.waitForIdle()
    }

    private fun press(text: String) {
        phone.onNodeWithText(text).performScrollTo().performClick()
        phone.waitForIdle()
    }

    @Test fun readableAndReachableInEveryLook() = phone.forEachLook({
        AddSheet(null, "Call Mum tomorrow at 6pm", {}, {}, {})
    }) { look ->
        phone.onNodeWithText("Reminder, tomorrow at 18:00").assertExists()
        phone.assertAccessible()
        shot("Add-${look.id}")
    }

    @Test fun addsWhatWasUnderstoodOnce() = sheet {
        type("Call Mum tomorrow at 6pm")
        phone.onNodeWithText("Reminder, tomorrow at 18:00").assertExists()
        phone.mainClock.autoAdvance = false
        phone.onNodeWithText("Add reminder").performClick().performClick()
        phone.mainClock.autoAdvance = true
        phone.waitTill { said != null && gone > 0 }
        assertEquals("Added: Call Mum, tomorrow at 18:00", said)
        assertEquals(listOf("Call Mum"), runBlocking { app.db.reminderDao().getAll() }.map { it.title })
        assertEquals(1, gone)
        assertNull(opened)
    }

    @Test fun anAlarmWithoutATimeCantBeAdded() = sheet {
        type("wake me up")
        phone.onNodeWithText("Alarm. Add a time, like \"at 6:30\"").assertExists()
        phone.onNodeWithText("Add alarm").assertIsNotEnabled()
        type("wake me up at 6:30")
        press("Add alarm")
        phone.waitTill { said != null }
        assertTrue(said, said!!.startsWith("Alarm in "))
        assertEquals(6 to 30, runBlocking { app.db.alarmDao().getAll() }.single().let { it.hour to it.minute })
    }

    @Test fun whatWasTypedGoesAlongIntoAForm() = sheet {
        type("gym at 7pm")
        press("Alarm")
        phone.waitTill { opened != null }
        assertEquals("alarm:0", opened)
        assertEquals("Gym", Drafts.alarm?.label)
        assertEquals(19, Drafts.alarm?.hour)
        Drafts.alarm = null
    }

    @Test fun saysWhichDayItIsFor() = sheet(LocalDate.now().plusDays(1)) {
        phone.onNodeWithText("For tomorrow, unless you name another day.").assertExists()
        type("Dentist at 4pm")
        phone.onNodeWithText("Reminder, tomorrow at 16:00").assertExists()
    }

    // ── Contacts ────────────────────────────────────────────────────────

    private fun contacts(typed: String, vararg people: Pair<String, String>) {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val found = RoboCursor().apply {
            setColumnNames(listOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL))
            setResults(people.map { (name, number) -> arrayOf<Any?>(name, number, Phone.TYPE_MOBILE, null) }.toTypedArray())
        }
        shadowOf(app.contentResolver).setCursor(Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(typed)), found)
    }

    @Test fun linksTheContactThatFits() {
        contacts("Parth", "Parth Patil" to "98765 43210")
        sheet {
            type("call Parth at 9pm")
            phone.waitTillShown("Call Parth Patil")
            press("Message")
            press("Add reminder")
            phone.waitTill { said != null }
            val contact = runBlocking { app.db.reminderDao().getAll() }.single().contact!!
            assertEquals("Parth Patil", contact.name)
            assertEquals("98765 43210", contact.number)
            assertEquals("MESSAGE", contact.action.name)
        }
    }

    /** "Pa" fits Pallavi, "Parth" doesn't: whoever fitted the first letters must not stay linked. */
    @Test fun aLongerNameIsLookedUpAgain() {
        contacts("Pallavi", "Pallavi Rao" to "111")
        contacts("Parth", "Parth Patil" to "222", "Parth Shah" to "333")
        sheet {
            type("call Pallavi at 9pm")
            phone.waitTillShown("Call Pallavi Rao")
            type("call Parth at 9pm")
            phone.waitTillShown("Parth Shah")
            phone.onNodeWithText("Call Pallavi Rao").assertDoesNotExist()
            press("Parth Shah")
            phone.onNodeWithText("Call Parth Shah").assertExists()
            phone.onNodeWithContentDescription("Remove Parth Shah").performClick()
            phone.onNodeWithText("Parth Patil").assertExists()
        }
    }

    @Test fun contactsAreReadableAndReachableInEveryLook() {
        phone.forEachLook({
            remember { contacts("Parth", "Parth Patil" to "98765 43210", "Parth Shah" to "91234 56789") }
            AddSheet(null, "call Parth at 9pm", {}, {}, {})
        }) { look ->
            phone.waitTillShown("Parth Shah")
            phone.assertAccessible()
            phone.onNodeWithText("Parth Shah").performScrollTo().performClick()
            phone.waitForIdle()
            phone.assertAccessible()
            shot("Contact-${look.id}")
        }
    }

    @Test fun saysWhyItWantsContacts() = phone.forEachLook({ AddSheet(null, "call Parth at 9pm", {}, {}, {}) }) {
        phone.onNodeWithText("Allow contacts").assertExists()
        phone.assertAccessible()
    }
}
