package com.isycat.dittoprint.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import kotlinx.serialization.Serializable

/** A grid the person saved, with the sheet it was made for. Its name is the grid's `preset`. */
@Serializable
data class SavedGrid(val grid: GridLayout, val paper: Size) {
    val name: String get() = grid.preset
}

/** A kirigami setup the person saved under [name]: its preset, sizes and board. What fills its panels is not kept. */
@Serializable
data class SavedKirigami(val name: String, val kirigami: Kirigami)

/** The presets the person made, kept with the program's preferences. A name is held once: saving it again replaces it. */
@Serializable
data class SavedPresets(val grids: List<SavedGrid> = emptyList(), val kirigami: List<SavedKirigami> = emptyList()) {
    fun withGrid(name: String, grid: GridLayout, paper: Size): SavedPresets =
        copy(grids = grids.filter { it.name != name } + SavedGrid(grid.copy(preset = name), paper))

    fun withoutGrid(name: String): SavedPresets = copy(grids = grids.filter { it.name != name })

    fun withKirigami(name: String, kirigami: Kirigami): SavedPresets =
        copy(kirigami = this.kirigami.filter { it.name != name } + SavedKirigami(name, kirigami.copy(fills = emptyMap())))

    fun withoutKirigami(name: String): SavedPresets = copy(kirigami = kirigami.filter { it.name != name })

    fun write(): String = yaml.encodeToString(serializer(), this) + "\n"

    companion object {
        private val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = false, strictMode = false))

        /** What [text] holds; none where it is missing or does not read. */
        fun read(text: String?): SavedPresets =
            if (text.isNullOrBlank()) SavedPresets() else try {
                yaml.decodeFromString(serializer(), text)
            } catch (e: Exception) {
                SavedPresets()
            }

        /** Why [name] cannot be given to a saved grid, or null where it can. */
        fun gridNameRefused(name: String): String? = when {
            name.isBlank() -> "Type a name"
            GridLayout.presets.any { it.preset.equals(name.trim(), ignoreCase = true) } -> "A preset of dittoPRINT has this name"
            else -> null
        }
    }
}

/** The name a kirigami setup is saved under: its preset and its sizes. */
fun Kirigami.savedName(): String {
    fun n(length: Length) = (kotlin.math.round(length.mm * 10) / 10).let { if (it == kotlin.math.floor(it)) it.toLong().toString() else it.toString() }
    return "${preset.label}, ${n(width)} × ${n(height)}" + (if (preset.deep) " × ${n(depth)}" else "") + " mm"
}
