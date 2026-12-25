package com.exosynk.planr.ui.theme

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TypeTest {

    private val measurer = TextMeasurer(createFontFamilyResolver(RuntimeEnvironment.getApplication()), Density(3f), LayoutDirection.Ltr)

    private fun width(style: TextStyle, weight: Int) =
        measurer.measure("Do today", style.copy(fontSize = 40.sp, fontWeight = FontWeight(weight))).size.width

    /** Noir's titles and words are different fonts that use the same weights, one straight after the other. */
    @Test fun everyWeightOfEveryFontIsDrawnInThatWeight() {
        for (weight in listOf(600, 700, 800)) {
            width(NoirType.section, weight)
            val words = width(NoirType.item, weight)
            val lighter = width(NoirType.item, 400)
            assertTrue("Manrope $weight is $words wide, no more than 400 with $lighter", words > lighter)
        }
        val inter = listOf(400, 500, 650, 700).map { width(GlassType.item, it) }
        assertTrue("Inter: $inter", inter == inter.distinct().sorted())
    }
}
