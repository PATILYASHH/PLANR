package com.exosynk.planr.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.exosynk.planr.connect.Conectr
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.connect.PlaceNews.Missing
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.ui.components.GivingRow
import com.exosynk.planr.ui.components.PartPage
import com.exosynk.planr.ui.components.Pic
import com.exosynk.planr.ui.components.PlanrButton
import com.exosynk.planr.ui.components.PlanrCard
import com.exosynk.planr.ui.components.RowLine
import com.exosynk.planr.ui.components.SectionHead
import com.exosynk.planr.ui.components.openSettings
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.PlanrTheme

/** CONECTR, ExoMaps and the yes in it: what a routine needs before it can start at a place or on a network. */
@Composable
fun PlacesPage(modifier: Modifier, onBack: () -> Unit) = PlacesPage(rememberPlaces(), modifier, onBack, "Done", onBack)

/** @param next what [onNext] leads to, once everything is there. */
@Composable
internal fun PlacesPage(places: KnownPlaces, modifier: Modifier, onBack: () -> Unit, next: String, onNext: () -> Unit) = PartPage("Set up places", onBack, modifier) {
    val context = LocalContext.current
    val look = PlanrTheme.look
    val missing = places.missing
    Text(
        "PLANR does not track where you are. Two other ExoSynk apps do this part, and you set them up once.",
        Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 16.dp), style = look.type.value.copy(lineHeight = 1.45.em), color = look.text,
    )
    PlanrCard(padding = PaddingValues(0.dp)) {
        val conectr = when (missing) {
            Missing.CONECTR -> null
            Missing.NEWER_CONECTR -> "Installed, but too old to tell PLANR about places."
            Missing.REFUSED -> "It doesn't recognise this PLANR, so it passes nothing on. The PLANR from ExoSynk Labs works."
            else -> INSTALLED
        }
        val get = when (missing) {
            Missing.CONECTR -> "Get CONECTR"
            Missing.NEWER_CONECTR -> "Update CONECTR"
            else -> null
        }
        Step(1, "CONECTR", "Carries the news between the apps, on your phone.", conectr == INSTALLED, conectr, get, Glyph.DOWNLOAD) { Conectr.download(context) }
        RowLine()
        Step(
            2, "ExoMaps", "Keeps your places and notices when you arrive or leave.", places.exoMaps,
            if (places.exoMaps) INSTALLED else "It isn't published yet. Once it is, an update of PLANR brings you to it.",
        )
        RowLine()
        Step(
            3, "Say yes in ExoMaps", "It asks you once whether PLANR may hear when you arrive or leave.", missing == null, if (missing == null) "You said yes" else null,
            if (missing == Missing.YES) "Open ExoMaps" else null, Glyph.OPEN_IN_NEW,
        ) { context.openSettings(PlaceNews.openExoMaps(context)) }
    }

    SectionHead("What PLANR gets to know", top = 22.dp)
    PlanrCard(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        GivingRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, lead = { Pic(Glyph.PLACE, tint = look.link) }, gap = 12.dp) {
            Column {
                Text("Arrived at Home, ${TimeText.of(context).time(18 * 60 + 12)}", style = look.type.item, color = look.text)
                Text("Only the name of the place and the time. It stays on your phone.", style = look.type.detail, color = look.muted)
            }
        }
    }
    if (missing == null) PlanrButton(next, onNext, Modifier.padding(top = 18.dp), wide = true)
}

private const val INSTALLED = "Installed"

/** @param state how far it is, in words. */
@Composable
private fun Step(
    number: Int, title: String, what: String, done: Boolean, state: String?, button: String? = null, icon: Glyph = Glyph.OPEN_IN_NEW, onPress: () -> Unit = {},
) {
    val look = PlanrTheme.look
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        GivingRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, lead = { Number(number, done) }, gap = 14.dp, atTop = true) {
            Column {
                Text(title, style = look.type.cardTitle, color = look.text)
                Text(what, Modifier.padding(top = 2.dp), style = look.type.body.copy(lineHeight = 1.4.em), color = look.muted)
                if (state != null) Text(state, Modifier.padding(top = 6.dp), style = look.type.body.copy(fontWeight = look.type.item.fontWeight), color = look.text)
            }
        }
        if (button != null) PlanrButton(button, onPress, Modifier.padding(start = 46.dp, top = 12.dp), icon = icon)
    }
}

/** A tick in place of the number, once it is done. */
@Composable
private fun Number(number: Int, done: Boolean) {
    val look = PlanrTheme.look
    val style = look.type.button
    val size = maxOf(32.dp, with(LocalDensity.current) { style.fontSize.toDp() } * 1.6f)
    Box(
        Modifier.size(size).then(if (done) Modifier.background(look.primary, CircleShape) else Modifier.border(2.dp, look.outline, CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (done) Pic(Glyph.CHECK, size = 20.dp, tint = look.onPrimary) else Text("$number", style = style, color = look.text) }
}
