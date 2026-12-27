package com.allniteco.nitelm.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** A shared 24 dp line icon family with rounded strokes and joins. */
internal object NiteIcons {
    private fun line(name: String, path: String, mirror: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
            addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()

    val Menu by lazy { line("Menu", "M4 9H20 M4 15H14") }
    val ArrowBack by lazy { line("ArrowBack", "M20 12H4 M11 5L4 12L11 19", mirror = true) }
    val Send by lazy { line("Send", "M12 20V4 M5 11L12 4L19 11") }
    val Edit by lazy { line("Edit", "M4 16V20H8L20 8L16 4Z M13 7L17 11") }
    val Home by lazy { line("Home", "M3 11L12 4L21 11 M5 10V20H10V15H14V20H19V10") }
    val Apps by lazy { line("Apps", "M10.5 7.5A3 3 0 1 1 4.5 7.5A3 3 0 1 1 10.5 7.5 M19.5 7.5A3 3 0 1 1 13.5 7.5A3 3 0 1 1 19.5 7.5 M10.5 16.5A3 3 0 1 1 4.5 16.5A3 3 0 1 1 10.5 16.5 M19.5 16.5A3 3 0 1 1 13.5 16.5A3 3 0 1 1 19.5 16.5") }
    val MoreHorizontal by lazy { line("MoreHorizontal", "M5 12H5.1 M12 12H12.1 M19 12H19.1") }
    val MoreVert by lazy { line("MoreVert", "M12 5H12.1 M12 12H12.1 M12 19H12.1") }
    val Add by lazy { line("Add", "M5 12H19 M12 5V19") }
    val Close by lazy { line("Close", "M6 6L18 18 M18 6L6 18") }
    val Pause by lazy { line("Pause", "M8 5V19 M16 5V19") }
    val Photo by lazy { line("Photo", "M3 4H21V20H3Z M3 17L9 11L14 16L17 13L21 17 M17 8.5A1.5 1.5 0 1 1 14 8.5A1.5 1.5 0 1 1 17 8.5") }
    val Play by lazy { line("Play", "M7 4.5L19 12L7 19.5Z") }
    val Stop by lazy { line("Stop", "M6 6H18V18H6Z") }
    val Voice by lazy { line("Voice", "M4 10V14 M8 7V17 M12 4V20 M16 7V17 M20 10V14") }
    val Captions by lazy { line("Captions", "M6 4H18Q22 4 22 8V16Q22 20 18 20H6Q2 20 2 16V8Q2 4 6 4Z M10 10A2.5 3 0 1 0 10 14 M18 10A2.5 3 0 1 0 18 14") }
    val MicOff by lazy { line("MicOff", "M9 5A3 3 0 0 1 15 5V11A3 3 0 0 1 9 11Z M5 10V11A7 7 0 0 0 19 11V10 M12 18V21 M9 21H15 M4 4L20 20") }
    val Search by lazy { line("Search", "M18 11A7 7 0 1 1 4 11A7 7 0 1 1 18 11 M16 16L21 21") }
    val CheckCircle by lazy { line("CheckCircle", "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12 M7 12L10.5 15.5L17 9") }
    val ChevronRight by lazy { line("ChevronRight", "M9 6L15 12L9 18", mirror = true) }
    val ExpandMore by lazy { line("ExpandMore", "M5 9L12 16L19 9") }
    val ArrowDownward by lazy { line("ArrowDownward", "M12 4V20 M5 13L12 20L19 13") }
    val AttachFile by lazy { line("AttachFile", "M8 13L14 7A2 2 0 0 1 17 10L9 18A4 4 0 0 1 3 12L13 2A5 5 0 0 1 20 9L10 19") }
    val ChatBubbleOutline by lazy { line("ChatBubbleOutline", "M7 18L3 21V7Q3 4 6 4H18Q21 4 21 7V15Q21 18 18 18Z") }
    val AccountTree by lazy { line("AccountTree", "M9 3H15V9H9Z M4 15H9V21H4Z M15 15H20V21H15Z M12 9V12 M6.5 15V12H17.5V15") }
    val BatteryStd by lazy { line("BatteryStd", "M3 7H19V17H3Z M22 10V14 M6 10V14 M9 10V14") }
    val Bolt by lazy { line("Bolt", "M13 2L5 13H11L11 22L19 11H13Z") }
    val BookmarkBorder by lazy { line("BookmarkBorder", "M6 4H18V21L12 17L6 21Z") }
    val Build by lazy { line("Build", "M14 7L17 10L21 6Q22 13 16 14L8 22L4 18L12 10Q11 4 18 3Z") }
    val CameraAlt by lazy { line("CameraAlt", "M3 7H7L9 4H15L17 7H21V20H3Z M16 13A4 4 0 1 1 8 13A4 4 0 1 1 16 13") }
    val Checklist by lazy { line("Checklist", "M3 6L5 8L8 4 M11 6H21 M3 12L5 14L8 10 M11 12H21 M3 18L5 20L8 16 M11 18H21") }
    val CloudOff by lazy { line("CloudOff", "M5 5L20 20 M8 8Q10 3 15 5Q18 6 18 9Q22 9 22 13Q22 16 19 16 M15 17H6Q2 17 2 13Q2 10 5 10") }
    val Computer by lazy { line("Computer", "M3 4H21V16H3Z M12 16V20 M8 20H16") }
    val ContentCopy by lazy { line("ContentCopy", "M8 8H20V21H8Z M16 4H4V17") }
    val DeleteOutline by lazy { line("DeleteOutline", "M4 6H20 M9 6V3H15V6 M6 6L7 21H17L18 6 M10 10V17 M14 10V17") }
    val Description by lazy { line("Description", "M5 3H14L19 8V21H5Z M14 3V8H19 M8 13H16 M8 17H16") }
    val DeveloperBoard by lazy { line("DeveloperBoard", "M3 4H21V20H3Z M7 8H14V16H7Z M17 9H18 M17 13H18") }
    val Download by lazy { line("Download", "M12 3V15 M7 10L12 15L17 10 M4 16V21H20V16") }
    val FileOpen by lazy { line("FileOpen", "M6 3H14L19 8V12 M6 3V21H12 M14 3V8H19 M15 17H21 M18 14L21 17L18 20") }
    val Folder by lazy { line("Folder", "M3 5H9L11 8H21V20H3Z") }
    val History by lazy { line("History", "M3 12A9 9 0 1 1 5.6 18.4 M3 7V12H8 M12 7V12L15 14") }
    val Info by lazy { line("Info", "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12 M12 11V17 M12 7H12.1") }
    val Language by lazy { line("Language", "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12 M12 2C6 7 6 17 12 22C18 17 18 7 12 2 M2 12H22") }
    val Layers by lazy { line("Layers", "M3 8L12 3L21 8L12 13Z M3 12L12 17L21 12 M3 16L12 21L21 16") }
    val Lightbulb by lazy { line("Lightbulb", "M9 18V16Q5 13 5 9A7 7 0 0 1 19 9Q19 13 15 16V18Z M10 22H14") }
    val Memory by lazy { line("Memory", "M6 6H18V18H6Z M9 9H15V15H9Z M9 3V6 M15 3V6 M9 18V21 M15 18V21 M3 9H6 M3 15H6 M18 9H21 M18 15H21") }
    val Mic by lazy { line("Mic", "M9 5A3 3 0 0 1 15 5V11A3 3 0 0 1 9 11Z M5 10V11A7 7 0 0 0 19 11V10 M12 18V21 M9 21H15") }
    val MotionPhotosOff by lazy { line("MotionPhotosOff", "M5 5L20 20 M10 4A8 8 0 0 1 20 14 M16 20A8 8 0 0 1 4 10") }
    val Palette by lazy { line("Palette", "M12 3A9 9 0 1 0 12 21Q15 21 14 18Q13 16 16 16H18Q21 16 21 12A9 9 0 0 0 12 3 M7 11H7.1 M10 7H10.1 M15 7H15.1 M17 11H17.1") }
    val PersonOutline by lazy { line("PersonOutline", "M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7 M4 21V19Q4 14 12 14Q20 14 20 19V21Z") }
    val PhoneAndroid by lazy { line("PhoneAndroid", "M7 3H17V21H7Z M11 18H13") }
    val PushPin by lazy { line("PushPin", "M9 4H15 M10 4V10L7 14H17L14 10V4 M12 14V21") }
    val ReadAloud by lazy { line("ReadAloud", "M4 9H8L13 5V19L8 15H4Z M16 9Q18 12 16 15 M18.5 6.5Q22.5 12 18.5 17.5") }
    /** A ring of dashes: a chat that does not stay. */
    val Refresh by lazy { line("Refresh", "M20 8A9 9 0 1 0 20 16 M20 4V9H15") }
    val Science by lazy { line("Science", "M9 3H15 M10 3V10L4 20Q4 21 5 21H19Q20 21 20 20L14 10V3 M8 15H16") }
    val Share by lazy { line("Share", "M12 15V3 M8 7L12 3L16 7 M5 10V21H19V10") }
    val Shield by lazy { line("Shield", "M12 3L20 6V11Q20 17 12 21Q4 17 4 11V6Z M8 12L11 15L16 10") }
    val Speed by lazy { line("Speed", "M4 19A9 9 0 1 1 20 19Z M12 15L16 10") }
    val Storage by lazy { line("Storage", "M4 5H20V11H4Z M4 14H20V20H4Z M7 8H7.1 M7 17H7.1") }
    val Storefront by lazy { line("Storefront", "M4 10L6 4H18L20 10 M4 10Q6 14 8 10Q10 14 12 10Q14 14 16 10Q18 14 20 10 M6 12V21H18V12 M10 21V16H14V21") }
    val SubdirectoryArrowRight by lazy { line("SubdirectoryArrowRight", "M5 4V15H20 M15 10L20 15L15 20", mirror = true) }
    val Thermostat by lazy { line("Thermostat", "M10 5A2 2 0 0 1 14 5V14A4 4 0 1 1 10 14Z M12 11V17") }
    val Tune by lazy { line("Tune", "M4 7H20 M4 12H20 M4 17H20 M8 5V9 M16 10V14 M10 15V19") }
    val VisibilityOff by lazy { line("VisibilityOff", "M3 3L21 21 M7 7Q4 9 2 12Q6 18 12 18Q15 18 17 17 M10 6Q16 5 22 12Q21 14 19 15") }
}
