package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** dittoPRINT's own icons, drawn on a 24 grid with 1.75 lines as the shared ones are. */
object PrintIcons {
    private fun lines(name: String, vararg paths: String, filled: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (path in paths) addPath(
                PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
            for (path in filled) addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
        }.build()

    /** dittoPRINT's mark: a sheet with one side folded towards the eye and a card over it, in its own colours. */
    val Mark: ImageVector = ImageVector.Builder("dittoPRINT", 24.dp, 24.dp, 128f, 128f).apply {
        addPath(
            PathParser().parsePathString("M31 26H77V101H31A9 9 0 0 1 22 92V35A9 9 0 0 1 31 26Z").toNodes(),
            fill = Brush.linearGradient(listOf(Color(0xFFC2A4FF), Color(0xFFA57FFC)), Offset(22f, 26f), Offset(77f, 101f)),
        )
        addPath(
            PathParser().parsePathString("M77 26L103 38.5Q108 41 108 46V106Q108 113 101.5 110.7L77 101Z").toNodes(),
            fill = Brush.linearGradient(listOf(Color(0xFF9D78FE), Color(0xFF885CF6)), Offset(77f, 26f), Offset(108f, 112f)),
        )
        addPath(
            PathParser().parsePathString("M87.4 6.8 L113.0 11.4 L110.6 25.2 L85.0 20.6Z").toNodes(), fill = SolidColor(Color(0xFFDECFFF)), stroke = SolidColor(Color(0xFFDECFFF)),
            strokeLineWidth = 4f, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

    val Filter = lines("Filter", "M4.5 5.5H19.5L14 12.5V18.5L10 16.5V12.5Z")
    val Dot = lines("Dot", filled = listOf("M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0-10Z"))
    val Text = lines("Text", "M5 6V4.5H19V6", "M12 4.5V19.5", "M9 19.5H15")
    val Picture = lines("Picture", "M4.5 5.5H19.5V18.5H4.5Z", "M4.5 16L9 11.5L12.5 15L15 12.5L19.5 17", filled = listOf("M15.5 8a1.3 1.3 0 1 0 0 2.6a1.3 1.3 0 1 0 0-2.6Z"))
    val Rectangle = lines("Rectangle", "M4 6H20V18H4Z")
    val RoundedRectangle = lines("Rounded rectangle", "M8 6H16A4 4 0 0 1 20 10V14A4 4 0 0 1 16 18H8A4 4 0 0 1 4 14V10A4 4 0 0 1 8 6Z")
    val Polygon = lines("Polygon", "M12 3.5L19.4 7.75V16.25L12 20.5L4.6 16.25V7.75Z")
    val Ellipse = lines("Ellipse", "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16Z")
    val Path = lines("Path", "M4 16L9 9L14 14L20 7", filled = listOf("M4 14.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3Z", "M20 5.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3Z"))
    val Cut = lines(
        "Cut", "M6.5 4.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5Z", "M6.5 14.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5Z", "M8.6 8.4L20 18", "M8.6 15.6L20 6",
    )
    val Crease = lines("Crease", "M4 12H7", "M10.5 12H13.5", "M17 12H20", "M12 4V7", "M12 17V20")
    val Perforation = lines("Perforation", filled = listOf("M4 11h2v2H4Z", "M8.5 11h2v2h-2Z", "M13 11h2v2h-2Z", "M17.5 11h2v2h-2Z"))
    val Combine = lines("Combine shapes", "M4 4H14V10H20V20H10V14H4Z")
    val Grid = lines("Grid", "M4 4H20V20H4Z", "M4 9.33H20", "M4 14.67H20", "M9.33 4V20", "M14.67 4V20")
    val Kirigami = lines("Kirigami", "M4 8H20V20H4Z", "M4 8L7 4H17L20 8", "M9 12H15")
    val AddPage = lines("Add page", "M6 3.5H14L18.5 8V20.5H6Z", "M14 3.5V8H18.5", "M12 11.5V17.5", "M9 14.5H15")
    val Page = lines("Page", "M6 3.5H14L18.5 8V20.5H6Z", "M14 3.5V8H18.5")
    val Portrait = lines("Portrait", "M7 3.5H17V20.5H7Z")
    val Landscape = lines("Landscape", "M3.5 7H20.5V17H3.5Z")
    val Layers = lines("Layers", "M12 4L20 8.5L12 13L4 8.5Z", "M4 12.5L12 17L20 12.5", "M4 16L12 20.5L20 16")
    val Export = lines("Export", "M12 15V4", "M8 8L12 4L16 8", "M5 13V19.5H19V13")
    val Warning = lines("Warning", "M12 4L21 19.5H3Z", "M12 10V14.5", filled = listOf("M12 16.2a.9.9 0 1 0 0 1.8a.9.9 0 1 0 0-1.8Z"))
    val Duplicate = lines("Duplicate", "M8.5 8.5H19.5V19.5H8.5Z", "M15.5 8.5V4.5H4.5V15.5H8.5")
    val Front = lines("Bring to front", "M12 19V6", "M7 10L12 5L17 10", "M5 3.5H19")
    val Back = lines("Send to back", "M12 5V18", "M7 14L12 19L17 14", "M5 20.5H19")
    val Plugin = lines("Plugin", "M9 5.5a2 2 0 1 1 4 0V7H17V11h1.5a2 2 0 1 1 0 4H17v4.5H13V18a2 2 0 1 0-4 0v1.5H5V15h1.5a2 2 0 1 0 0-4H5V7H9Z")
    val Printer = lines("Printer", "M7 8.5V4H17V8.5", "M7 17H4.5V8.5H19.5V17H17", "M7 13.5H17V20H7Z")
    val Number = lines("Number", "M9.5 4.5L7.5 19.5", "M16.5 4.5L14.5 19.5", "M5 9.5H19.5", "M4.5 14.5H19")
    val Merge = lines("Data merge", "M4 5H20V19H4Z", "M4 9.5H20", "M9.5 9.5V19", "M4 14.25H20")
    val Sliders = lines("Settings", "M4 7H10", "M14 7H20", "M4 12H7", "M11 12H20", "M4 17H13", "M17 17H20", "M12 5V9", "M9 10V14", "M15 15V19")
    val Qr = lines("QR code", "M4.5 4.5H10V10H4.5Z", "M14 4.5H19.5V10H14Z", "M4.5 14H10V19.5H4.5Z", "M14 14H16.5V16.5", "M19.5 14V19.5H14", filled = listOf("M6.5 6.5h1.5v1.5h-1.5Z", "M16 6.5h1.5v1.5h-1.5Z", "M6.5 16h1.5v1.5h-1.5Z"))
    val AlignLeft = lines("Align left", "M4.5 4V20", "M8 7.5H18V10.5H8Z", "M8 13.5H14V16.5H8Z")
    val AlignCentre = lines("Align centres across", "M12 4V20", "M6 7.5H18V10.5H6Z", "M8.5 13.5H15.5V16.5H8.5Z")
    val AlignRight = lines("Align right", "M19.5 4V20", "M6 7.5H16V10.5H6Z", "M10 13.5H16V16.5H10Z")
    val AlignTop = lines("Align top", "M4 4.5H20", "M7.5 8V18H10.5V8Z", "M13.5 8V14H16.5V8Z")
    val AlignMiddle = lines("Align centres down", "M4 12H20", "M7.5 6V18H10.5V6Z", "M13.5 8.5V15.5H16.5V8.5Z")
    val AlignBottom = lines("Align bottom", "M4 19.5H20", "M7.5 6V16H10.5V6Z", "M13.5 10V16H16.5V10Z")
    val SpreadAcross = lines("Distribute across", "M4.5 4V20", "M19.5 4V20", "M10.5 7.5H13.5V16.5H10.5Z")
    val SpreadDown = lines("Distribute down", "M4 4.5H20", "M4 19.5H20", "M7.5 10.5H16.5V13.5H7.5Z")
    val FitFrame = lines("Fit to frame", "M4.5 9V4.5H9", "M15 4.5H19.5V9", "M19.5 15V19.5H15", "M9 19.5H4.5V15", "M8.5 9H15.5V15H8.5Z")
    val FillFrame = lines("Fill frame", "M5 5H19V19H5Z", "M9 15L15 9", "M11.5 9H15V12.5", "M12.5 15H9V11.5")
    val FitText = lines("Fit frame to text", "M5 4.5H19", "M5 19.5H19", "M12 7.5V16.5", "M9.5 10L12 7.5L14.5 10", "M9.5 14L12 16.5L14.5 14")
    val WhiteUnder = lines("White ink under it", "M12 4L20 8.5L12 13L4 8.5Z", "M4 12.5L12 17L20 12.5", "M4 16L12 20.5L20 16")
    val Glue = lines("Glue area", "M5 5H19V19H5Z", "M5 12L12 5", "M5 19L19 5", "M12 19L19 12")
    val WholeGroup = lines("Select the whole group", "M4.5 8V4.5H8", "M16 4.5H19.5V8", "M19.5 16V19.5H16", "M8 19.5H4.5V16", "M9 9H15V15H9Z")
    val Group = lines("Group", "M5 9.5H12.5V17H5Z", "M11.5 6H19V13.5H11.5Z", "M3 3.5H5M3 3.5V5.5M21 3.5H19M21 3.5V5.5M3 20.5H5M3 20.5V18.5M21 20.5H19M21 20.5V18.5")
    val Ungroup = lines("Ungroup", "M4 8H11V15H4Z", "M13 10H20V17H13Z")
    val Field = lines("Insert field", "M9 4.5C7 4.5 7 6 7 8C7 10 6.5 12 4.5 12C6.5 12 7 14 7 16C7 18 7 19.5 9 19.5", "M15 4.5C17 4.5 17 6 17 8C17 10 17.5 12 19.5 12C17.5 12 17 14 17 16C17 18 17 19.5 15 19.5")
    val Parent = lines("Parent page", "M4 5H11V19H4Z", "M13.5 5H20V10.5H13.5Z", "M13.5 13.5H20V19H13.5Z")
}
