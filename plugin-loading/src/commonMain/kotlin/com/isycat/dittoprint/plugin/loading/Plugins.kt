package com.isycat.dittoprint.plugin.loading

import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.modules.loader.LoadedModule
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.plugin.link.ExportJobCodec
import com.isycat.dittoprint.plugin.link.ExportJobs
import com.isycat.dittoprint.plugin.link.ExportPluginCodec
import com.isycat.dittoprint.plugin.link.loadedPlugin
import com.isycat.editormodule.services.ServiceFailure

/** The plugins the program loaded. */
class Plugins private constructor(
    val modules: List<LoadedModule>,
    /** Those that could not be loaded, and why. */
    val failed: Map<String, String>,
) {
    /** The card files they open. */
    val cards: List<CardFileType> get() = modules.flatMap { it.cards }

    companion object {
        /**
         * The plugins that [load] loads, their exports added to the program's. [load] tells the name of each that could
         * not be loaded, and why.
         */
        suspend fun of(load: suspend (failed: (String, Exception) -> Unit) -> List<LoadedModule>): Plugins {
            val failed = LinkedHashMap<String, String>()
            val fail = { plugin: String, why: Exception -> failed[plugin] = why.message ?: why.toString() }
            val modules = load(fail).filter { module ->
                try {
                    if (module.offers(ExportPluginCodec)) addExport(module)
                    true
                } catch (problem: ServiceFailure) {
                    fail(module.name, problem)
                    false
                }
            }
            return Plugins(modules, failed)
        }

        private suspend fun addExport(module: LoadedModule) {
            val jobs = ExportJobs()
            module.provide(ExportJobCodec, jobs)
            ExportPlugins.add(loadedPlugin(module.service(ExportPluginCodec), jobs))
        }
    }
}
