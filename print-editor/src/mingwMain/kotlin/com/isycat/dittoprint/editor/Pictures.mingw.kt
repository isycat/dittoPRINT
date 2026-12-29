package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.Sides
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.model.Size
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.cinterop.wcstr
import platform.windows.AbortDoc
import platform.windows.BITMAPINFO
import platform.windows.BI_RGB
import platform.windows.ClosePrinter
import platform.windows.CreateDCW
import platform.windows.DEVMODEW
import platform.windows.DIB_RGB_COLORS
import platform.windows.DM_COLLATE
import platform.windows.DM_COPIES
import platform.windows.DM_DUPLEX
import platform.windows.DM_IN_BUFFER
import platform.windows.DM_ORIENTATION
import platform.windows.DM_OUT_BUFFER
import platform.windows.DM_PAPERLENGTH
import platform.windows.DM_PAPERSIZE
import platform.windows.DM_PAPERWIDTH
import platform.windows.DOCINFOW
import platform.windows.DWORDVar
import platform.windows.DeleteDC
import platform.windows.DocumentPropertiesW
import platform.windows.EndDoc
import platform.windows.EndPage
import platform.windows.EnumPrintersW
import platform.windows.GetDeviceCaps
import platform.windows.GetLastError
import platform.windows.HALFTONE
import platform.windows.HANDLEVar
import platform.windows.HDC
import platform.windows.LOGPIXELSX
import platform.windows.LOGPIXELSY
import platform.windows.OpenPrinterW
import platform.windows.PHYSICALOFFSETX
import platform.windows.PHYSICALOFFSETY
import platform.windows.PRINTER_ENUM_CONNECTIONS
import platform.windows.PRINTER_ENUM_LOCAL
import platform.windows.PRINTER_INFO_4W
import platform.windows.SRCCOPY
import platform.windows.SetBrushOrgEx
import platform.windows.SetStretchBltMode
import platform.windows.StartDocW
import platform.windows.StartPage
import platform.windows.StretchDIBits
import kotlin.math.abs
import kotlin.math.roundToInt

/** The printers Windows lists for this user: its own and those of the network it is joined to. */
@OptIn(ExperimentalForeignApi::class)
internal actual fun picturePrinters(): List<String>? = memScoped {
    val flags = (PRINTER_ENUM_LOCAL or PRINTER_ENUM_CONNECTIONS).toUInt()
    val needed = alloc<DWORDVar>()
    val count = alloc<DWORDVar>()
    // Asked with no room first, the system says how much the list takes.
    EnumPrintersW(flags, null, 4u, null, 0u, needed.ptr, count.ptr)
    if (needed.value == 0u) return@memScoped emptyList()
    val room = allocArray<ByteVar>(needed.value.toInt())
    if (EnumPrintersW(flags, null, 4u, room.reinterpret(), needed.value, needed.ptr, count.ptr) == 0) return@memScoped emptyList()
    val printers = room.reinterpret<PRINTER_INFO_4W>()
    List(count.value.toInt()) { printers[it].pPrinterName?.toKString().orEmpty() }.filter { it.isNotEmpty() }
}

/** Windows' numbers for the papers it knows by name, by their size upright in millimetres. */
private val PAPERS = listOf(
    Triple(210.0, 297.0, 9), Triple(297.0, 420.0, 8), Triple(148.0, 210.0, 11), Triple(105.0, 148.0, 70),
    Triple(215.9, 279.4, 1), Triple(215.9, 355.6, 5), Triple(279.4, 431.8, 3), Triple(182.0, 257.0, 13),
)

/** Windows' number for a paper of the user's own size. */
private const val OWN_PAPER = 256

/** Pictures finer than this are no sharper on paper and take four times as long to send. */
private const val FINEST = 600

@OptIn(ExperimentalForeignApi::class)
internal actual fun startPictures(printer: String, title: String, sheet: Size, copies: Int, sides: Sides, turnOn: TurnOn): PictureJob = memScoped {
    fun failed(what: String): Nothing = throw IllegalStateException("$what (Windows error ${GetLastError()})")
    val handle = alloc<HANDLEVar>()
    if (OpenPrinterW(printer.wcstr.ptr, handle.ptr, null) == 0) failed("The printer could not be opened")
    // The printer's own settings, with the paper, its lie, the sides and the copies set over them.
    val size = DocumentPropertiesW(null, handle.value, printer.wcstr.ptr, null, null, 0u)
    if (size <= 0) {
        ClosePrinter(handle.value)
        failed("The printer's settings could not be read")
    }
    val settings = allocArray<ByteVar>(size).reinterpret<DEVMODEW>()
    if (DocumentPropertiesW(null, handle.value, printer.wcstr.ptr, settings, null, DM_OUT_BUFFER.toUInt()) < 0) {
        ClosePrinter(handle.value)
        failed("The printer's settings could not be read")
    }
    val mode = settings.pointed
    val wide = minOf(sheet.width.mm, sheet.height.mm)
    val high = maxOf(sheet.width.mm, sheet.height.mm)
    val named = PAPERS.firstOrNull { abs(it.first - wide) < 1 && abs(it.second - high) < 1 }
    var fields = mode.dmFields or (DM_ORIENTATION or DM_PAPERSIZE or DM_COPIES or DM_COLLATE or DM_DUPLEX).toUInt()
    mode.dmOrientation = if (sheet.width > sheet.height) 2 else 1
    if (named != null) mode.dmPaperSize = named.third.toShort() else {
        mode.dmPaperSize = OWN_PAPER.toShort()
        // In tenths of a millimetre.
        mode.dmPaperWidth = (wide * 10).roundToInt().toShort()
        mode.dmPaperLength = (high * 10).roundToInt().toShort()
        fields = fields or (DM_PAPERWIDTH or DM_PAPERLENGTH).toUInt()
    }
    mode.dmCopies = copies.coerceIn(1, 9999).toShort()
    mode.dmCollate = 1
    // 1 is one side; 2 turns the paper over its long edge, 3 over its short edge.
    mode.dmDuplex = when {
        sides == Sides.FRONT -> 1
        turnOn == TurnOn.LONG_EDGE -> 2
        else -> 3
    }
    mode.dmFields = fields
    // The printer's driver takes what it can of these and says what it settled on.
    val settled = DocumentPropertiesW(null, handle.value, printer.wcstr.ptr, settings, settings, (DM_IN_BUFFER or DM_OUT_BUFFER).toUInt())
    ClosePrinter(handle.value)
    if (settled < 0) failed("The printer did not take the paper and sides")
    val device = CreateDCW(null, printer.wcstr.ptr, null, settings) ?: failed("The printer could not be started")
    val document = alloc<DOCINFOW>()
    document.cbSize = kotlinx.cinterop.sizeOf<DOCINFOW>().toInt()
    document.lpszDocName = title.wcstr.ptr
    document.lpszOutput = null
    document.lpszDatatype = null
    document.fwType = 0u
    if (StartDocW(device, document.ptr) <= 0) {
        DeleteDC(device)
        failed("The printer did not take the print")
    }
    GdiJob(device)
}

/** A print on a Windows printer: each band of a sheet is drawn where it falls on the paper. */
@OptIn(ExperimentalForeignApi::class)
private class GdiJob(private val device: HDC) : PictureJob {
    private val across = GetDeviceCaps(device, LOGPIXELSX)
    private val down = GetDeviceCaps(device, LOGPIXELSY)

    // Where the printer's first dot is, from the paper's corner: it cannot print the very edge.
    private val left = GetDeviceCaps(device, PHYSICALOFFSETX)
    private val top = GetDeviceCaps(device, PHYSICALOFFSETY)
    private var sheet = -1

    override val dpi: Double = minOf(maxOf(across, down), FINEST).toDouble()

    private fun failed(what: String): Nothing = throw IllegalStateException("$what (Windows error ${GetLastError()})")

    override fun band(band: SheetBand) {
        if (band.sheet != sheet) {
            if (sheet >= 0 && EndPage(device) <= 0) failed("The printer did not take the sheet")
            if (StartPage(device) <= 0) failed("The printer did not take the sheet")
            sheet = band.sheet
            SetStretchBltMode(device, HALFTONE)
            SetBrushOrgEx(device, 0, 0, null)
        }
        val pixels = band.pixels
        // Windows reads blue first.
        val bytes = ByteArray(pixels.rgba.size)
        for (at in bytes.indices step 4) {
            bytes[at] = pixels.rgba[at + 2]
            bytes[at + 1] = pixels.rgba[at + 1]
            bytes[at + 2] = pixels.rgba[at]
            bytes[at + 3] = pixels.rgba[at + 3]
        }
        memScoped {
            val about = alloc<BITMAPINFO>()
            about.bmiHeader.biSize = kotlinx.cinterop.sizeOf<platform.windows.BITMAPINFOHEADER>().toUInt()
            about.bmiHeader.biWidth = pixels.width
            // A height below zero says the first row is the top one.
            about.bmiHeader.biHeight = -pixels.height
            about.bmiHeader.biPlanes = 1u
            about.bmiHeader.biBitCount = 32u
            about.bmiHeader.biCompression = BI_RGB.toUInt()
            about.bmiHeader.biSizeImage = bytes.size.toUInt()
            about.bmiHeader.biXPelsPerMeter = 0
            about.bmiHeader.biYPelsPerMeter = 0
            about.bmiHeader.biClrUsed = 0u
            about.bmiHeader.biClrImportant = 0u
            // Each band ends on the dot the next one starts on, so no gap shows between them.
            val from = (band.top * down / dpi).roundToInt()
            val to = ((band.top + pixels.height) * down / dpi).roundToInt()
            val width = (pixels.width * across / dpi).roundToInt()
            val drawn = bytes.usePinned {
                StretchDIBits(device, -left, from - top, width, to - from, 0, 0, pixels.width, pixels.height, it.addressOf(0), about.ptr, DIB_RGB_COLORS.toUInt(), SRCCOPY.toUInt())
            }
            if (drawn <= 0) failed("The printer did not take the picture of the sheet")
        }
    }

    override fun end() {
        val page = sheet < 0 || EndPage(device) > 0
        val done = EndDoc(device) > 0
        DeleteDC(device)
        if (!page || !done) throw IllegalStateException("The printer did not take the end of the print")
    }

    override fun abort() {
        AbortDoc(device)
        DeleteDC(device)
    }
}
