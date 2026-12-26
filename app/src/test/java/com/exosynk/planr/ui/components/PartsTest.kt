package com.exosynk.planr.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.exosynk.planr.ui.Tab
import com.exosynk.planr.ui.assertAccessible
import com.exosynk.planr.ui.contrast
import com.exosynk.planr.ui.forEachLook
import com.exosynk.planr.ui.picture
import com.exosynk.planr.ui.shot
import com.exosynk.planr.ui.show
import com.exosynk.planr.ui.spokenName
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue
import com.exosynk.planr.ui.theme.LOOKS
import com.exosynk.planr.ui.withButtons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** The parts every screen is made of. */
@RunWith(RobolectricTestRunner::class)
class PartsTest {

    @Test fun aSpokenNameTakesThePlaceOfTheWords() = phone.show(
        ClassicLight, content = {
            Column {
                PlanrButton("Do today", {}, name = "Do today: Post")
                ButtonPair("Reject", {}, "Accept", {}, about = "Post")
                PlanrChip("Mon", {}, selected = true, role = Role.Checkbox, name = "Monday")
            }
        },
    ) {
        val controls = phone.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.spokenName() }
        // Not "Do today: Post, Do today".
        assertEquals(listOf("Do today: Post", "Reject: Post", "Accept: Post", "Monday"), controls)
    }

    @get:Rule val phone = createEmptyComposeRule()

    private val pressed = mutableListOf<String>()

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Composable
    private fun EveryPart() = Box {
        val behind = rememberBackdrop()
        Column(Modifier.isBehind(behind).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 60.dp)) { Page() }
        PlanrNavBar(Tab.TODAY, onTab = {}, onAdd = {}, Modifier.align(Alignment.BottomCenter), behind)
    }

    @Composable
    private fun Page() {
        TabTop("Reminders", onSearch = {}, onSettings = {})
        Segmented(listOf("Alarms", "Routines"), selected = 0, onSelect = {})
        ChipRow {
            PlanrChip("All", selected = true, onClick = {})
            PlanrChip("Home", selected = false, onClick = {}, dot = Hue.BLUE)
            PlanrChip("Work", selected = false, onClick = {}, dot = Hue.ORANGE)
            PlanrChip("New list", onClick = {}, icon = Glyph.ADD)
        }
        SectionHead("Overdue", warn = true)
        PlanrCard {
            ItemRow(
                "Pay electricity bill", onClick = {}, lead = { Tick(done = false, "Pay electricity bill", onChange = {}) },
                detail = { DetailLine(Bit("Yesterday", warn = true), Bit("Home", Hue.BLUE)) },
                trailing = { PlanrButton("Do today", onClick = {}, kind = ButtonKind.TEXT) },
            )
        }
        SectionHead("Your day")
        PlanrCard {
            ItemRow("Wake up", time = "07:00", onClick = {}, lead = { HueTile(Glyph.ALARM, null) }, detail = { DetailLine(Bit("Alarm, Mon to Fri")) })
            RowLine()
            ItemRow(
                "Call Mum", time = "18:00", onClick = {}, lead = { Tick(done = true, "Call Mum", onChange = {}) },
                detail = { DetailLine(Bit("Home", Hue.BLUE)) },
                trailing = { MoreMenu("Call Mum", listOf(MenuItem("Edit", Glyph.EDIT) {})) },
            )
        }
        SectionHead("When", trailing = { PlanrSwitch("All Workdays alarms", checked = true, onChange = {}) })
        PlanrCard {
            PickRow("Date", "Tomorrow, 26 December", onClick = {})
            RowLine()
            SwitchRow("All day", checked = false, onChange = {})
            RowLine()
            SwitchRow("Phone calendar", checked = true, onChange = {}, detail = "Show its events in Today")
            RowLine()
            NavRow(Glyph.BACKUP, Hue.BLUE, "Backup & sync", "Last saved today at 08:10", onClick = {})
        }
        PlanrField("Title", "Call Mum", onValueChange = {})
        PlanrField("Details (optional)", "", onValueChange = {}, placeholder = "Anything to remember", lines = 3)
        PlanrButton("Add reminder", onClick = {}, icon = Glyph.ADD, wide = true)
        ButtonPair("Reject", {}, "Accept", {}, Glyph.CHECK)
        PlanrButton("Delete reminder", onClick = {}, kind = ButtonKind.DANGER, icon = Glyph.DELETE)
        PageTop("Backup & sync", onBack = {})
        EditorTop("New reminder", onClose = {}, onSave = {})
    }

    /** Long titles go on below, so that people with large text see what they typed; there's still only one line of it. */
    @Test fun aFieldGrowsInsteadOfHidingWhatWasTyped() {
        var title by mutableStateOf("Ask the dentist about the tooth on the left before Friday")
        phone.show(ClassicLight, text = 2f, width = 320, content = { PlanrField("Title", title, { title = it }) }) {
            phone.assertAccessible()
            phone.onNode(hasSetTextAction()).performTextReplacement("Milk\nand eggs")
            phone.waitForIdle()
            assertEquals("Milk and eggs", title)
        }
    }

    @Test fun everyPartIsNamedLargeEnoughAndNeverCutOff() = phone.forEachLook({ EveryPart() }) { look ->
        phone.assertAccessible()
        shot("parts-${look.id}")
        phone.onNodeWithText("New reminder").performScrollTo()
        shot("parts-below-${look.id}")
    }

    /** Android doesn't break a line there, so the rest of the row has to make room. */
    @Test fun aWordWithAHyphenStaysWhole() = phone.forEachLook({
        Column(Modifier.padding(horizontal = 16.dp)) {
            SwitchRow("Auto-backup", true, {}, lead = { HueTile(Glyph.FOLDER, Hue.BLUE) })
            NavRow(Glyph.FOLDER, Hue.BLUE, "Auto-backup", null, {})
            ItemRow("Auto-backup", {}, lead = { Tick(false, "Auto-backup", onChange = {}) }, trailing = { PlanrButton("Edit", {}) })
        }
    }) { phone.assertAccessible() }

    /** Or the last line touches the next row. */
    @Test fun aRowWithMuchToSayKeepsRoomAroundIt() {
        val much = "So much to say about it that this never fits on one line, not even on a wide phone"
        phone.show(ClassicLight, content = {
            Column {
                NavRow(Glyph.ALARM, Hue.ORANGE, "Page", much, {})
                SwitchRow("Switch", true, {}, detail = much)
                AllowRow("Permission", much, allowed = false, needed = true, {})
            }
        }) {
            val tops = listOf("Page", "Switch", "Permission").map { phone.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot().top }
            val ends = phone.onAllNodesWithText(much, useUnmergedTree = true).fetchSemanticsNodes().indices
                .map { phone.onAllNodesWithText(much, useUnmergedTree = true)[it].getUnclippedBoundsInRoot().bottom }
            assertTrue("above the first: ${tops[0]}", tops[0] >= 10.dp)
            for (i in 1..2) assertTrue("between $i and ${i + 1}: ${tops[i] - ends[i - 1]}", tops[i] - ends[i - 1] >= 20.dp)
        }
    }

    @Test fun aTimeStandsClearOfWhatFollowsIt() = phone.show(
        ClassicLight, content = { ItemRow("Trip taxi", {}, time = "05:15", timeWidth = timeColumn(listOf("05:15"))) },
    ) {
        fun at(text: String) = phone.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("${at("Trip taxi").left - at("05:15").right}", at("Trip taxi").left - at("05:15").right >= 12.dp)
    }

    @Test fun aSwitchRowIsOneControlWithItsNameAndState() = phone.show(
        ClassicLight, content = { SwitchRow("All day", checked = false, onChange = { pressed += "all day $it" }) },
    ) {
        phone.onAllNodesWithText("All day").assertCountEquals(1)
        phone.onNodeWithText("All day").assert(hasRole(Role.Switch)).assertIsOff().performClick()
        assertEquals(listOf("all day true"), pressed)
    }

    @Test fun aSwitchOnItsOwnSaysWhatItSwitches() = phone.show(
        ClassicLight, content = { PlanrSwitch("All Workdays alarms", checked = true, onChange = { pressed += "$it" }) },
    ) {
        phone.onNodeWithContentDescription("All Workdays alarms").assert(hasRole(Role.Switch)).assertIsOn().performClick()
        assertEquals(listOf("false"), pressed)
    }

    @Test fun aTickSaysWhatItDoes() = phone.show(
        ClassicLight, content = {
            Column {
                Tick(done = false, "Call Mum", onChange = { pressed += "mum $it" })
                Tick(done = true, "Buy milk", onChange = { pressed += "milk $it" })
            }
        },
    ) {
        phone.onNodeWithContentDescription("Mark Call Mum as done").assert(hasRole(Role.Button)).performClick()
        phone.onNodeWithContentDescription("Mark Buy milk as not done").performClick()
        assertEquals(listOf("mum true", "milk false"), pressed)
    }

    /** The tick and the button in a row stay their own controls; the rest of it is one. */
    @Test fun aRowReadsAsOneSentenceAndKeepsItsButtons() = phone.show(
        ClassicLight, content = {
            ItemRow(
                "Call Mum", time = "18:00", onClick = { pressed += "open" }, lead = { Tick(false, "Call Mum") {} },
                detail = { DetailLine(Bit("Home", Hue.BLUE)) }, trailing = { MoreMenu("Call Mum", listOf(MenuItem("Delete", Glyph.DELETE) { pressed += "delete" })) },
            )
        },
    ) {
        phone.onAllNodes(hasClickAction()).assertCountEquals(3)
        phone.onNodeWithText("Call Mum").assert(SemanticsMatcher("reads 18:00, Call Mum, Home") { n ->
            n.config[SemanticsProperties.Text].map { it.text } == listOf("18:00", "Call Mum", "Home")
        }).performClick()
        phone.onNodeWithContentDescription("More for Call Mum").performClick()
        phone.onNodeWithText("Delete").performClick()
        assertEquals(listOf("open", "delete"), pressed)
    }

    @Test fun titlesAndSectionsAreHeadings() = phone.show(
        ClassicLight, content = {
            Column {
                TabTop("Today", {}, {}); SectionHead("Overdue"); PageTop("Settings", {}); EditorTop("New alarm", {}, {})
            }
        },
    ) {
        listOf("Today", "Overdue", "Settings", "New alarm").forEach { phone.onNodeWithText(it).assert(isHeading()) }
    }

    @Test fun theBarAlwaysShowsAllFourNamesAndSaysWhichIsOpen() = phone.forEachLook(
        { PlanrNavBar(Tab.ALARMS, onTab = { pressed += it.title }, onAdd = { pressed += "add" }) },
    ) {
        pressed.clear()
        Tab.entries.forEach { phone.onNodeWithText(it.title).assertIsDisplayed().assert(hasRole(Role.Tab)) }
        phone.onNodeWithText("Alarms").assertIsSelected()
        phone.onNodeWithText("Notes").performClick()
        phone.onNodeWithContentDescription("Add to your day").performClick()
        assertEquals(listOf("Notes", "add"), pressed)
    }

    /** Where the bar floats, what is scrolled past goes on below it, as far as the phone's own buttons. */
    @Test fun thePhonesButtonsStayReadable() = LOOKS.forEach { look ->
        phone.show(look, content = {
            Box(Modifier.fillMaxSize().background(look.text)) { PlanrNavBar(Tab.TODAY, {}, {}, Modifier.align(Alignment.BottomCenter)) }
        }) {
            phone.withButtons(48)
            val screen = picture()
            val high = 48 * screen.width / 360
            val button = if (look.dark) Color.White else Color.Black
            for (y in screen.height - high until screen.height) for (x in 0 until screen.width step 40) {
                val behind = Color(screen.getPixel(x, y))
                assertTrue("a button on $behind at $x, $y", contrast(button, behind) >= 4.5f)
            }
        }
    }

    /** A sheet is a window of its own, which the phone would colour for its own theme. */
    @Test fun thePhonesBarsFollowTheLookOnASheetToo() = LOOKS.forEach { look ->
        phone.show(look, content = { PlanrSheet("Repeat", {}) { } }) {
            val window = ShadowDialog.getLatestDialog().window!!
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertEquals("the clock is dark", !look.dark, bars.isAppearanceLightStatusBars)
            assertEquals("the buttons are dark", !look.dark, bars.isAppearanceLightNavigationBars)
        }
    }

    /** This phone can't blur, so whatever is behind a sheet would be read through it. */
    @Test fun nothingShinesThroughASheet() = LOOKS.forEach { look ->
        fun sheetOver(behind: Color): List<Int> {
            lateinit var row: List<Int>
            phone.show(look, content = {
                Box(Modifier.fillMaxSize().background(behind))
                PlanrSheet("Repeat", {}) { Box(Modifier.size(200.dp).testTag("room")) }
            }) {
                val place = phone.onNodeWithTag("room").fetchSemanticsNode().boundsInWindow
                val screen = picture()
                row = (0 until 100 step 10).map { screen.getPixel(place.left.toInt() + it, screen.height - 100) }
            }
            return row
        }
        assertEquals(look.id, sheetOver(Color.White), sheetOver(Color.Black))
    }

    @Test fun choosingFromASheetReportsTheChoice() = phone.forEachLook(
        { ChoiceSheet("Repeat", listOf("Never", "Every day", "Every week"), selected = 0, onPick = { pressed += "pick $it" }, onDismiss = {}) },
    ) { look ->
        pressed.clear()
        phone.assertAccessible()
        shot("choice-${look.id}")
        phone.onNodeWithText("Repeat").assert(isHeading())
        phone.onNodeWithText("Never").assert(hasRole(Role.RadioButton)).assertIsSelected()
        phone.onNodeWithText("Every week").performClick()
        phone.waitForIdle()
        assertEquals(listOf("pick 2"), pressed)
    }

    @Test fun aQuestionNamesWhatItsButtonsDo() = phone.forEachLook(
        { ConfirmDialog("Delete this list?", "Its reminders stay, without a list.", "Delete", danger = true, onConfirm = { pressed += "delete" }, onDismiss = { pressed += "cancel" }) },
    ) { look ->
        pressed.clear()
        phone.assertAccessible()
        shot("confirm-${look.id}")
        phone.onNodeWithText("Delete").performClick()
        phone.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("delete", "cancel"), pressed)
    }
}
