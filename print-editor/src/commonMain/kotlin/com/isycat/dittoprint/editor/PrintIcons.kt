package com.isycat.dittoprint.editor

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
    val Printer = lines("Printer", "M7 8.5V4H17V8.5", "M7 17H4.5V8.5H19.5V17H17", "M7 13.5H17V20H7Z")
    val Number = lines("Number", "M9.5 4.5L7.5 19.5", "M16.5 4.5L14.5 19.5", "M5 9.5H19.5", "M4.5 14.5H19")
    val Merge = lines("Data merge", "M4 5H20V19H4Z", "M4 9.5H20", "M9.5 9.5V19", "M4 14.25H20")
    val Sliders = lines("Settings", "M4 7H10", "M14 7H20", "M4 12H7", "M11 12H20", "M4 17H13", "M17 17H20", "M12 5V9", "M9 10V14", "M15 15V19")
    val Parent = lines("Parent page", "M4 5H11V19H4Z", "M13.5 5H20V10.5H13.5Z", "M13.5 13.5H20V19H13.5Z")
}
