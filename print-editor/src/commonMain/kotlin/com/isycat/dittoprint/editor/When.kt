package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Day

/** A moment as the clock where the person is shows it. */
internal data class LocalMoment(val day: Day, val hour: Int, val minute: Int)

/** The moment [millis], in milliseconds since 1970, in this computer's time zone. */
internal expect fun localMoment(millis: Long): LocalMoment

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** When this was, seen from [now]: "today 14:20", "yesterday", "20 December", and with the year where that is another. */
internal fun LocalMoment.seenFrom(now: LocalMoment): String = when (now.day.number - day.number) {
    0L -> "today ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    1L -> "yesterday"
    else -> "${day.day} ${MONTHS[day.month - 1]}" + if (day.year == now.day.year) "" else " ${day.year}"
}
