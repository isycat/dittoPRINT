package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.ButtonKind
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.Kind
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Setting
import com.isycat.compose.ditto.SettingsSection
import com.isycat.compose.ditto.Switch
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.asSettingWide
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.dittoprint.plugin.InstalledPlugin
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.start
import com.isycat.editormodule.host.HostDocuments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import toolkit.appshell.PreferencesPage
import toolkit.ui.Icons

/** The Plugins page of Preferences: the plugins, what the Export button makes, and the settings of each export plugin. */
internal fun pluginsPage(state: HostDocuments) = PreferencesPage.of("Plugins", PrintIcons.Plugin, "The plugins, and their settings") {
    listOf(pluginsSection(state, PrintHost.plugins), exportSection()) + ExportPlugins.all.map(::settingsSection)
}

private fun pluginsSection(state: HostDocuments, plugins: PluginList): SettingsSection {
    val directory = plugins.directory
    return SettingsSection(
        "Plugins",
        plugins.installed.map { plugin -> Setting(plugin.name, others = plugin.adds + plugin.directory, row = { PluginRow(plugins, plugin) }) },
        list = true,
        note = if (directory == null) "Plugins add card makers and exports to dittoPRINT. Changes take effect when the page is reloaded."
        else "Plugins add card makers and exports to dittoPRINT. They are in ${pathText(directory.place.text)}. Changes take effect when dittoPRINT restarts.",
    ) {
        val scope = rememberCoroutineScope()
        if (plugins.installed.isEmpty()) Text("No plugins installed", Modifier.padding(vertical = 8.dp), color = Ditto.colors.onSurfaceVariant)
        if (directory != null) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            Button("Load plugin…", {
                state.askOpen("Load plugin", listOf("*.zip"), "Plugins") { archive ->
                    scope.launch {
                        try {
                            plugins.add(archive)
                        } catch (stopped: CancellationException) {
                            throw stopped
                        } catch (failure: Exception) {
                            state.warn("${archive.name} could not be loaded: ${failure.message}")
                        }
                    }
                }
            }, icon = Icons.Plus)
            Button("Open plugins directory", { state.reveal(directory.place) }, icon = DittoIcons.Folder)
        }
    }
}

@Composable
private fun PluginRow(plugins: PluginList, plugin: InstalledPlugin) {
    val choices = plugins.choices
    val removed = plugin.directory in choices.removed
    val on = plugin.directory !in choices.off
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(PrintIcons.Plugin, null, tint = if (on && !removed) Ditto.colors.primary else Ditto.colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(plugin.name, style = Ditto.type.label, color = if (on && !removed) Ditto.colors.onSurface else Ditto.colors.onSurfaceVariant)
            Text(plugins.about(plugin), style = Ditto.type.caption, color = if (plugins.failed(plugin)) Ditto.colors.error else Ditto.colors.onSurfaceVariant, lines = 3)
        }
        if (plugins.directory != null) Button(if (removed) "Keep" else "Remove", { choices.remove(plugin.directory, !removed) }, kind = ButtonKind.Text)
        Switch(on, { choices.turn(plugin.directory, plugin.name, it) }, plugin.name, enabled = !removed)
    }
}

private fun exportSection(): SettingsSection {
    val options = listOf(Option("", "By document type")) + ExportKind.entries.map { Option(it.name, it.label) } + ExportPlugins.all.map { Option(it.id, "${it.name} (.${it.extension})") }
    val chosen = PrintPrefs.exportWith.takeIf { set -> options.any { it.value == set } }.orEmpty()
    return SettingsSection(
        "Export",
        listOf(
            Setting(
                "Export button", "What the Export button makes. By document type: PNG for sheets, SVG for cut patterns, PDF for pages.", others = listOf("Default export", "Priority"),
                default = options.first().name.takeIf { chosen.isNotEmpty() }, onDefault = { PrintPrefs.chooseExportWith("") },
            ) { SelectField(options, chosen, PrintPrefs::chooseExportWith, "Export button", Modifier.asSettingWide()) },
        ),
    )
}

/** The settings of [plugin]'s exports: what each layer is used for at first, then the plugin's own. The export dialog starts with them. */
private fun settingsSection(plugin: ExportPlugin): SettingsSection {
    val uses = plugin.roleUses.map { (role, start) ->
        val chosen = plugin.chosenUse(role) ?: start
        Setting(
            role.label, "The ${plugin.useLabel.lowercase()} for the ${role.label} layer", others = listOf(plugin.name, plugin.usesLabel), group = plugin.usesLabel,
            default = plugin.uses.first { it.id == start }.label.takeIf { chosen != start }, onDefault = { PrintPrefs.setPlugin(plugin.useKey(role), null) },
        ) {
            SelectField(plugin.uses.map { Option(it.id, it.label) }, chosen, { PrintPrefs.setPlugin(plugin.useKey(role), it.takeIf { use -> use != start }) }, role.label, Modifier.asSettingWide())
        }
    }
    // A setting may start otherwise by the layers' uses: here, as for a document with a layer of each role.
    val layers = plugin.roleUses.map { (role, start) -> JobLayer(role.name, role.label, role, plugin.chosenUse(role) ?: start) }
    val own = plugin.settings.map { setting ->
        val start = plugin.start(setting, layers)
        val chosen = plugin.chosen(setting)
        Setting(
            setting.label, others = listOf(plugin.name, plugin.settingsLabel), group = plugin.settingsLabel,
            default = setting.words(start).takeIf { chosen != null }, onDefault = { PrintPrefs.setPlugin(plugin.key(setting), null) },
        ) { PluginSettingField(plugin, setting, chosen ?: start, Modifier.asSettingWide()) }
    }
    val opens = plugin.opensIn?.takeIf { PrintHost.opens != null }?.let { program ->
        val name = "Open in $program"
        Setting(name, "Opens the exported files", others = listOf(plugin.name), default = "On".takeIf { !plugin.opens }, onDefault = { plugin.setOpens(true) }) { Switch(plugin.opens, plugin::setOpens, name) }
    }
    return SettingsSection(plugin.name, uses + own + listOfNotNull(opens))
}

/** [value] of the setting as it is shown. */
private fun PluginSetting.words(value: String): String = when (this) {
    is NumberSetting -> "${mm(Length(value.toDouble()))} $unit"
    is PickSetting -> options.firstOrNull { it.first == value }?.second ?: value
}

/** Sets [setting] of [plugin], which is [value] now. It is kept for the next export too. */
@Composable
internal fun PluginSettingField(plugin: ExportPlugin, setting: PluginSetting, value: String, modifier: Modifier) {
    val set = { next: String -> PrintPrefs.setPlugin(plugin.key(setting), next) }
    when (setting) {
        is NumberSetting -> NumberField(
            value.toDoubleOrNull() ?: setting.default, { set(it.toString()) }, setting.label, modifier,
            if (setting.unit == "mm") Measure.Millimetres else Measure(setting.unit, Kind.Other),
            limits = Limits(setting.least, setting.most), decimals = setting.decimals,
        )
        is PickSetting -> SelectField(setting.options.map { Option(it.first, it.second) }, value, set, setting.label, modifier)
    }
}
