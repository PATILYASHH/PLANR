package com.exosynk.planr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.exosynk.planr.ui.theme.ClassicLight
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The check the other screen tests lean on finds what it is there to find. */
@RunWith(RobolectricTestRunner::class)
class AccessibilityRulesTest {

    @get:Rule val phone = createEmptyComposeRule()

    @Test fun findsEachKindOfProblem() = phone.show(
        ClassicLight, content = {
            Column {
                Box(Modifier.size(48.dp).clickable {})
                Text("Tiny", Modifier.clickable {})
                Text("Far away", Modifier.offset(x = 330.dp).size(60.dp).clickable {})
                Text("Far too much to say in only a single line on this phone, however small", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Appointment", Modifier.width(40.dp))
                Text("Fine", Modifier.size(60.dp).clickable {})
            }
        },
    ) {
        val found = runCatching { phone.assertAccessible() }.exceptionOrNull()?.message.orEmpty()
        val expected = listOf(
            "without a name", "\"Tiny\" is only", "\"Far away\" reaches past the side", "however small\" is cut off", "\"Appointment\" is broken in the middle",
        )
        assertEquals(emptyList<String>(), expected.filterNot { it in found })
        assertEquals(false, "Fine" in found)
    }
}
