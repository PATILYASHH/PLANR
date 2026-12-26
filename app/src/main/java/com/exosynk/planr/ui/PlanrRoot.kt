package com.exosynk.planr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmEditor
import com.exosynk.planr.alarm.AlarmScreen
import com.exosynk.planr.connect.ConectrInbox
import com.exosynk.planr.connect.SuggestionsSheet
import com.exosynk.planr.notes.NoteEditor
import com.exosynk.planr.notes.NotesScreen
import com.exosynk.planr.reminder.ReminderEditor
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.RemindersScreen
import com.exosynk.planr.routine.PlacesPage
import com.exosynk.planr.routine.RoutineEditor
import com.exosynk.planr.routine.RoutinesScreen
import com.exosynk.planr.smart.AddSheet
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodayScreen
import com.exosynk.planr.ui.components.ConfirmDialog
import com.exosynk.planr.ui.components.LocalUnsaved
import com.exosynk.planr.ui.components.PlanrNavBar
import com.exosynk.planr.ui.components.PlanrSnackbar
import com.exosynk.planr.ui.components.Segmented
import com.exosynk.planr.ui.components.Snack
import com.exosynk.planr.ui.components.TabTop
import com.exosynk.planr.ui.components.barFloats
import com.exosynk.planr.ui.components.isBehind
import com.exosynk.planr.ui.components.rememberBackdrop
import com.exosynk.planr.ui.search.SearchScreen
import com.exosynk.planr.ui.settings.AboutPage
import com.exosynk.planr.ui.settings.BackupPage
import com.exosynk.planr.ui.settings.ConnectedAppsPage
import com.exosynk.planr.ui.settings.NotificationsPage
import com.exosynk.planr.ui.settings.SettingsScreen
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.theme.moves
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * PLANR after the first run: the four tabs, the pages on top of them, and what comes up from below.
 *
 * @param asked where something outside these screens wants to go; [onThere] says it was opened.
 */
@Composable
fun PlanrRoot(asked: Destination?, onThere: () -> Unit = {}) {
    val look = PlanrTheme.look
    // By name: what is saved here may be read by a newer PLANR, which can't open this one's classes.
    var tabName by rememberSaveable { mutableStateOf(Tab.TODAY.name) }
    val tab = Tab.entries.firstOrNull { it.name == tabName } ?: Tab.TODAY
    var routines by rememberSaveable { mutableStateOf(false) }
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val day = pickedDay?.let(LocalDate::ofEpochDay)
    var adding by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val pages = rememberSaveable(saver = Pages.Saver) { Pages() }
    val kept = rememberSaveableStateHolder()

    fun change(how: Pages.() -> Unit) {
        val before = pages.all
        pages.how()
        // What was typed into a page that was left is not needed any more.
        (before - pages.all.toSet()).forEach { kept.removeState(it.visit) }
    }
    val open: (String) -> Unit = { name -> change { open(name) } }
    val leave: () -> Unit = { change { leave() } }

    LaunchedEffect(asked) {
        val to = asked ?: return@LaunchedEffect
        adding = false
        reviewing = to.suggestions
        tabName = to.tab.name
        routines = to.routines
        if (to.tab == Tab.TODAY) pickedDay = null
        change { openFromOutside(to.page) }
        onThere()
    }

    val messages = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        Snack.messages.collect { m ->
            messages.currentSnackbarData?.dismiss()
            // Launched, so that a new message can take the place of one that is still showing.
            launch {
                val length = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short
                if (messages.showSnackbar(m.text, m.action, duration = length) == SnackbarResult.ActionPerformed) m.onAction?.invoke()
            }
        }
    }

    var barHeight by remember { mutableStateOf(0.dp) }
    Box(Modifier.fillMaxSize().background(look.bg)) {
        AnimatedContent(pages.top, transitionSpec = { turn(look) }, contentKey = { it?.visit ?: 0 }, label = "page") { page ->
            if (page != null) {
                kept.SaveableStateProvider(page.visit) {
                    BackHandler(onBack = leave)
                    CompositionLocalProvider(LocalUnsaved provides { pages.mark(page, it) }) {
                        Page(page.name, open, leave, Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)))
                    }
                }
            } else {
                val pick = { to: Tab ->
                    // Today is a tab and a day: pressing it again is for the day.
                    if (to == tab && to == Tab.TODAY) pickedDay = null
                    tabName = to.name
                }
                Tabs(tab, pick, { adding = true }, { barHeight = it }) { shown, room ->
                    kept.SaveableStateProvider(shown.name) {
                        val top = @Composable { TabTop(shown.title, onSearch = { open("search") }, onSettings = { open("settings") }) }
                        when (shown) {
                            Tab.TODAY -> TodayScreen(
                                room, top, day, { pickedDay = it?.toEpochDay() }, open, onAdd = { adding = true }, onSuggestions = { reviewing = true },
                            )
                            Tab.REMINDERS -> RemindersScreen(room, top, open, onAdd = { adding = true })
                            Tab.ALARMS -> {
                                val both = @Composable {
                                    Column {
                                        top()
                                        Segmented(listOf("Alarms", "Routines"), if (routines) 1 else 0, { routines = it == 1 }, Modifier.padding(top = 8.dp))
                                    }
                                }
                                if (routines) RoutinesScreen(room, both, open) else AlarmScreen(room, both, open)
                            }
                            Tab.NOTES -> NotesScreen(room, top, open)
                        }
                    }
                }
            }
        }
        SnackbarHost(
            messages,
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(if (pages.top == null) WindowInsets(0) else WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(bottom = if (pages.top == null) barHeight else 0.dp),
        ) { PlanrSnackbar(it) }
    }

    if (adding) {
        // Only Today shows which day is picked, so only there does it count.
        AddSheet(day.takeIf { tab == Tab.TODAY }, "", { adding = false }, { Snack.show(it) }, open)
    }
    if (reviewing) SuggestionsSheet { reviewing = false }
    TakeInQuestion()
}

/** What a keyboard moves to comes to rest above the bar, which covers the last [covered] pixels of a list. */
@OptIn(ExperimentalFoundationApi::class)
private class AboveTheBar(private val covered: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
        super.calculateScrollDistance(offset, size, containerSize - covered)
}

/** The tabs with their bar, which on Glass and Noir floats over them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tabs(
    tab: Tab,
    onTab: (Tab) -> Unit,
    onAdd: () -> Unit,
    onBarHeight: (Dp) -> Unit,
    content: @Composable (Tab, PaddingValues) -> Unit,
) {
    val look = PlanrTheme.look
    val behind = rememberBackdrop()
    val density = LocalDensity.current
    val sides = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = look.text,
        contentWindowInsets = sides,
        bottomBar = {
            PlanrNavBar(
                tab, onTab, onAdd,
                Modifier.onSizeChanged { onBarHeight(with(density) { it.height.toDp() }) }.windowInsetsPadding(sides.only(WindowInsetsSides.Horizontal)),
                behind,
            )
        },
    ) { taken ->
        // Lists end below the phone's status bar, but go on behind PLANR's own bar where that floats.
        val above = taken.calculateTopPadding()
        val bar = taken.calculateBottomPadding()
        val covered = if (look.barFloats) bar else 0.dp
        val direction = LocalLayoutDirection.current
        val room = PaddingValues(
            taken.calculateStartPadding(direction), (28.dp - above).coerceAtLeast(8.dp),
            taken.calculateEndPadding(direction), covered,
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(covered, density) { AboveTheBar(with(density) { covered.toPx() }) }) {
            Crossfade(tab, Modifier.fillMaxSize().padding(top = above, bottom = bar - covered).isBehind(behind), look.moves(), label = "tab") { shown ->
                Box(Modifier.fillMaxSize().semantics { paneTitle = shown.title }) { content(shown, room) }
            }
        }
    }
}

/** A page comes in from the side it was opened towards, and goes back the same way. */
private fun AnimatedContentTransitionScope<OpenPage?>.turn(look: Look): ContentTransform {
    val deeper = (targetState?.visit ?: 0) > (initialState?.visit ?: 0)
    val way = if (deeper) SlideDirection.Start else SlideDirection.End
    return slideIntoContainer(way, look.moves()) { it / 8 } + fadeIn(look.moves()) togetherWith
        slideOutOfContainer(way, look.moves()) { it / 8 } + fadeOut(look.moves())
}

@Composable
private fun Page(name: String, open: (String) -> Unit, leave: () -> Unit, modifier: Modifier) {
    val parts = name.split(':')
    val id = parts.getOrNull(1)?.toLongOrNull() ?: 0L
    when (parts[0]) {
        "settings" -> SettingsScreen(modifier, open, leave)
        "notifications" -> NotificationsPage(modifier, leave)
        "backup" -> BackupPage(modifier, leave)
        "connected" -> ConnectedAppsPage(modifier, leave)
        "about" -> AboutPage(modifier, leave)
        "search" -> SearchScreen(modifier, open, leave)
        "alarm" -> AlarmEditor(modifier, id, leave)
        "reminder" -> ReminderEditor(modifier, id, parts.getOrNull(2)?.toLongOrNull(), { open("note:$it") }, leave)
        "note" -> NoteEditor(modifier, id, { open("reminder:0:$it") }, { open("reminder:$it") }, leave)
        "routine" -> RoutineEditor(modifier, id, leave)
        "places" -> PlacesPage(modifier, leave)
    }
}

/** Asked only when taking in a backup that CONECTR brought would replace changes made on this phone. */
@Composable
private fun TakeInQuestion() {
    val waiting by ConectrInbox.asking.collectAsState()
    val p = waiting ?: return
    val app = PlanrApp.instance
    val t = TimeText.of(LocalContext.current)
    val saved = runCatching { ReminderTime.toLocal(Instant.parse(p.backupModifiedAt).toEpochMilli()) }.getOrNull()
        ?.let { "It was saved ${t.at(it, false, LocalDateTime.now(), inSentence = true)}. " }.orEmpty()
    ConfirmDialog(
        "Newer PLANR data from ${p.deviceName}",
        saved + "This phone has changes that aren't in it; taking it in replaces them. A copy of this phone's data is kept first.",
        "Take it in",
        onConfirm = {
            app.appScope.launch { Snack.show(ConectrInbox.takeIn(app, p) ?: "Brought in PLANR data from ${p.deviceName}") }
        },
        onDismiss = { ConectrInbox.notNow(p) },
        dismiss = "Not now",
    )
}
