@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.dittoprint.editor

import com.isycat.editormodule.frame.BrowserComputerFiles
import com.isycat.editormodule.frame.ComputerFile
import com.isycat.editormodule.host.systemHost
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.khronos.webgl.Int8Array
import org.w3c.dom.events.Event
import toolkit.files.FilePath
import toolkit.ui.WebBytes
import kotlin.js.Promise

/** Exported files as the browser's downloads. */
object BrowserDownloads : Downloads {
    override suspend fun give(name: String, bytes: ByteArray) = download(name, WebBytes.page(bytes))
}

/**
 * The computer's clipboard as a page reaches it. After Ctrl V the browser brings what was copied, files of the file
 * manager included; the Paste button has to ask it for that, and gets pictures and text only. A picture is kept among
 * the page's files, as one dropped on the page is.
 */
object BrowserClip : SystemClip {
    private val computer = BrowserComputerFiles(systemHost)
    private val scope = CoroutineScope(Dispatchers.Main)
    private var awaiting: ((String?, List<FilePath>) -> Unit)? = null

    /** Listens for what the browser brings after Ctrl V, for as long as the page is open. */
    fun listen() {
        // What one Ctrl V waits for is not for a later one, as in a text field.
        document.addEventListener("keydown", { awaiting = null }, true)
        document.addEventListener("paste", ::pasted, true)
    }

    private fun pasted(event: Event) {
        val paste = awaiting ?: return
        awaiting = null
        event.preventDefault()
        val text = pastedText(event)
        // The browser lets go of the event's files once it is over, so they are taken now.
        val files = pastedFiles(event).listed()
        scope.launch { paste(text, files.map { computer.keep(it) }) }
    }

    override fun awaits(paste: (text: String?, files: List<FilePath>) -> Unit): Boolean {
        awaiting = paste
        return true
    }

    override suspend fun text(): String? = readText().await<JsString?>()?.toString()

    override suspend fun files(): List<FilePath> = readPictures().await<JsArray<JsAny>>().listed().map { computer.keep(it) }

    override fun put(text: String) = writeText(text)

    private fun JsArray<JsAny>.listed(): List<ComputerFile> = (0 until length).map { this[it]!! }.map { ComputerFile(nameOf(it), it) }
}

@JsFun(
    """(name, bytes) => {
    const link = document.createElement('a');
    link.href = URL.createObjectURL(new Blob([bytes], { type: 'application/octet-stream' }));
    link.download = name;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(link.href), 60000);
}""",
)
private external fun download(name: String, bytes: Int8Array)

private fun nameOf(file: JsAny): String = js("file.name")

private fun pastedText(event: Event): String? = js("event.clipboardData ? event.clipboardData.getData('text/plain') : null")

// A picture copied out of a program comes as image.png.
private fun pastedFiles(event: Event): JsArray<JsAny> =
    js("Array.from(event.clipboardData ? event.clipboardData.files : []).map(f => f.name === 'image.png' ? new File([f], 'Pasted.png', { type: f.type }) : f)")

// The browser refuses where the person does not allow it, which is a clipboard with nothing in it here.
private fun readText(): Promise<JsString?> = js("navigator.clipboard.readText().catch(() => null)")

private fun readPictures(): Promise<JsArray<JsAny>> = js(
    """navigator.clipboard.read().then(items => Promise.all(items.filter(item => item.types.includes('image/png'))
        .map(item => item.getType('image/png').then(blob => new File([blob], 'Pasted.png', { type: 'image/png' }))))).catch(() => [])""",
)

private fun writeText(text: String): Unit = js("{ navigator.clipboard.writeText(text).catch(() => {}); }")
