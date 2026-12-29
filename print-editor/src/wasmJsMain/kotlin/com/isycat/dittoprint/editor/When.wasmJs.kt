package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Day

/** How many minutes the clock here is ahead of UTC at a moment. */
private fun minutesAhead(millis: Double): Int = js("-new Date(millis).getTimezoneOffset()")

internal actual fun localMoment(millis: Long): LocalMoment {
    val minutes = millis.floorDiv(60_000L) + minutesAhead(millis.toDouble())
    val ofDay = minutes.mod(1440)
    return LocalMoment(Day.of(minutes.floorDiv(1440L)), ofDay / 60, ofDay % 60)
}
