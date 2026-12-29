@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.isycat.dittoprint.eufymake.library

import com.isycat.cardstudio.modules.entry.openModule
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.experimental.ExperimentalNativeApi

/** The function the program starts the plugin with. */
@CName("ditto_module")
fun module(target: COpaquePointer?, receive: COpaquePointer?): COpaquePointer? = openModule(target, receive, ::offerExport) { EufyMakeModule }
