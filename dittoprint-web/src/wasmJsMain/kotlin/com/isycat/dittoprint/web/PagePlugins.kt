package com.isycat.dittoprint.web

import com.isycat.cardstudio.modules.loader.loadModules
import com.isycat.dittoprint.plugin.loading.Plugins
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.w3c.fetch.Response

/** The plugins beside the page: `plugins/plugins.txt` names their directories, one a line. None where there is no such file. */
internal suspend fun pagePlugins(): Plugins {
    val list = window.fetch("plugins/plugins.txt").await<Response>()
    val names = if (list.ok) list.text().await<JsString>().toString().lines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
    return Plugins.of { failed ->
        loadModules(names.map { "plugins/$it/module.js" }) { address, why -> failed(address.removePrefix("plugins/").removeSuffix("/module.js"), why) }
    }
}
