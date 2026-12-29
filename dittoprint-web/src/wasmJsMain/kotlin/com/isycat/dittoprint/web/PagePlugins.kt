package com.isycat.dittoprint.web

import com.isycat.cardstudio.modules.loader.loadModule
import com.isycat.dittoprint.plugin.loading.Plugins
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.w3c.fetch.Response
import kotlin.time.Duration.Companion.seconds

/** The plugins beside the page but for those that are [off]: `plugins/plugins.txt` names their directories, one a line. None where there is no such file. */
internal suspend fun pagePlugins(off: Map<String, String>): Plugins {
    val list = window.fetch("plugins/plugins.txt").await<Response>()
    val names = if (list.ok) list.text().await<JsString>().toString().lines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
    return Plugins.of(names, off, 60.seconds) { loadModule("plugins/$it/module.js") }
}
