package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Day
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.posix.localtime_r
import platform.posix.time_tVar
import platform.posix.tm

@OptIn(ExperimentalForeignApi::class)
internal actual fun localMoment(millis: Long): LocalMoment = memScoped {
    val seconds = alloc<time_tVar>()
    seconds.value = millis.floorDiv(1000L)
    val local = alloc<tm>()
    localtime_r(seconds.ptr, local.ptr)
    LocalMoment(Day(local.tm_year + 1900, local.tm_mon + 1, local.tm_mday), local.tm_hour, local.tm_min)
}
