package com.isycat.dittoprint.plugin.link

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [plugin] as its file provides it to the program, whose exports are [jobs]. An export runs off the interface's thread. */
fun served(plugin: ExportPlugin, jobs: ExportJobService): ExportPluginService = object : ExportPluginService {
    override suspend fun facts() = with(plugin) {
        PluginFacts(id, name, about, extension, usesLabel, useLabel, uses, roleUses, otherUse, settingsLabel, settings, limit)
    }

    override suspend fun export(job: JobFacts) = withContext(Dispatchers.Default) { plugin.export(ServedJob(job, jobs)) }
}

/** An export of the program's, as the plugin sees it. */
private class ServedJob(private val facts: JobFacts, private val jobs: ExportJobService) : ExportJob {
    override val name get() = facts.name
    override val sheets get() = facts.sizes.size
    override val dpi get() = facts.dpi
    override val layers get() = facts.layers

    override fun size(sheet: Int) = facts.sizes[sheet]

    override fun value(setting: String): String = facts.values.getValue(setting)

    override suspend fun png(sheet: Int, layers: Set<String>, shrink: Length) = jobs.png(facts.id, sheet, layers, shrink)

    override suspend fun pixels(sheet: Int, layers: Set<String>, dpi: Double) = jobs.pixels(facts.id, sheet, layers, dpi)

    override suspend fun progress(share: Float) = jobs.progress(facts.id, share.toDouble())

    override suspend fun file(suffix: String, bytes: ByteArray) = jobs.file(facts.id, suffix, bytes)
}
