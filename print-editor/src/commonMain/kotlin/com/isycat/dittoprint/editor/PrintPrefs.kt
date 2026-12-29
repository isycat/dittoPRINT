package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.compose.ditto.CubePlace
import com.isycat.compose.ditto.CubeSpot
import com.isycat.compose.ditto.GridLook
import toolkit.files.Preferences

/** What the person set for dittoPRINT on this computer, kept with the program's other preferences. */
object PrintPrefs {
    const val DEFAULT_DYNAMIC_GRID = true
    private const val DYNAMIC_GRID_KEY = "dittoprint.dynamicGrid"
    private const val CUBE_KEY = "dittoprint.viewCube"
    private const val GRID_OPACITY_KEY = "dittoprint.gridOpacity"

    private const val RULERS_KEY = "dittoprint.rulers"
    private const val GRID_LINES_KEY = "dittoprint.gridLines"
    private const val IMPORT_ROLES_KEY = "dittoprint.importRoles"
    private const val PRESS_PROFILE_KEY = "dittoprint.pressProfile"
    private const val PRESETS_KEY = "dittoprint.presets"
    private const val OFFER_FILE_TYPES_KEY = "dittoprint.offerFileTypes"
    private const val ONLINE_FONTS_KEY = "dittoprint.onlineFonts"
    private const val EXPORT_WITH_KEY = "dittoprint.exportWith"
    private const val PLUGIN_VALUES_KEY = "dittoprint.pluginValues"

    private var store: Preferences? = null

    /** Whether the font list has the families of Google Fonts too, which are fetched when used. Without it nothing is fetched unless asked for by name. */
    var onlineFonts: Boolean by mutableStateOf(false)
        private set

    fun chooseOnlineFonts(on: Boolean) {
        onlineFonts = on
        store?.write(ONLINE_FONTS_KEY, on.toString())
    }

    /** What the Export button makes: the name of an [ExportKind] or the id of an export plugin; empty for what suits the document. */
    var exportWith: String by mutableStateOf("")
        private set

    fun chooseExportWith(export: String) {
        exportWith = export
        store?.write(EXPORT_WITH_KEY, export)
    }

    /** What the export plugins' settings are set to, by [key] and [useKey]. One that was never set is not here. */
    var pluginValues: Map<String, String> by mutableStateOf(emptyMap())
        private set

    /** Sets a plugin's setting to [value], or back to the plugin's own where null. */
    fun setPlugin(key: String, value: String?) {
        pluginValues = if (value == null) pluginValues - key else pluginValues + (key to value)
        store?.write(PLUGIN_VALUES_KEY, pluginValues.text())
    }

    /** The preferences that are in use now. */
    internal val kept: Any? get() = store

    /** Where the panels and the action bar of the screen [name] were left. */
    internal fun places(name: String): SavedPlaces = SavedPlaces(store, store?.read("dittoprint.panels.$name"), store?.read("dittoprint.bar.$name")?.trim())

    internal fun keepPlaces(name: String, panels: String, bar: String) {
        store?.write("dittoprint.panels.$name", panels)
        store?.write("dittoprint.bar.$name", bar)
    }

    /** Whether the rulers show along a page. */
    var rulers: Boolean by mutableStateOf(true)
        private set

    /** Whether a page shows a line every 10 mm. */
    var gridLines: Boolean by mutableStateOf(false)
        private set

    /** The roles kept from earlier imports, the latest last. */
    var importRoles: List<com.isycat.dittoprint.read.SavedRoles> by mutableStateOf(emptyList())
        private set

    fun keepImportRoles(roles: com.isycat.dittoprint.read.SavedRoles) {
        importRoles = com.isycat.dittoprint.read.SavedRoles.with(importRoles, roles)
        store?.write(IMPORT_ROLES_KEY, com.isycat.dittoprint.read.SavedRoles.write(importRoles))
    }

    /** The path of the `.icc` file of the press CMYK is written for; empty for the one the program carries. */
    var pressProfile: String by mutableStateOf("")
        private set

    fun choosePressProfile(path: String) {
        pressProfile = path
        store?.write(PRESS_PROFILE_KEY, path)
    }

    /** The grids and kirigami setups the person saved as presets. */
    var presets: com.isycat.dittoprint.model.SavedPresets by mutableStateOf(com.isycat.dittoprint.model.SavedPresets())
        private set

    fun keepPresets(next: com.isycat.dittoprint.model.SavedPresets) {
        presets = next
        store?.write(PRESETS_KEY, next.write())
    }

    /** Whether this program can make the offer at all: on a desktop, not in a browser. */
    var canOfferFileTypes: Boolean = false

    /** Whether the program may ask to be the default app for its files. */
    var offerFileTypes: Boolean by mutableStateOf(true)
        private set

    fun chooseOfferFileTypes(on: Boolean) {
        offerFileTypes = on
        store?.write(OFFER_FILE_TYPES_KEY, on.toString())
    }

    fun chooseRulers(on: Boolean) {
        rulers = on
        store?.write(RULERS_KEY, on.toString())
    }

    fun chooseGridLines(on: Boolean) {
        gridLines = on
        store?.write(GRID_LINES_KEY, on.toString())
    }

    /** Whether the folded view's ground grid shows round the object. */
    var dynamicGrid: Boolean by mutableStateOf(DEFAULT_DYNAMIC_GRID)
        private set

    /** How strongly the folded view's ground grid shows, from 0, not drawn, to 1, solid. */
    var gridOpacity: Float by mutableStateOf(GridLook.OPACITY)
        private set

    /** Where the folded view's cube stands. */
    val cube = CubeSpot(CubePlace.TopRight) { store?.write(CUBE_KEY, it.name) }

    /** Reads what [store] keeps, and keeps what is set from now on in it. Without one, what is set holds for the session. */
    fun attach(store: Preferences?) {
        this.store = store
        exportWith = store?.read(EXPORT_WITH_KEY)?.trim().orEmpty()
        pluginValues = store?.read(PLUGIN_VALUES_KEY).pairs()
        importRoles = store?.read(IMPORT_ROLES_KEY)?.let { com.isycat.dittoprint.read.SavedRoles.read(it) }.orEmpty()
        pressProfile = store?.read(PRESS_PROFILE_KEY)?.trim().orEmpty()
        presets = com.isycat.dittoprint.model.SavedPresets.read(store?.read(PRESETS_KEY))
        offerFileTypes = store?.read(OFFER_FILE_TYPES_KEY)?.trim()?.toBooleanStrictOrNull() ?: true
        onlineFonts = store?.read(ONLINE_FONTS_KEY)?.trim()?.toBooleanStrictOrNull() ?: false
        rulers = store?.read(RULERS_KEY)?.trim()?.toBooleanStrictOrNull() ?: true
        gridLines = store?.read(GRID_LINES_KEY)?.trim()?.toBooleanStrictOrNull() ?: false
        dynamicGrid = store?.read(DYNAMIC_GRID_KEY)?.trim()?.toBooleanStrictOrNull() ?: DEFAULT_DYNAMIC_GRID
        cube.place = store?.read(CUBE_KEY)?.trim().let { name -> CubePlace.entries.firstOrNull { it.name == name } } ?: CubePlace.TopRight
        gridOpacity = store?.read(GRID_OPACITY_KEY)?.trim()?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: GridLook.OPACITY
    }

    fun chooseGridOpacity(opacity: Float) {
        gridOpacity = opacity.coerceIn(0f, 1f)
        store?.write(GRID_OPACITY_KEY, gridOpacity.toString())
    }

    fun chooseDynamicGrid(on: Boolean) {
        dynamicGrid = on
        store?.write(DYNAMIC_GRID_KEY, on.toString())
    }
}
