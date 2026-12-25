package com.leumas.launcher.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.leumas.launcher.data.live.Fixture
import com.leumas.launcher.data.live.GameState
import java.util.Date

fun Context.clockTime(at: Long): String = DateFormat.getTimeFormat(this).format(Date(at))
fun Context.untilTime(at: Long): String = "until ${clockTime(at)}"

fun Context.day(at: Long): String = when {
    DateUtils.isToday(at) -> "Today"
    DateUtils.isToday(at - DateUtils.DAY_IN_MILLIS) -> "Tomorrow"
    DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> DateFormat.format("EEE d MMM", at).toString()
}

fun Context.gameTime(game: Fixture): String = when (game.state) {
    GameState.LIVE -> "Live now"
    GameState.FINISHED -> "Finished  ·  ${day(game.start)}"
    GameState.UPCOMING -> "${day(game.start)}, ${clockTime(game.start)}"
}

fun lastOpened(at: Long, now: Long): String = when {
    at <= 0 -> "Not opened yet"
    now - at < 60_000 -> "Opened just now"
    else -> "Opened " + DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}
