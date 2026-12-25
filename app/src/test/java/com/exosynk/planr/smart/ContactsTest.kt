package com.exosynk.planr.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactsTest {

    private fun people(vararg names: String) = names.mapIndexed { i, n -> ContactMatch(n, "98$i", "Mobile") }
    private fun clear(typed: String, vararg names: String) = Contacts.clearMatch(people(*names), typed)?.name

    @Test fun linksOnlyWhoTheNameCanOnlyMean() {
        assertEquals("Parth Patil", clear("parth", "Parth Patil"))
        assertEquals("Parth Patil", clear("Parth", "Parth Patil", "Parthiv Shah"))
        assertEquals("Dr. Shah", clear("shah", "Dr. Shah"))
        assertEquals("Rahul Kumar Sharma", clear("rahul sharma", "Rahul Kumar Sharma", "Rahul Verma"))
    }

    @Test fun asksWhenItCouldBeSomeoneElse() {
        assertNull(clear("parth", "Parth Patil", "Parth Shah"))
        assertNull("Mumtaz isn't Mum", clear("mum", "Mumtaz Khan"))
        assertNull("one person, two numbers", clear("parth", "Parth Patil", "Parth Patil"))
        assertNull(clear("parth"))
    }
}
