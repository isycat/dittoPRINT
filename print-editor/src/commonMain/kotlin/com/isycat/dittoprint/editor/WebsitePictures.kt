package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.PICTURE_FILES
import com.isycat.editormodule.LetGo
import toolkit.files.FilePath
import toolkit.files.FileStore

/**
 * The address of the picture that [what] stands for, or null. A browser may hand over only the address of a picture dragged out
 * of a website. Any address is taken for one where files were [promised]; else it has to end as a picture file does.
 */
internal fun pictureAddress(what: LetGo, promised: Boolean): String? {
    if (what.files.isNotEmpty() || what.directories.isNotEmpty()) return null
    val address = what.text?.trim() ?: return null
    if (!address.startsWith("https://") && !address.startsWith("http://") || address.any { it.isWhitespace() }) return null
    return address.takeIf { promised || pathOf(it).substringAfterLast('.', "").lowercase() in PICTURE_FILES }
}

private fun pathOf(address: String) = address.substringAfter("://").substringBefore('#').substringBefore('?').substringAfter('/', "")

/** The picture at [address], kept as pasted ones are; null where the website does not hand it over or it is no picture. */
internal suspend fun websitePicture(files: FileStore, address: String): FilePath? {
    val directory = PrintHost.pasted ?: return null
    val bytes = PrintHost.fetches(address) ?: return null
    files.makeDirectories(directory)
    val name = pathOf(address).substringAfterLast('/').substringBeforeLast('.').filter { it.isLetterOrDigit() || it in " -_" }.take(60).ifBlank { "Picture" }
    val file = files.keepPicture(directory, name, bytes)
    if (attempt { readPicture(files, file) } != null) return file
    files.delete(file)
    return null
}
