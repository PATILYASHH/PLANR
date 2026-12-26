package com.exosynk.planr.ui

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.R
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.data.ThemeMode
import com.exosynk.planr.data.ThemeStyle
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderTime
import com.exosynk.planr.reminder.Reminders
import com.exosynk.planr.settle
import com.exosynk.planr.smart.ShareActivity
import com.exosynk.planr.today.TodayData
import com.exosynk.planr.today.planDay
import com.exosynk.planr.ui.theme.ClassicDark
import com.exosynk.planr.ui.theme.ClassicLight
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.lookFor
import com.exosynk.planr.ui.widget.PlanrWidget
import com.exosynk.planr.ui.widget.QuickAddWidget
import com.exosynk.planr.ui.widget.TodayWidget
import com.exosynk.planr.ui.widget.nextUpWidget
import com.exosynk.planr.ui.widget.quickAddWidget
import com.exosynk.planr.ui.widget.todayWidget
import com.exosynk.planr.use24Hours
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** PLANR's widgets, drawn by the phone's home screen, which knows nothing of PLANR's themes. As sharp as a phone is: a dp is no pixel there. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class, qualifiers = "xxhdpi")
class WidgetTest {

    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()
    private val now = LocalDateTime.of(2026, 12, 25, 9, 41) // a Friday

    @Before fun ready() {
        app.settle()
        app.use24Hours(true)
    }

    @After fun leave() = RuntimeEnvironment.setFontScale(1f)

    // ── A day ───────────────────────────────────────────────────────────

    private fun due(title: String, at: LocalDateTime, allDay: Boolean = false) =
        Reminder(id = title.hashCode().toLong(), title = title, dueAt = ReminderTime.toMillis(at), allDay = allDay)

    private val busy = listOf(
        due("Pay the electricity bill", now.minusDays(2)), due("Buy milk", now.toLocalDate().atStartOfDay(), allDay = true),
        due("Physiotherapy", now.withHour(11).withMinute(30)), due("Pick up the parcel", now.withHour(15).withMinute(0)),
        due("Call Mum", now.withHour(18).withMinute(0)), due("Water the plants", now.withHour(19).withMinute(0)),
        due("Write to Sam", now.withHour(20).withMinute(0)), due("Read", now.withHour(21).withMinute(0)),
    )

    private fun day(reminders: List<Reminder>) =
        TodayData(planDay(now.toLocalDate(), now, reminders, emptyList(), emptyList(), emptyList(), emptyList()), Alarm(label = "Gym") to now.plusDays(3).withHour(7).withMinute(0), emptyList())

    // ── The home screen ─────────────────────────────────────────────────

    /** [views] on the home screen, [width] by [height] dp large. */
    private fun shown(views: RemoteViews, width: Int, height: Int): View {
        val home = FrameLayout(app)
        val scale = app.resources.displayMetrics.density
        val widget = views.apply(app, home)
        home.addView(widget)
        home.measure(makeMeasureSpec((width * scale).toInt(), EXACTLY), makeMeasureSpec((height * scale).toInt(), EXACTLY))
        home.layout(0, 0, home.measuredWidth, home.measuredHeight)
        return home
    }

    private fun View.all(): List<View> = if (visibility != View.VISIBLE) emptyList() else listOf(this) + ((this as? ViewGroup)?.children?.toList().orEmpty().flatMap { it.all() })
    private fun View.texts(): List<TextView> = all().filterIsInstance<TextView>().filter { it.text.isNotEmpty() }
    private fun View.says(): List<String> = texts().map { (it.contentDescription ?: it.text).toString() }
    private fun View.buttons(): List<View> = all().filter { it.hasOnClickListeners() }
    private fun View.button(name: String): View = buttons().single { it.contentDescription == name }

    /** Its place on the home screen. */
    private fun View.place(): android.graphics.Rect = android.graphics.Rect(0, 0, width, height).also { (rootView as ViewGroup).offsetDescendantRectToMyCoords(this, it) }

    private fun View.drawnOn(wallpaper: Color): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.eraseColor(wallpaper.toArgb()); draw(Canvas(it)) }

    /** However wide the times are, the names begin under each other. */
    @Test fun whatTheDayHoldsLinesUp() = listOf(true, false).forEach { clock24 ->
        app.use24Hours(clock24)
        val home = shown(todayWidget(app, day(busy), now, 340, 320), 340, 320)
        val rows = home.all().filter { it.id == R.id.row_title }.map { it.place().left }
        assertTrue("$rows", rows.size > 4 && rows.distinct().size == 1)
    }

    // ── What they say ───────────────────────────────────────────────────

    @Test fun theSmallOneSaysWhatIsNext() {
        assertEquals(listOf("Next, 11:30", "Physiotherapy", "6 more today, 1 overdue"), shown(nextUpWidget(app, day(busy), now, 180, 110), 180, 110).says())
        assertEquals(listOf("Today", "Nothing left", "Next alarm Monday at 07:00"), shown(nextUpWidget(app, day(emptyList()), now, 180, 110), 180, 110).says())
    }

    @Test fun theTodayWidgetShowsAsMuchAsFits() {
        val all = listOf("Friday 25 December", "Next alarm Monday at 07:00, Gym") + listOf(
            "Overdue", "Pay the electricity bill", "All day", "Buy milk", "11:30", "Physiotherapy", "15:00", "Pick up the parcel",
            "18:00", "Call Mum", "19:00", "Water the plants", "20:00", "Write to Sam", "21:00", "Read",
        )
        val large = shown(todayWidget(app, day(busy), now, 250, 400), 250, 400)
        assertEquals("there is room for everything", all, large.says())
        assertTrue("an alarm clock stands for “Next alarm”", large.texts().any { "${it.text}" == "Monday at 07:00, Gym" })
        for (height in listOf(110, 180, 250)) {
            val says = shown(todayWidget(app, day(busy), now, 250, height), 250, height).says()
            val rows = (says.size - 3) / 2
            assertEquals("$height dp high", all.take(2 + 2 * rows) + "${8 - rows} more", says)
        }
        assertEquals(listOf("Friday 25 December", "Next alarm Monday at 07:00, Gym", "Nothing left today"), shown(todayWidget(app, day(emptyList()), now, 250, 180), 250, 180).says())
    }

    @Test fun noneSpeaksOfWhatIsGone() {
        val words = listOf(shown(nextUpWidget(app, day(busy), now, 180, 110), 180, 110), shown(todayWidget(app, day(busy), now, 250, 180), 250, 180), shown(quickAddWidget(app, 250, 70), 250, 70))
            .flatMap { w -> w.says() + w.all().mapNotNull { it.contentDescription?.toString() } } +
            AppWidgetManager.getInstance(app).getInstalledProvidersForPackage(app.packageName, null).map { "${it.loadDescription(app)}" }
        assertEquals(emptyList<String>(), words.filter { Regex("focus|screen.?time|off.?grid|streak|habit", RegexOption.IGNORE_CASE).containsMatchIn(it) })
    }

    // ── What they do ────────────────────────────────────────────────────

    @Test fun buttonsOpenWhatTheySay() {
        fun opened(view: View): Pair<String?, String?> {
            view.performClick()
            return shadowOf(app).nextStartedActivity.let { it.component?.className to it.getStringExtra(MainActivity.EXTRA_OPEN) }
        }
        val main = MainActivity::class.java.name
        val add = ShareActivity::class.java.name to null
        with(shown(quickAddWidget(app, 250, 70), 250, 70)) {
            assertEquals(listOf("New reminder", "New alarm", "New note"), buttons().map { it.contentDescription })
            assertEquals(add, opened(button("New reminder")))
            assertEquals(main to MainActivity.OPEN_NEW_ALARM, opened(button("New alarm")))
            assertEquals(main to MainActivity.OPEN_NEW_NOTE, opened(button("New note")))
        }
        with(shown(todayWidget(app, day(busy), now, 250, 180), 250, 180)) {
            assertEquals(add, opened(button("Add to your day")))
            assertEquals(main to MainActivity.OPEN_TODAY, opened(buttons().first { it.contentDescription == null }))
        }
        assertEquals(main to MainActivity.OPEN_TODAY, opened(shown(nextUpWidget(app, day(busy), now, 180, 110), 180, 110).buttons().single()))
    }

    // ── Staying right ───────────────────────────────────────────────────

    private val home get() = shadowOf(AppWidgetManager.getInstance(app))
    private fun place(widget: Class<out AppWidgetProvider>, layout: Int): Int = home.createWidget(widget, layout)

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!done()) {
            assertTrue("$what didn't happen", System.currentTimeMillis() < until)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    /** When Android wakes the widgets by itself. */
    private fun planned() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { shadowOf(it.operation).savedIntent.component?.className == PlanrWidget::class.java.name }

    @Test fun aPlacedWidgetIsFilledInAndKeptRight() {
        val id = runBlocking { app.db.reminderDao().upsert(Reminder(title = "Buy milk", dueAt = ReminderTime.toMillis(LocalDate.now().atStartOfDay()), allDay = true)) }
        val small = place(PlanrWidget::class.java, R.layout.widget_planr)
        val today = place(TodayWidget::class.java, R.layout.widget_today)
        val add = place(QuickAddWidget::class.java, R.layout.widget_quick_add)
        waitFor("filling in") { "Buy milk" in home.getViewFor(small).says() && "Buy milk" in home.getViewFor(today).says() && home.getViewFor(add).buttons().size == 3 }

        runBlocking { Reminders.complete(app, id) }
        PlanrWidget.refresh(app)
        waitFor("taking it off") { "Nothing left" in home.getViewFor(small).says() && "Nothing left today" in home.getViewFor(today).says() }
    }

    @Test fun theyAreWrittenAgainWhenTheDayMovesOn() {
        PlanrWidget.refresh(app)
        app.settle()
        assertEquals("nothing to write, nothing to wake up for", 0, planned().size)
        place(PlanrWidget::class.java, R.layout.widget_planr)
        waitFor("planning") { planned().isNotEmpty() }
        val next = planned().single()
        assertEquals("a widget doesn't wake a sleeping phone", AlarmManager.RTC, next.type)
        assertEquals(LocalDate.now().plusDays(1).atStartOfDay(), ReminderTime.toLocal(next.triggerAtMs))

        val soon = LocalDateTime.now().plusHours(1).withNano(0)
        if (soon.toLocalDate() == LocalDate.now()) {
            runBlocking { app.db.reminderDao().upsert(Reminder(title = "Call Mum", dueAt = ReminderTime.toMillis(soon))) }
            PlanrWidget().onReceive(app, shadowOf(next.operation).savedIntent)
            waitFor("planning again") { planned().singleOrNull()?.let { ReminderTime.toLocal(it.triggerAtMs) } == soon }
        }
    }

    // ── Themes ──────────────────────────────────────────────────────────

    /** Every style and mode by day and by night, at ordinary and at double text size. */
    private fun everywhere(check: (Look, String) -> Unit) {
        for (night in listOf(false, true)) for (text in listOf(1f, 2f)) {
            RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
            RuntimeEnvironment.setFontScale(text)
            for (style in ThemeStyle.entries) for (mode in ThemeMode.entries) {
                app.settings.edit { it.copy(themeStyle = style, themeMode = mode) }
                check(lookFor(style, mode, night), "$style $mode by ${if (night) "night" else "day"}, text size $text")
            }
        }
    }

    private fun each(): List<View> =
        listOf(shown(nextUpWidget(app, day(busy), now, 180, 110), 180, 110), shown(todayWidget(app, day(busy), now, 250, 180), 250, 180), shown(quickAddWidget(app, 250, 70), 250, 70))

    @Test fun readableAndReachableInEveryTheme() = everywhere { look, where ->
        val scale = app.resources.displayMetrics.density
        each().forEach { widget ->
            val onWhite = widget.drawnOn(Color.White)
            val onBlack = widget.drawnOn(Color.Black)
            widget.texts().forEach { t ->
                val what = "$where: “${t.text}”"
                val place = t.place()
                assertTrue("$what is inside the widget", android.graphics.Rect(0, 0, widget.width, widget.height).contains(place))
                assertTrue("$what is cut", t.layout.height <= t.height - t.compoundPaddingTop - t.compoundPaddingBottom && t.layout.getEllipsisCount(t.layout.lineCount - 1) == 0)
                for (picture in listOf(onWhite, onBlack)) {
                    val behind = Color(picture.getPixel(place.left, place.top))
                    assertTrue("$what on $behind", contrast(Color(t.currentTextColor), behind) >= 4.5f)
                }
            }
            widget.all().filterIsInstance<ImageView>().filter { it.width in 1..(30 * scale).toInt() }.forEach { icon ->
                val place = icon.place()
                for (picture in listOf(onWhite, onBlack)) {
                    val behind = Color(picture.getPixel(place.left, place.top))
                    val ink = (place.left until place.right).maxOf { x -> (place.top until place.bottom).maxOf { y -> contrast(Color(picture.getPixel(x, y)), behind) } }
                    assertTrue("$where: an icon on $behind has only $ink", ink >= 3f)
                }
            }
            widget.buttons().forEach { b ->
                assertTrue("$where: ${b.contentDescription} is ${b.width / scale} by ${b.height / scale} dp", b.width >= 48 * scale && b.height >= 48 * scale)
                assertTrue("$where: a button has a name", b !is Button || b.contentDescription.isNotEmpty())
            }
            val card = (if (look.glass) look.sheet else look.card).compositeOver(Color.Black)
            assertTrue("$where: the look's own colour", contrast(card, Color(onBlack.getPixel(widget.width / 2, (6 * scale).toInt()))) < 1.05f)
        }
    }

    /** Before PLANR has filled a widget in, and in the list of widgets, it has the colours of the files. */
    @Test fun theFirstMomentIsClassic() {
        fun of(@ColorRes id: Int) = Color(app.getColor(id))
        for (look in listOf(ClassicLight, ClassicDark)) {
            RuntimeEnvironment.setQualifiers(if (look.dark) "+night" else "+notnight")
            assertEquals(
                listOf(look.bg, look.card, look.cardEdge, look.text, look.muted, look.link, look.track, look.accent),
                listOf(of(R.color.planr_bg), of(R.color.widget_card), of(R.color.widget_edge), of(R.color.widget_text), of(R.color.widget_muted), of(R.color.widget_link), of(R.color.widget_track), of(R.color.widget_accent)),
            )
        }
    }

    @Test fun drawnInEveryTheme() {
        val folder = File(System.getenv("PLANR_SHOTS") ?: return)
        everywhere { look, _ ->
            val large = app.resources.configuration.fontScale > 1f
            listOf("Next", "Today", "Add").zip(each()).forEach { (name, widget) ->
                File(folder, "Widget$name-${look.id}${if (large) "-large" else ""}.png").outputStream().use { widget.drawnOn(Color(0xFF5B7C99)).compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }
}
