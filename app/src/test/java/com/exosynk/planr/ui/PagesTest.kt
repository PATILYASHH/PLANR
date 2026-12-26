package com.exosynk.planr.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {

    private val pages = Pages()
    private fun open() = pages.all.map { it.name }

    @Test fun leavingAPageShowsTheOneItWasOpenedFrom() {
        pages.open("search")
        pages.open("reminder:5")
        assertEquals("reminder:5", pages.top?.name)
        pages.leave()
        assertEquals("search", pages.top?.name)
        pages.leave()
        assertNull(pages.top)
    }

    @Test fun aPageThatIsAlreadyOpenIsNotOpenedTwice() {
        pages.open("note:3")
        pages.open("reminder:5")
        pages.open("note:3")
        assertEquals(listOf("note:3"), open())
    }

    @Test fun everyNewFormIsAFreshOne() {
        pages.open("reminder:0")
        val first = pages.top
        pages.open("reminder:0")
        assertEquals(2, pages.all.size)
        assertNotEquals(first, pages.top)
        pages.leave()
        pages.leave()
        pages.open("reminder:0")
        assertNotEquals(first, pages.top)
    }

    private fun openHalfFilled(name: String) {
        pages.open(name)
        pages.mark(pages.top!!, true)
    }

    @Test fun aFormThatIsHalfFilledStaysUnderneathWhatAWidgetOpens() {
        pages.open("settings")
        openHalfFilled("reminder:0")
        pages.openFromOutside("note:0")
        assertEquals(listOf("reminder:0", "note:0"), open())
        // Forms with nothing in them don't pile up.
        pages.openFromOutside("alarm:0")
        assertEquals(listOf("reminder:0", "alarm:0"), open())
    }

    @Test fun aFormThatIsHalfFilledStaysOnTopOfTheTabThatANotificationOpens() {
        openHalfFilled("reminder:5")
        pages.open("search")
        pages.openFromOutside(null)
        assertEquals(listOf("reminder:5"), open())
        pages.mark(pages.top!!, false)
        pages.openFromOutside(null)
        assertTrue(open().isEmpty())
    }

    @Test fun aHalfFilledFormStaysOpenWhenThePageUnderItIsOpenedAgain() {
        pages.open("note:3")
        openHalfFilled("reminder:5")
        pages.open("note:3")
        assertEquals(listOf("note:3", "reminder:5", "note:3"), open())
    }

    @Test fun openPagesSurviveTheScreenBeingRebuilt() {
        pages.open("search")
        pages.open("reminder:0")
        val again = Pages.restore(pages.save())
        assertEquals(pages.all, again.all)
        again.open("note:0")
        assertTrue(again.all.map { it.visit }.toSet().size == 3)
    }

    @Test fun whatIsHalfFilledIsStillKnownAfterThat() {
        pages.open("alarm:5")
        openHalfFilled("reminder:0:5")
        val again = Pages.restore(pages.save())
        assertEquals(pages.all, again.all)
        again.openFromOutside(null)
        assertEquals(listOf("reminder:0:5"), again.all.map { it.name })
    }

    @Test fun theOtherPagesSurviveItToo() {
        val names = listOf("settings", "notifications", "backup", "connected", "about", "search", "places")
        names.forEach { pages.open(it) }
        assertEquals(names, Pages.restore(pages.save()).all.map { it.name })
    }

    /** What an older PLANR saved can be handed to this one right after an update. */
    @Test fun whatAnotherVersionSavedIsNotTrusted() {
        assertTrue(Pages.restore("alarm:5").all.isEmpty())
        assertTrue(Pages.restore(arrayListOf("settings:CONNECTED", 7, null, "x habit")).all.isEmpty())
        assertEquals(listOf("alarm:5"), Pages.restore(arrayListOf("3 alarm:5", "4 habit")).all.map { it.name })
    }
}
