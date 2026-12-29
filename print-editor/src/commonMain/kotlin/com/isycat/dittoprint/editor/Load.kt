package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PICTURE_FILES
import com.isycat.dittoprint.model.PrintFormat
import com.isycat.dittoprint.read.CardStudio
import com.isycat.editormodule.Carried
import toolkit.files.FilePath

/** What a carried file is to dittoPRINT. [UNKNOWN] is one the browser tells nothing of until it is let go. */
internal enum class LoadKind { PICTURE, CARD, DOCUMENT, DRAWING, TABLE, DIRECTORY, UNKNOWN, OTHER }

/** One thing that is carried: its [file] where that is known, and the pictures [inside] a directory once they are listed. */
internal class LoadThing(val kind: LoadKind, val file: FilePath? = null, val inside: List<FilePath>? = null)

/** What is carried into the program from another one, by what dittoPRINT can do with it. */
internal class Load(val things: List<LoadThing>, val text: String? = null) {
    private fun of(vararg kinds: LoadKind) = things.filter { it.kind in kinds }

    /** Whether the files themselves are known, not only their kinds. */
    val named: Boolean = things.all { it.file != null }
    val directories: List<LoadThing> = of(LoadKind.DIRECTORY)

    /** The pictures, with those inside the directories. */
    val pictures: List<LoadThing> = things.flatMap { thing ->
        when (thing.kind) {
            LoadKind.PICTURE -> listOf(thing)
            LoadKind.DIRECTORY -> thing.inside.orEmpty().map { LoadThing(LoadKind.PICTURE, it) }
            else -> emptyList()
        }
    }
    val cards: List<LoadThing> = of(LoadKind.CARD)
    val tables: List<LoadThing> = of(LoadKind.TABLE)
    val unknown: List<LoadThing> = of(LoadKind.UNKNOWN)

    /** Those that open in a tab of their own: documents and drawings. */
    val opened: List<LoadThing> = of(LoadKind.DOCUMENT, LoadKind.DRAWING)

    /** Why dittoPRINT can do nothing with any of it; null where that is not its kind. */
    val unread: String? get() {
        if (text != null || things.isEmpty() || things.any { it.kind != LoadKind.OTHER }) return null
        val endings = things.map { it.file?.extension?.uppercase().orEmpty() }.distinct()
        return if (endings.size == 1 && endings[0].isNotEmpty()) "dittoPRINT cannot read ${endings[0]} files" else if (things.size == 1) "dittoPRINT cannot read this file" else "dittoPRINT cannot read these files"
    }

    /** Which files are not among [used], in words; null for none. */
    fun leftOut(used: Set<LoadKind>): String? {
        val left = things.filter { it.kind !in used }
        return leftOut(left.map { it.file?.name })
    }

    companion object {
        fun leftOut(names: List<String?>): String? = when (names.size) {
            0 -> null
            1 -> "${names[0] ?: "1 file"} is left out"
            else -> "${names.size} files are left out"
        }

        /** The kind of the file named [name]. */
        fun kind(name: String): LoadKind {
            val ending = name.substringAfterLast('.', "").lowercase()
            return when {
                ending in PICTURE_FILES -> LoadKind.PICTURE
                ending in CardStudio.CARDS || CardFiles.typeOf(FilePath.of(name)) != null -> LoadKind.CARD
                ending == PrintFormat.EXTENSION || ending in CardStudio.PROJECTS -> LoadKind.DOCUMENT
                ending in DRAWINGS -> LoadKind.DRAWING
                ending in TABLE_FILES -> LoadKind.TABLE
                else -> LoadKind.OTHER
            }
        }

        /** The kind of a file that a browser calls [type]. */
        fun kindOfType(type: String): LoadKind = when (type.lowercase()) {
            "" -> LoadKind.UNKNOWN
            "image/png", "image/jpeg", "image/webp", "image/avif" -> LoadKind.PICTURE
            "image/svg+xml", "image/vnd.dxf", "application/dxf" -> LoadKind.DRAWING
            "text/csv", "text/tab-separated-values", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel" -> LoadKind.TABLE
            else -> LoadKind.OTHER
        }

        /** [what] is carried; [inside] has the pictures of the directories that were listed. */
        fun of(what: Carried, inside: Map<FilePath, List<FilePath>>): Load {
            val text = if (what.text) "" else null
            val files = what.files
            if (files != null || what.directories != null) return of(files.orEmpty(), what.directories.orEmpty(), inside, text)
            val known = what.kinds.map { LoadThing(kindOfType(it)) }
            val count = what.count ?: if (known.isEmpty() && !what.text) 1 else known.size
            return Load(known + List((count - known.size).coerceAtLeast(0)) { LoadThing(LoadKind.UNKNOWN) }, text.takeIf { known.isEmpty() })
        }

        /** Text counts only where no file comes with it: a picture dragged out of a browser brings its address as text. */
        fun of(files: List<FilePath>, directories: List<FilePath>, inside: Map<FilePath, List<FilePath>>, text: String?): Load =
            Load(files.map { LoadThing(kind(it.name), it) } + directories.map { LoadThing(LoadKind.DIRECTORY, it, inside[it]) }, text.takeIf { files.isEmpty() && directories.isEmpty() })
    }
}

/** The endings of the files a table is read from when it is dropped. */
internal val TABLE_FILES = listOf("xlsx", "csv", "tsv")

/** "1 picture", "4 pictures". */
internal fun counted(count: Int, what: String): String = if (count == 1) "1 $what" else "$count ${what}s"
