package com.isycat.dittoprint.editor

import com.isycat.editormodule.Log
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.CoroutineScope
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.FileProblem
import toolkit.files.FileStore
import toolkit.files.systemFiles
import kotlin.reflect.KClass

private var time = 0L

/** Files that a test holds itself, by path. */
internal class HeldFiles(val held: MutableMap<String, ByteArray>) : FileStore by systemFiles {
    override suspend fun read(file: FilePath): ByteArray = held[file.text] ?: throw FileProblem("There is no $file")
    override suspend fun write(file: FilePath, bytes: ByteArray) {
        held[file.text] = bytes
        writes[file.text] = ++time
    }

    /** When each file was written: no two writes of the tests have the same time. */
    private val writes = HashMap<String, Long>()
    private val made = ++time
    override suspend fun kind(path: FilePath): FileKind? = if (path.text in held) FileKind.FILE else null
    override suspend fun size(file: FilePath): Long? = held[file.text]?.size?.toLong()
    override suspend fun makeDirectories(directory: FilePath) {}
    override suspend fun modified(path: FilePath): Long? = if (path.text in held) writes[path.text] ?: made else null
}

internal class HeldContext(override val files: FileStore, override val scope: CoroutineScope) : DocumentContext {
    override val log = Log()
    override fun show(document: EditorDocument) {}
    override fun close(document: EditorDocument) {}
    override fun <T : Any> shared(type: KClass<T>, make: () -> T): T = make()
}
