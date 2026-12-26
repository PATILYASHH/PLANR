package com.exosynk.planr.ui.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Build
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.R
import com.exosynk.planr.smart.ShareActivity
import com.exosynk.planr.time.TimeText
import com.exosynk.planr.today.TodayData
import com.exosynk.planr.ui.MainActivity
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.lookFor
import java.time.LocalDateTime
import kotlin.math.ceil
import kotlin.math.roundToInt

// The widgets themselves. All sizes are in dp, those of text too: see [grown].

/** Around what a widget says, as in the layouts. */
private const val SIDE = 16
private const val END = 12

/** What's next, when, and how much is left. */
internal fun nextUpWidget(context: Context, d: TodayData, now: LocalDateTime, width: Int, height: Int): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_planr)
    val next = nextUp(d, now, TimeText.of(context))
    val letters = Letters(context)
    val room = width - 2 * SIDE

    /** Everything at [scale], with a title of [title]: does it fit without a word being cut? */
    fun fits(scale: Float, title: Float): Boolean {
        val small = SMALL * scale
        return letters.fits(next.label, small, room, 1, bold = true) && letters.fits(next.detail, small, room, 2) && letters.fits(next.title, title, room, 3, bold = true) &&
            letters.high(next.label, small, room, 1, bold = true) + letters.high(next.title, title, room, 3, bold = true) + letters.high(next.detail, small, room, 2) + 4 <= height - 2 * END
    }
    val sizes = context.scales().firstNotNullOfOrNull { scale -> listOf(20f, 18f, 16f, 14f).firstOrNull { fits(scale, it * scale) }?.let { scale to it * scale } }
    // A title that is too long for the widget ends in "…".
    val (scale, title) = sizes ?: (1f to 14f)
    views.write(R.id.next_label, next.label, SMALL * scale)
    views.write(R.id.next_title, next.title, title)
    views.write(R.id.next_detail, next.detail, SMALL * scale)
    views.setInt(R.id.next_title, "setMaxLines", if (sizes == null) 2 else 3)
    views.setInt(R.id.next_detail, "setMaxLines", if (sizes == null) 1 else 2)

    val pen = Pen(context, views)
    pen.card()
    pen.ink(R.id.next_label) { if (next.label == OVERDUE) it.danger else it.link }
    pen.ink(R.id.next_title) { it.text }
    pen.ink(R.id.next_detail) { it.muted }
    views.setOnClickPendingIntent(R.id.widget_root, open(context, MainActivity.OPEN_TODAY, 0))
    return views
}

/** The date, the next alarm, and as much of the day as there is room for. */
internal fun todayWidget(context: Context, d: TodayData, now: LocalDateTime, width: Int, height: Int): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_today)
    val t = TimeText.of(context)
    val letters = Letters(context)
    val room = width - 2 * SIDE
    val beside = room - 48 - 8 // of the + button
    val date = t.wholeDate(now.toLocalDate(), now.toLocalDate())
    val rows = todayRows(d, now, t)
    val more = { left: Int -> "$left more" }

    fun header(scale: Float) = (letters.high(date, DATE * scale, beside, 1, bold = true) + 2 + maxOf(16f, letters.high("0", SMALL * scale, beside, 1))).coerceAtLeast(48f)

    /** How many rows there is room for at [scale]. What is left over is counted below them. */
    fun shown(scale: Float): Int {
        var room = height - 2 * END - header(scale)
        val last = GAP + letters.high(more(rows.size), SMALL * scale, width, 1)
        rows.forEachIndexed { i, row ->
            room -= GAP + maxOf(letters.high(row.title, ROW * scale, width, 1), letters.high(row.time, SMALL * scale, width, 1))
            if (room < if (i == rows.lastIndex) 0f else last) return i
        }
        return rows.size
    }
    val scale = context.scales().firstOrNull { letters.fits(date, DATE * it, beside, 1, bold = true) && shown(it) >= minOf(rows.size, 2) } ?: 1f
    val count = shown(scale)

    val pen = Pen(context, views)
    pen.card()
    views.write(R.id.today_date, date, DATE * scale)
    pen.ink(R.id.today_date) { it.text }
    views.write(R.id.today_alarm, d.nextAlarm?.let { (alarm, at) -> listOf(t.at(at, false, now), alarm.label).filter { it.isNotBlank() }.joinToString(", ") } ?: alarmLine(d, now, t), SMALL * scale)
    views.setContentDescription(R.id.today_alarm, alarmLine(d, now, t))
    pen.ink(R.id.today_alarm) { it.muted }
    pen.fill(R.id.today_alarm_icon) { it.muted }
    pen.fill(R.id.today_add_fill) { it.accent }
    pen.fill(R.id.today_add_icon) { it.onAccent }

    views.removeAllViews(R.id.today_rows)
    val times = context.px(rows.take(count).maxOfOrNull { letters.wide(it.time, SMALL * scale) } ?: 0f)
    rows.take(count).forEach { row ->
        val line = RemoteViews(context.packageName, R.layout.widget_today_row)
        val ink = Pen(context, line)
        line.write(R.id.row_time, row.time, SMALL * scale)
        line.setInt(R.id.row_time, "setMinWidth", times)
        line.write(R.id.row_title, row.title, ROW * scale)
        ink.ink(R.id.row_time) { if (row.time == OVERDUE) it.danger else it.muted }
        ink.ink(R.id.row_title) { it.text }
        views.addView(R.id.today_rows, line)
    }
    views.write(R.id.today_more, if (rows.isEmpty()) "Nothing left today" else more(rows.size - count), SMALL * scale)
    views.setViewVisibility(R.id.today_more, if (rows.isEmpty() || count < rows.size) View.VISIBLE else View.GONE)
    pen.ink(R.id.today_more) { it.muted }
    views.setOnClickPendingIntent(R.id.widget_root, open(context, MainActivity.OPEN_TODAY, 40))
    views.setOnClickPendingIntent(R.id.today_add, add(context, 41))
    return views
}

/** A new reminder, alarm or note. */
internal fun quickAddWidget(context: Context, width: Int, height: Int): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_quick_add)
    val letters = Letters(context)
    val words = listOf(R.string.widget_reminder, R.string.widget_alarm, R.string.widget_note).map(context::getString)
    val each = (width - 4 * 8) / 3 - 2 * 4
    val scale = context.scales().firstOrNull { scale -> words.all { letters.fits(it, SMALL * scale, each, 1) } && 24 + 2 + letters.high(words[0], SMALL * scale, each, 1) <= height - 2 * 8 } ?: 1f
    val pen = Pen(context, views)
    pen.card()
    for (fill in intArrayOf(R.id.add_reminder_fill, R.id.add_alarm_fill, R.id.add_note_fill)) pen.fill(fill) { it.track }
    for (icon in intArrayOf(R.id.add_reminder_icon, R.id.add_alarm_icon, R.id.add_note_icon)) pen.fill(icon) { it.text }
    for ((i, text) in intArrayOf(R.id.add_reminder_text, R.id.add_alarm_text, R.id.add_note_text).withIndex()) {
        views.write(text, words[i], SMALL * scale)
        pen.ink(text) { it.text }
    }
    views.setOnClickPendingIntent(R.id.add_reminder, add(context, 50))
    views.setOnClickPendingIntent(R.id.add_alarm, open(context, MainActivity.OPEN_NEW_ALARM, 51))
    views.setOnClickPendingIntent(R.id.add_note, open(context, MainActivity.OPEN_NEW_NOTE, 52))
    return views
}

private fun open(context: Context, what: String, code: Int): PendingIntent = PendingIntent.getActivity(
    context, code,
    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

private fun add(context: Context, code: Int): PendingIntent = PendingIntent.getActivity(
    context, code, Intent(context, ShareActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

// ── Text ────────────────────────────────────────────────────────────────

private const val SMALL = 13f
private const val ROW = 15f
private const val DATE = 16f

/** Between the rows. */
private const val GAP = 8f

/**
 * How much larger than usual text can be, the phone's own setting first. A widget can't be scrolled, so
 * text grows only as far as the widget has room; made larger, it has more.
 */
private fun Context.scales(): List<Float> {
    val wish = resources.configuration.fontScale
    return if (wish <= 1f) listOf(wish) else generateSequence(wish) { it - .05f }.takeWhile { it > 1f }.toList() + 1f
}

private fun RemoteViews.write(@IdRes id: Int, text: String, size: Float) {
    setTextViewText(id, text)
    setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, size)
}

private fun Context.px(dp: Float): Int = ceil(dp * resources.displayMetrics.density).toInt()

/** Measures text in the phone's own font. Android lets widgets have no other, so PLANR's fonts stay out of them. */
private class Letters(context: Context) {
    /** Pixels in a dp. Called density, it would be mixed up with the paint's own. */
    private val dp = context.resources.displayMetrics.density
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG)

    private fun paint(size: Float, bold: Boolean) = paint.apply {
        textSize = size * dp
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    fun wide(text: String, size: Float, bold: Boolean = false): Float = paint(size, bold).measureText(text) / dp

    private fun lines(text: String, size: Float, width: Int, lines: Int, bold: Boolean) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint(size, bold), (width * dp).toInt()).setIncludePad(false).setUseLineSpacingFromFallbacks(true)
            .setMaxLines(lines).build()

    fun high(text: String, size: Float, width: Int, lines: Int, bold: Boolean = false): Float = lines(text, size, width, lines, bold).height / dp

    /** Whether all of it can be read in so many [lines], with no word broken. */
    fun fits(text: String, size: Float, width: Int, lines: Int, bold: Boolean = false): Boolean =
        text.split(' ').all { wide(it, size, bold) <= width } && lines(text, size, width, Int.MAX_VALUE, bold).lineCount <= lines
}

// ── Colours ─────────────────────────────────────────────────────────────

/**
 * Gives a widget the colours of the chosen look. The home screen draws it, so the phone's own light and
 * dark have to be left to it: from Android 12 on it gets both colours. Android 11 gets the one that is
 * right at the moment, and the other when PLANR next writes the widget.
 */
private class Pen(context: Context, private val views: RemoteViews) {
    private val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val byDay: Look
    private val byNight: Look

    init {
        val chosen = PlanrApp.instance.settings.current
        byDay = lookFor(chosen.themeStyle, chosen.themeMode, systemDark = false)
        byNight = lookFor(chosen.themeStyle, chosen.themeMode, systemDark = true)
    }

    private fun set(@IdRes id: Int, method: String, of: (Look) -> Color) {
        val day = of(byDay).copy(alpha = 1f).toArgb()
        val dark = of(byNight).copy(alpha = 1f).toArgb()
        if (Build.VERSION.SDK_INT >= 31) views.setColorInt(id, method, day, dark) else views.setInt(id, method, if (night) dark else day)
    }

    fun ink(@IdRes id: Int, of: (Look) -> Color) = set(id, "setTextColor", of)

    /** For a picture of one colour. How much shines through it is the same by day and by night. */
    fun fill(@IdRes id: Int, of: (Look) -> Color) {
        set(id, "setColorFilter", of)
        views.setInt(id, "setImageAlpha", (of(byDay).alpha * 255).roundToInt())
    }

    /** What everything lies on. Glass takes its denser sheet: a wallpaper can be anything. */
    fun card() {
        views.setImageViewResource(R.id.widget_edge, if (byDay.noir) R.drawable.widget_edge_noir else R.drawable.widget_edge)
        fill(R.id.widget_fill) { if (it.glass) it.sheet else it.card }
        fill(R.id.widget_edge) { if (it.glass) it.sheetEdge else it.cardEdge }
    }
}
