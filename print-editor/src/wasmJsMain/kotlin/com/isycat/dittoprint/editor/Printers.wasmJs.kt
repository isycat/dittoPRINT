package com.isycat.dittoprint.editor

import org.khronos.webgl.Int8Array
import toolkit.ui.WebBytes

/** What a page's one printer is called: the browser's own print dialog, where the person picks the printer. */
internal const val BROWSER_PRINTER = "Browser print dialog"

// A page cannot list printers. It can open the browser's print dialog on a PDF, which is its one printer here.
internal actual suspend fun systemPrinters(): List<String> = listOf(BROWSER_PRINTER)

/**
 * Shows [bytes], a PDF, in a frame nobody sees, and opens the browser's print dialog on it once it is read. A frame
 * left by an earlier print is taken away first. A browser that will not print a frame opens the PDF in a tab.
 */
@JsFun(
    """(bytes) => {
    const url = URL.createObjectURL(new Blob([bytes], { type: 'application/pdf' }));
    document.querySelectorAll('iframe[data-dittoprint]').forEach(old => { URL.revokeObjectURL(old.src); old.remove(); });
    const frame = document.createElement('iframe');
    frame.dataset.dittoprint = 'print';
    frame.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0;';
    frame.onload = () => {
        try { frame.contentWindow.focus(); frame.contentWindow.print(); } catch (refused) { window.open(url, '_blank'); }
    };
    frame.src = url;
    document.body.appendChild(frame);
}""",
)
private external fun printPdf(bytes: Int8Array)

// The browser's dialog sets the paper, the sides and the copies, so the system's arguments are not used.
internal actual suspend fun sendToPrinter(printer: String, title: String, pdf: ByteArray, arguments: List<String>): String? {
    printPdf(WebBytes.page(pdf))
    return null
}
