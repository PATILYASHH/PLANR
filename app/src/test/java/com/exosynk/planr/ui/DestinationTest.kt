package com.exosynk.planr.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationTest {

    @Test fun shortcutsOpenWhatTheySay() {
        assertEquals(Destination(page = "reminder:0"), destinationFor("new-reminder"))
        assertEquals(Destination(page = "alarm:0"), destinationFor("new-alarm"))
        assertEquals(Destination(page = "note:0"), destinationFor("new-note"))
        assertEquals(Destination(page = "search"), destinationFor("search"))
        assertEquals(Destination(Tab.REMINDERS), destinationFor("reminders"))
        assertEquals(Destination(Tab.ALARMS), destinationFor("alarm"))
        assertEquals(Destination(Tab.NOTES), destinationFor("notes"))
        assertEquals(Destination(Tab.ALARMS, routines = true), destinationFor("routines"))
        assertEquals(Destination(Tab.ALARMS, page = "routine:0", routines = true), destinationFor("new-routine"))
        assertEquals(Destination(Tab.TODAY, suggestions = true), destinationFor("ai-suggestions"))
    }

    /** What an AI app changed opens when its notification is tapped, over the list it is in. */
    @Test fun oneThingOpensToo() {
        assertEquals(Destination(Tab.ALARMS, page = "alarm:3"), destinationFor("alarm:3"))
        assertEquals(Destination(Tab.REMINDERS, page = "reminder:5"), destinationFor("reminder:5"))
        assertEquals(Destination(Tab.ALARMS, page = "routine:2", routines = true), destinationFor("routine:2"))
        assertEquals(Destination(Tab.NOTES, page = "note:7"), destinationFor("note:7"))
    }

    /** Widgets and tiles that are already on a home screen keep asking for what they always did. */
    @Test fun shortcutsToWhatIsGoneOpenToday() {
        for (open in listOf("habit", "focus", "offgrid", "today", "anything", "habit:3", "alarm:", "alarm:x", ":", "", null)) {
            assertEquals("$open", Destination(Tab.TODAY), destinationFor(open))
        }
    }
}
