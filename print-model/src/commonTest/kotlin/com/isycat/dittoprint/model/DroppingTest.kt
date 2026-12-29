package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DroppingTest {
    @Test
    fun aPictureIsPlacedAt300DpiAndInsideItsRoom() {
        val room = Size(100.mm, 200.mm)
        assertEquals(25.4, placedSize(300, 600, room).width.mm, 1e-9)
        val large = placedSize(3000, 3000, room)
        assertEquals(100.0, large.width.mm, 1e-9)
        assertEquals(100.0, large.height.mm, 1e-9)
    }

    @Test
    fun picturesStandInRowsFromTheFirstWhichIsAtThePointer() {
        val size = Size(40.mm, 30.mm)
        val frames = placedFrames(listOf(size, Size(40.mm, 50.mm), size, size), Point(50.mm, 50.mm), 125.mm)
        assertEquals(listOf(30.0 to 35.0, 75.0 to 35.0, 30.0 to 90.0, 75.0 to 90.0), frames.map { it.x.mm to it.y.mm })
    }

    @Test
    fun aPictureTooWideForTheRowStaysWhereThePointerIs() {
        val frames = placedFrames(listOf(Size(200.mm, 30.mm), Size(200.mm, 30.mm)), Point(50.mm, 50.mm), 100.mm)
        assertEquals(listOf(-50.0 to 35.0, -50.0 to 70.0), frames.map { it.x.mm to it.y.mm })
    }
}
