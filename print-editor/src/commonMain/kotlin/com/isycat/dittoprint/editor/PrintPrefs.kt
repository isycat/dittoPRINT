package com.isycat.dittoprint.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import toolkit.files.Preferences

/** What the person set for dittoPRINT on this computer, kept with the program's other preferences. */
object PrintPrefs {
    const val DEFAULT_DYNAMIC_GRID = true
    private const val DYNAMIC_GRID_KEY = "dittoprint.dynamicGrid"

    private const val RULERS_KEY = "dittoprint.rulers"
    private const val GRID_LINES_KEY = "dittoprint.gridLines"
    private const val IMPORT_ROLES_KEY = "dittoprint.importRoles"
    private const val PRESS_PROFILE_KEY = "dittoprint.pressProfile"
    private const val PRESETS_KEY = "dittoprint.presets"
    private const val OFFER_FILE_TYPES_KEY = "dittoprint.offerFileTypes"

    private var store: Preferences? = null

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

    /** Whether the program may offer to open its files when they are double-clicked. */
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

    /** Reads what [store] keeps, and keeps what is set from now on in it. Without one, what is set holds for the session. */
    fun attach(store: Preferences?) {
        this.store = store
        importRoles = store?.read(IMPORT_ROLES_KEY)?.let { com.isycat.dittoprint.read.SavedRoles.read(it) }.orEmpty()
        pressProfile = store?.read(PRESS_PROFILE_KEY)?.trim().orEmpty()
        presets = com.isycat.dittoprint.model.SavedPresets.read(store?.read(PRESETS_KEY))
        offerFileTypes = store?.read(OFFER_FILE_TYPES_KEY)?.trim()?.toBooleanStrictOrNull() ?: true
        rulers = store?.read(RULERS_KEY)?.trim()?.toBooleanStrictOrNull() ?: true
        gridLines = store?.read(GRID_LINES_KEY)?.trim()?.toBooleanStrictOrNull() ?: false
        dynamicGrid = store?.read(DYNAMIC_GRID_KEY)?.trim()?.toBooleanStrictOrNull() ?: DEFAULT_DYNAMIC_GRID
    }

    fun chooseDynamicGrid(on: Boolean) {
        dynamicGrid = on
        store?.write(DYNAMIC_GRID_KEY, on.toString())
    }
}
