package com.isycat.dittoprint.plugin.loading

import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.modules.loader.LoadedModule
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.plugin.InstalledPlugin
import com.isycat.dittoprint.plugin.link.ExportJobCodec
import com.isycat.dittoprint.plugin.link.ExportJobs
import com.isycat.dittoprint.plugin.link.ExportPluginCodec
import com.isycat.dittoprint.plugin.link.loadedPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration

/** The plugins the program has, and those of them it loaded. */
class Plugins private constructor(
    /** Every one, in the order of their directories. */
    val installed: List<InstalledPlugin>,
    val modules: List<LoadedModule>,
) {
    /** The card files they open. */
    val cards: List<CardFileType> get() = modules.flatMap { it.cards }

    companion object {
        /**
         * The plugins in [directories], each loaded by [load] within [answersWithin], their exports added to the
         * program's. Those that are [off], by directory with the name each last had, are not loaded.
         */
        suspend fun of(directories: List<String>, off: Map<String, String>, answersWithin: Duration, load: suspend (directory: String) -> LoadedModule): Plugins {
            val modules = ArrayList<LoadedModule>()
            val installed = directories.sorted().map { directory ->
                off[directory]?.let { return@map InstalledPlugin(directory, it, loaded = false) }
                try {
                    withTimeout(answersWithin) {
                        val module = load(directory)
                        val export = if (module.offers(ExportPluginCodec)) export(module) else null
                        modules += module
                        InstalledPlugin(directory, module.name, module.cards.map { it.name } + listOfNotNull(export?.let { "export to .${it.extension}" }))
                    }
                } catch (slow: TimeoutCancellationException) {
                    InstalledPlugin(directory, directory, loaded = false, problem = "it did not answer")
                } catch (stopped: CancellationException) {
                    throw stopped
                } catch (problem: Exception) {
                    InstalledPlugin(directory, directory, loaded = false, problem = problem.message ?: problem.toString())
                }
            }
            return Plugins(installed, modules)
        }

        private suspend fun export(module: LoadedModule): ExportPlugin {
            val jobs = ExportJobs()
            module.provide(ExportJobCodec, jobs)
            return loadedPlugin(module.service(ExportPluginCodec), jobs).also(ExportPlugins::add)
        }
    }
}
