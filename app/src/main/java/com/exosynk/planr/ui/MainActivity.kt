package com.exosynk.planr.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.remember
import com.exosynk.planr.ui.components.Snack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.lifecycleScope
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.alarm.AlarmEditor
import com.exosynk.planr.alarm.AlarmScreen
import com.exosynk.planr.engine.OffGridManager
import com.exosynk.planr.notes.NoteEditor
import com.exosynk.planr.notes.NotesScreen
import com.exosynk.planr.reminder.ReminderEditor
import com.exosynk.planr.reminder.RemindersScreen
import com.exosynk.planr.routine.RoutineEditor
import com.exosynk.planr.routine.RoutinesScreen
import com.exosynk.planr.ui.habit.HABIT_FOCUS
import com.exosynk.planr.ui.habit.HABIT_OFFGRID
import com.exosynk.planr.ui.habit.HabitModule
import com.exosynk.planr.today.TodayNav
import com.exosynk.planr.today.TodayScreen
import com.exosynk.planr.ui.screens.AboutScreen
import com.exosynk.planr.ui.screens.SearchScreen
import com.exosynk.planr.ui.screens.InsightsScreen
import com.exosynk.planr.ui.screens.SettingsScreen
import com.exosynk.planr.ui.theme.PlanrTheme
import com.exosynk.planr.ui.widget.PlanrWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

const val MODULE_TODAY = 0
const val MODULE_HABIT = 1
const val MODULE_ALARM = 2
const val MODULE_REMINDERS = 3
const val MODULE_NOTES = 4

private data class Module(val label: String, val icon: ImageVector)

private val modules = listOf(
    Module("Today", Icons.Outlined.CalendarMonth),
    Module("Habit", Icons.Outlined.SelfImprovement),
    Module("Alarm", Icons.Outlined.Alarm),
    Module("Reminders", Icons.Outlined.TaskAlt),
    Module("Notes", Icons.AutoMirrored.Outlined.StickyNote2),
)

/**
 * One app, five modules. Editors and Settings/Insights are full-screen "pages" on
 * top of the module tabs, addressed by a short string (e.g. "alarm:12", "reminder:0:5").
 */
class MainActivity : ComponentActivity() {

    private val openRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            openRequest.value = intent?.getStringExtra(EXTRA_OPEN)
            handleAiIntent(intent)
        }
        setContent {
            PlanrTheme {
                // Status/nav bar icons follow PLANR's own theme, not just the system's.
                val dark = com.exosynk.planr.ui.theme.planrIsDark()
                LaunchedEffect(dark) {
                    val t = android.graphics.Color.TRANSPARENT
                    val style = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                var onboarding by rememberSaveable { mutableStateOf(com.exosynk.planr.ui.onboarding.Onboarding.shouldShow(this@MainActivity)) }
                if (onboarding) {
                    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                        com.exosynk.planr.ui.onboarding.OnboardingScreen(Modifier.padding(padding)) { onboarding = false }
                    }
                    return@PlanrTheme
                }
                var module by rememberSaveable { mutableIntStateOf(MODULE_TODAY) }
                var habitTab by rememberSaveable { mutableIntStateOf(0) }
                var page by rememberSaveable { mutableStateOf<String?>(null) }

                // A backup from another phone, through CONECTR, when this phone has
                // changes of its own (otherwise it's taken in without asking).
                val waiting by com.exosynk.planr.connect.ConectrInbox.asking.collectAsState()
                waiting?.let { p -> TakeInDialog(p) }

                val request by openRequest.collectAsState()
                LaunchedEffect(request) {
                    when (request) {
                        null -> return@LaunchedEffect
                        OPEN_ALARM -> module = MODULE_ALARM
                        OPEN_REMINDERS -> module = MODULE_REMINDERS
                        OPEN_NOTES -> module = MODULE_NOTES
                        OPEN_HABIT -> module = MODULE_HABIT
                        OPEN_TODAY -> module = MODULE_TODAY
                        OPEN_OFFGRID -> { module = MODULE_HABIT; habitTab = HABIT_OFFGRID }
                        OPEN_FOCUS -> { module = MODULE_HABIT; habitTab = HABIT_FOCUS }
                    }
                    page = when (request) {
                        OPEN_ROUTINES -> PAGE_ROUTINES
                        OPEN_NEW_REMINDER -> "reminder:0"
                        OPEN_NEW_ALARM -> "alarm:0"
                        OPEN_NEW_NOTE -> "note:0"
                        OPEN_SEARCH -> PAGE_SEARCH
                        OPEN_AI -> "$PAGE_SETTINGS:CONNECTED"
                        else -> null
                    }
                    openRequest.value = null
                }

                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    Snack.messages.collect { msg ->
                        snackbar.currentSnackbarData?.dismiss()
                        // Launch so a new message can replace one that is still showing.
                        launch {
                            val result = snackbar.showSnackbar(msg.text, msg.action, duration = SnackbarDuration.Short)
                            if (result == SnackbarResult.ActionPerformed) msg.onAction?.invoke()
                        }
                    }
                }
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = {
                        if (page == null) {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                modules.forEachIndexed { i, t ->
                                    NavigationBarItem(
                                        selected = module == i,
                                        onClick = { module = i },
                                        icon = { Icon(t.icon, contentDescription = t.label) },
                                        label = { Text(t.label, maxLines = 1) },
                                        alwaysShowLabel = false,
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    val m = Modifier.padding(padding)
                    val back = { page = null }
                    // Fade between screens. The destination string is what each side renders,
                    // so the outgoing screen stays intact while it fades out.
                    AnimatedContent(
                        targetState = page ?: "module:$module",
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "screen",
                    ) { dest ->
                    val parts = dest.split(':')
                    val id = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                    val shownModule = if (parts.first() == "module") id.toInt() else -1
                    when (parts.firstOrNull()) {
                        PAGE_SETTINGS -> SettingsScreen(
                            m, onBack = back, onOpenAbout = { page = PAGE_ABOUT },
                            initialPage = parts.getOrNull(1),
                        )
                        PAGE_ABOUT -> AboutScreen(m, onBack = back)
                        PAGE_SEARCH -> SearchScreen(
                            m, onBack = back,
                            openAlarm = { page = "alarm:$it" },
                            openReminder = { page = "reminder:$it" },
                            openNote = { page = "note:$it" },
                            openRoutine = { page = "routine:$it" },
                        )
                        PAGE_INSIGHTS -> InsightsScreen(m, onBack = back)
                        "alarm" -> AlarmEditor(m, id, onDone = back)
                        "reminder" -> ReminderEditor(
                            m, id,
                            fromNoteId = parts.getOrNull(2)?.toLongOrNull(),
                            onOpenNote = { page = "note:$it" },
                            onDone = back,
                        )
                        "note" -> NoteEditor(
                            m, id,
                            onRemind = { noteId -> page = "reminder:0:$noteId" },
                            onOpenReminder = { page = "reminder:$it" },
                            onDone = back,
                        )
                        "routine" -> RoutineEditor(m, id, onDone = { page = PAGE_ROUTINES })
                        PAGE_ROUTINES -> RoutinesScreen(m, onEdit = { page = "routine:$it" }, onBack = back)
                        else -> when (shownModule) {
                            MODULE_TODAY -> TodayScreen(
                                m,
                                TodayNav(
                                    newAlarm = { page = "alarm:0" },
                                    newReminder = { page = "reminder:0" },
                                    newNote = { page = "note:0" },
                                    openAlarm = { page = "alarm:$it" },
                                    openReminder = { page = "reminder:$it" },
                                    openNote = { page = "note:$it" },
                                    focus = { module = MODULE_HABIT; habitTab = HABIT_FOCUS },
                                    offGrid = { module = MODULE_HABIT; habitTab = HABIT_OFFGRID },
                                    routines = { page = PAGE_ROUTINES },
                                    habit = { module = MODULE_HABIT; habitTab = 0 },
                                    settings = { page = PAGE_SETTINGS },
                                    about = { page = PAGE_ABOUT },
                                    search = { page = PAGE_SEARCH },
                                ),
                            )
                            MODULE_HABIT -> HabitModule(
                                m,
                                tab = habitTab,
                                onTab = { habitTab = it },
                                onOpenInsights = { page = PAGE_INSIGHTS },
                                onOpenSettings = { page = PAGE_SETTINGS },
                                onOpenAbout = { page = PAGE_ABOUT },
                            )
                            MODULE_ALARM -> AlarmScreen(m, onEdit = { page = "alarm:$it" })
                            MODULE_REMINDERS -> RemindersScreen(m, onEdit = { page = "reminder:$it" })
                            else -> NotesScreen(m, onOpen = { page = "note:$it" })
                        }
                    }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { openRequest.value = it }
        handleAiIntent(intent)
    }

    /**
     * CONECTR opened PLANR from an AI suggestion's notification: Accept applies
     * it here (see [com.exosynk.planr.connect.PlanrAi.acceptFromNotification]);
     * a plain tap shows the suggestions in Settings → Connected apps.
     */
    private fun handleAiIntent(intent: android.content.Intent?) {
        intent ?: return
        val ai = com.exosynk.planr.connect.PlanrAi
        val id = intent.getStringExtra(ai.EXTRA_ACCEPT)
        val token = intent.getStringExtra(ai.EXTRA_TOKEN)
        val open = intent.getBooleanExtra(ai.EXTRA_OPEN, false)
        intent.removeExtra(ai.EXTRA_ACCEPT)
        intent.removeExtra(ai.EXTRA_TOKEN)
        intent.removeExtra(ai.EXTRA_OPEN)
        if (id != null && token != null) {
            PlanrApp.instance.appScope.launch {
                val outcome = runCatching { ai.acceptFromNotification(applicationContext, id, token) }
                    .getOrElse { e -> com.exosynk.planr.connect.PlanrAi.AcceptOutcome("Couldn't accept it: ${e.message ?: e.javaClass.simpleName}", false) }
                outcome?.let { com.exosynk.planr.ui.components.Snack.show(it.message) }
                // Anything short of applied: show the suggestions, where it can be answered by hand.
                if (outcome?.applied != true) openRequest.value = OPEN_AI
            }
        } else if (open) {
            openRequest.value = OPEN_AI
        }
    }

    override fun onResume() {
        super.onResume()
        // Main UI must never be usable during Off-Grid.
        lifecycleScope.launch {
            OffGridManager.completeIfExpired()
            if (PlanrApp.instance.offGrid.isLocked()) OffGridManager.showLock(this@MainActivity)
        }
        PlanrWidget.refresh(this)
        PlanrApp.instance.appScope.launch { runCatching { com.exosynk.planr.data.AutoBackup.runIfDue(applicationContext) } }
        PlanrApp.instance.appScope.launch {
            runCatching { com.exosynk.planr.connect.ConectrInbox.check(applicationContext) }
                .getOrNull()?.let { com.exosynk.planr.ui.components.Snack.show("Brought in PLANR data from ${it.deviceName}") }
        }
        PlanrApp.instance.appScope.launch { runCatching { com.exosynk.planr.connect.PlanrAi.onOpen(applicationContext) } }
        if (PlanrApp.instance.settings.current.xpencDues) {
            com.exosynk.planr.connect.XpencDues.watch(applicationContext)
            PlanrApp.instance.appScope.launch { runCatching { com.exosynk.planr.connect.XpencDues.sync(applicationContext) } }
        }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_HABIT = "habit"
        const val OPEN_TODAY = "today"
        const val OPEN_NEW_REMINDER = "new-reminder"
        const val OPEN_NEW_ALARM = "new-alarm"
        const val OPEN_NEW_NOTE = "new-note"
        const val OPEN_SEARCH = "search"
        const val OPEN_OFFGRID = "offgrid"
        const val OPEN_FOCUS = "focus"
        const val OPEN_ALARM = "alarm"
        const val OPEN_REMINDERS = "reminders"
        const val OPEN_NOTES = "notes"
        const val OPEN_ROUTINES = "routines"
        const val OPEN_AI = "ai-suggestions"

        private const val PAGE_SETTINGS = "settings"
        private const val PAGE_INSIGHTS = "insights"
        private const val PAGE_ROUTINES = "routines"
        private const val PAGE_ABOUT = "about"
        private const val PAGE_SEARCH = "search"
    }
}

/** Asked only when taking the waiting backup in would replace changes made on this phone. */
@Composable
private fun TakeInDialog(p: com.exosynk.planr.connect.ConectrInbox.Pending) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val inbox = com.exosynk.planr.connect.ConectrInbox
    val saved = runCatching {
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date.from(java.time.Instant.parse(p.backupModifiedAt)))
    }.getOrNull()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { inbox.notNow(p) },
        title = { Text("Newer PLANR data from ${p.deviceName}") },
        text = {
            Text(
                (if (saved != null) "Saved $saved. " else "") +
                    "This phone has changes that aren't in it; taking it in replaces them. " +
                    "A copy of this phone's data is kept first.",
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                PlanrApp.instance.appScope.launch {
                    val error = inbox.takeIn(context.applicationContext, p)
                    com.exosynk.planr.ui.components.Snack.show(error ?: "Brought in PLANR data from ${p.deviceName}")
                }
            }) { Text("Take it in") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { inbox.notNow(p) }) { Text("Not now") }
        },
    )
}
