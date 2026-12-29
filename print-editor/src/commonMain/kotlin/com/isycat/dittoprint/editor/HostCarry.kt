package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import toolkit.files.FilePath

/**
 * What is carried over the window from another program. [files] and [directories] are null where the system does not tell
 * them before they are let go, as a browser; that gives [kinds], one for each thing, and their [count] where it can.
 */
class Carried(val files: List<FilePath>?, val directories: List<FilePath>?, val kinds: List<String>, val count: Int?, val text: Boolean)

/** What was let go over the window. */
class LetGo(val files: List<FilePath>, val directories: List<FilePath>, val text: String?)

/** What letting go would do, for the sign the system shows at the pointer. */
enum class DropEffect { NONE, COPY, LINK }

/** Hears what another program carries over a document's window. Places are in the window's own pixels. */
interface CarryTarget {
    fun over(what: Carried, at: Offset): DropEffect
    fun left()

    /** Whether it was taken; what is not is opened by the host. */
    fun dropped(what: LetGo, at: Offset): Boolean
}
