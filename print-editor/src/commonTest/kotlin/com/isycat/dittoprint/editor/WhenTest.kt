package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Day
import kotlin.test.Test
import kotlin.test.assertEquals

class WhenTest {
    private val now = LocalMoment(Day(2027, 1, 1), 0, 30)

    private fun seen(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 5) = LocalMoment(Day(year, month, day), hour, minute).seenFrom(now)

    @Test
    fun daysAreCountedByTheCalendar() {
        assertEquals("today 00:05", seen(2027, 1, 1, hour = 0))
        assertEquals("yesterday", seen(2026, 12, 31, hour = 23, minute = 59))
        assertEquals("30 December 2026", seen(2026, 12, 30))
        assertEquals("20 June 2027", LocalMoment(Day(2027, 6, 20), 1, 1).seenFrom(LocalMoment(Day(2028, 6, 20), 1, 1)))
        assertEquals("20 June", LocalMoment(Day(2027, 6, 20), 1, 1).seenFrom(LocalMoment(Day(2027, 8, 20), 1, 1)))
    }

    /** The clock's minutes are those of a time zone, which lies at most a day from UTC. */
    @Test
    fun aMomentIsReadInTheTimeZoneHere() {
        val noon = Day(2026, 12, 27).number * 86_400_000 + 43_200_000
        val here = localMoment(noon)
        val ahead = (here.day.number * 1440 + here.hour * 60 + here.minute) - noon / 60_000
        assertEquals(0L, ahead.mod(15L), "$here")
        assertEquals(true, ahead in -720L..840L, "$here")
    }
}
