package com.isycat.dittoprint.plugin.link

import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.Share
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** The exports of one loaded plugin that run now. Its calls arrive on the interface's thread, as do the exports. */
class ExportJobs : ExportJobService {
    private class Running(val job: ExportJob, val context: CoroutineContext)

    private val running = HashMap<Long, Running>()
    private var next = 0L

    /** Has [export] run [job] in the plugin: until it ends, the plugin's calls are answered by [job], in this call's context. */
    internal suspend fun run(job: ExportJob, settings: List<String>, export: suspend (JobFacts) -> Unit) {
        val id = ++next
        running[id] = Running(job, currentCoroutineContext().minusKey(Job))
        try {
            export(JobFacts(id, job.name, job.sides, job.dpi, job.layers, settings.associateWith(job::value)))
        } finally {
            running.remove(id)
        }
    }

    private suspend fun <T> on(id: Long, call: suspend ExportJob.() -> T): T {
        val running = checkNotNull(running[id]) { "the export has ended" }
        return withContext(running.context) { running.job.call() }
    }

    override suspend fun png(job: Long, side: Int, layers: Set<String>, shrink: Length, share: Share?): ByteArray = on(job) { png(side, layers, shrink, share) }

    override suspend fun pixels(job: Long, side: Int, layers: Set<String>, dpi: Double): Pixels = on(job) { pixels(side, layers, dpi) }

    override suspend fun progress(job: Long, share: Double) = on(job) { progress(share.toFloat()) }

    override suspend fun file(job: Long, suffix: String, bytes: ByteArray) = on(job) { file(suffix, bytes) }
}

/** The export plugin that a plugin's file provides as [service], its exports answered by [jobs]. */
suspend fun loadedPlugin(service: ExportPluginService, jobs: ExportJobs): ExportPlugin = LoadedPlugin(service.facts(), service, jobs)

private class LoadedPlugin(facts: PluginFacts, private val service: ExportPluginService, private val jobs: ExportJobs) : ExportPlugin {
    override val id = facts.id
    override val name = facts.name
    override val about = facts.about
    override val extension = facts.extension
    override val opensIn = facts.opensIn
    override val usesLabel = facts.usesLabel
    override val useLabel = facts.useLabel
    override val uses = facts.uses
    override val roleUses = facts.roleUses
    override val otherUse = facts.otherUse
    override val settingsLabel = facts.settingsLabel
    override val settings = facts.settings
    override val limit = facts.limit

    override suspend fun export(job: ExportJob) = jobs.run(job, settings.map { it.id }, service::export)
}
