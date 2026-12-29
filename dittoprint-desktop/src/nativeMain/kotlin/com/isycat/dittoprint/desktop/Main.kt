package com.isycat.dittoprint.desktop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import com.isycat.dittoprint.editor.COMPANY
import com.isycat.dittoprint.editor.PRODUCT
import com.isycat.dittoprint.editor.PrintHost
import com.isycat.dittoprint.editor.SystemClip
import com.isycat.dittoprint.editor.dittoPrint
import com.isycat.dittoprint.editor.dittoPrintModules
import com.isycat.editormodule.app.appIconPainter
import com.isycat.editormodule.frame.runEditor
import toolkit.files.Product
import toolkit.ui.SystemClipboard

private const val VERSION = "0.1.0"

fun main(args: Array<String>) {
    Product.start(PRODUCT, COMPANY)
    val program = dittoPrint(VERSION)
    PrintHost.clip = object : SystemClip {
        override fun text() = SystemClipboard.text()
        override fun files() = SystemClipboard.files()
        override fun put(text: String) = SystemClipboard.put(text)
    }
    runEditor(program, args, dittoPrintModules(), makeDocuments = PrintHost::documents, icon = program.icon?.let { WindowIcon(it) { appIconPainter(it, program.accent) } })
}

/**
 * The window's icon, made when it is first drawn. Host 0.44.0 makes a program's icon before the window has registered
 * Compose's graphics, which fails, so the icon is handed over unmade.
 */
private class WindowIcon(private val icon: ImageVector, make: () -> Painter) : Painter() {
    private val made by lazy(make)
    override val intrinsicSize: Size get() = Size(icon.viewportWidth, icon.viewportHeight)

    override fun DrawScope.onDraw() {
        with(made) { draw(size) }
    }
}
