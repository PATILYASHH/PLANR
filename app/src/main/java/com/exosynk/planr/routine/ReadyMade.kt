package com.exosynk.planr.routine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.exosynk.planr.connect.PlaceNews
import com.exosynk.planr.phone.Radio
import com.exosynk.planr.phone.Radios
import com.exosynk.planr.ui.theme.Glyph
import com.exosynk.planr.ui.theme.Hue

/** A routine to start from. What only the person knows, such as which car it is, is still to be chosen. */
class ReadyMade(val routine: Routine, val says: String, val icon: Glyph, val hue: Hue)

fun readyMade(c: Context): List<ReadyMade> {
    fun wifi(on: Boolean) = Action.Wifi(on, Radios.canBySelf(c, Radio.WIFI))
    val sound = Action.Ringer(RingerMode.SOUND)
    val maps = maps(c)
    return listOf(
        ReadyMade(
            Routine.of(
                "Evening at home", Trigger.Several(true, listOf(Trigger.Place("", ""), Trigger.Time(18 * 60, 23 * 60))),
                listOf(wifi(true), Action.ConnectDevice("", ""), Action.MediaVolume(40)),
            ),
            "Wi-Fi on, speaker connected", Glyph.HOME, Hue.GREEN,
        ),
        ReadyMade(
            Routine.of("Leaving home", Trigger.Place("", "", there = false), listOf(wifi(false), sound, Action.TodayBrief)),
            "Wi-Fi off, sound on, today's plan", Glyph.LEAVE, Hue.ORANGE,
        ),
        ReadyMade(
            Routine.of("In the car", Trigger.Bluetooth("", ""), listOfNotNull(sound, maps?.let(Action::OpenApp))),
            if (maps == null) "Sound on" else "Sound on and your maps open", Glyph.CAR, Hue.BLUE,
        ),
        ReadyMade(
            Routine.of("Bedtime", Trigger.Time(23 * 60, 7 * 60), listOf(Action.Dnd(true), Action.MediaVolume(20))),
            "Do Not Disturb until morning", Glyph.BEDTIME, Hue.PURPLE,
        ),
        ReadyMade(
            Routine.of("Good morning", Trigger.AlarmDismissed(), listOf(Action.Dnd(false), sound, Action.TodayBrief), undo = false),
            "Sound on and today's plan", Glyph.SUN, Hue.ORANGE,
        ),
        ReadyMade(
            Routine.of("Pack for tomorrow", Trigger.Time(20 * 60, days = 0b0011111), listOf(Action.Notify("Pack your bag")), undo = false),
            "A message in the evening", Glyph.SCHEDULE, Hue.BLUE,
        ),
    )
}

/** ExoMaps if it is there, then what the phone opens places with. */
private fun maps(c: Context): String? {
    val places = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
    val all = c.packageManager
    val chosen = all.resolveActivity(places, PackageManager.MATCH_DEFAULT_ONLY)
    val others = all.queryIntentActivities(places, PackageManager.MATCH_DEFAULT_ONLY)
    // Where several could and none is chosen, Android answers with its own question, which can't be opened.
    return (listOf(PlaceNews.EXOMAPS) + (listOfNotNull(chosen) + others).map { it.activityInfo.packageName }).firstOrNull { all.getLaunchIntentForPackage(it) != null }
}
