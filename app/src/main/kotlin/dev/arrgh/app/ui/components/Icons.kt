package dev.arrgh.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.unit.dp

/*
 * Set di icone proprio dell'app: tratto 1.8 su griglia 24, estremita' arrotondate.
 * Disegnate qui (nessuna dipendenza, nessun asset esterno) per avere un linguaggio visivo unico e coerente.
 */

private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) { moveTo(x1, y1); lineTo(x2, y2) }
private fun PathBuilder.poly(vararg p: Float, closed: Boolean = false) {
    moveTo(p[0], p[1]); var i = 2
    while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }
    if (closed) close()
}
private fun PathBuilder.rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
    moveTo(l + rad, t); lineTo(r - rad, t); arcTo(rad, rad, 0f, false, true, r, t + rad)
    lineTo(r, b - rad); arcTo(rad, rad, 0f, false, true, r - rad, b)
    lineTo(l + rad, b); arcTo(rad, rad, 0f, false, true, l, b - rad)
    lineTo(l, t + rad); arcTo(rad, rad, 0f, false, true, l + rad, t); close()
}
private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy); arcTo(r, r, 0f, true, true, cx + r, cy); arcTo(r, r, 0f, true, true, cx - r, cy); close()
}

private fun icon(name: String, mirror: Boolean = false, fill: (PathBuilder.() -> Unit)? = null, stroke: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
        addPath(PathData(stroke), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        if (fill != null) addPath(PathData(fill), fill = SolidColor(Color.Black))
    }.build()

object YIcons {
    val Download = icon("download") { poly(4f, 14f, 4f, 19f, 20f, 19f, 20f, 14f); line(12f, 4f, 12f, 14.5f); poly(7.5f, 10f, 12f, 14.5f, 16.5f, 10f) }
    val Upload = icon("upload") { poly(4f, 14f, 4f, 19f, 20f, 19f, 20f, 14f); line(12f, 15f, 12f, 4.5f); poly(7.5f, 9f, 12f, 4.5f, 16.5f, 9f) }
    val ArrowDown = icon("arrowDown") { line(12f, 5f, 12f, 19f); poly(6.5f, 13.5f, 12f, 19f, 17.5f, 13.5f) }
    val ArrowUp = icon("arrowUp") { line(12f, 19f, 12f, 5f); poly(6.5f, 10.5f, 12f, 5f, 17.5f, 10.5f) }
    val Movie = icon("movie") {
        rrect(3f, 5f, 21f, 19f, 2f); line(7.5f, 5f, 7.5f, 19f); line(16.5f, 5f, 16.5f, 19f)
        line(3f, 9.7f, 7.5f, 9.7f); line(3f, 14.3f, 7.5f, 14.3f); line(16.5f, 9.7f, 21f, 9.7f); line(16.5f, 14.3f, 21f, 14.3f)
    }
    val Tv = icon("tv") { rrect(3f, 7f, 21f, 18f, 2f); line(9f, 21f, 15f, 21f); poly(8.5f, 3f, 12f, 7f, 15.5f, 3f) }
    val Calendar = icon("calendar", fill = { circle(8f, 14f, 1.2f); circle(12f, 14f, 1.2f); circle(16f, 14f, 1.2f) }) {
        rrect(3.5f, 5f, 20.5f, 20.5f, 2.5f); line(3.5f, 9.8f, 20.5f, 9.8f); line(8f, 3f, 8f, 7f); line(16f, 3f, 16f, 7f)
    }
    val Live = icon("live") { circle(12f, 12f, 9f); poly(10f, 8.5f, 15.5f, 12f, 10f, 15.5f, closed = true) }
    val Settings = icon("settings") {
        line(4f, 7f, 8f, 7f); circle(10f, 7f, 2f); line(12f, 7f, 20f, 7f)
        line(4f, 12f, 14f, 12f); circle(16f, 12f, 2f); line(18f, 12f, 20f, 12f)
        line(4f, 17f, 6f, 17f); circle(8f, 17f, 2f); line(10f, 17f, 20f, 17f)
    }
    val Explore = icon("explore", fill = { poly(15.8f, 8.2f, 13.3f, 13.3f, 8.2f, 15.8f, 10.7f, 10.7f, closed = true) }) { circle(12f, 12f, 9f) }
    val Search = icon("search") { circle(10.5f, 10.5f, 6f); line(15f, 15f, 20f, 20f) }
    val Add = icon("add") { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
    val Close = icon("close") { line(6.5f, 6.5f, 17.5f, 17.5f); line(17.5f, 6.5f, 6.5f, 17.5f) }
    val Back = icon("back", mirror = true) { line(19f, 12f, 5f, 12f); poly(11f, 6f, 5f, 12f, 11f, 18f) }
    val ChevronRight = icon("chevronRight", mirror = true) { poly(9.5f, 6f, 15.5f, 12f, 9.5f, 18f) }
    val More = icon("more", fill = { circle(12f, 5.5f, 1.7f); circle(12f, 12f, 1.7f); circle(12f, 18.5f, 1.7f) }) {}
    val Play = icon("play") { poly(8f, 5f, 19f, 12f, 8f, 19f, closed = true) }
    val Pause = icon("pause") { rrect(6.5f, 5f, 10f, 19f, 1f); rrect(14f, 5f, 17.5f, 19f, 1f) }
    val Stop = icon("stop", fill = { rrect(6.5f, 6.5f, 17.5f, 17.5f, 2f) }) {}
    val Delete = icon("delete") {
        line(4f, 6.5f, 20f, 6.5f); poly(9f, 6.5f, 9.6f, 4f, 14.4f, 4f, 15f, 6.5f)
        poly(6f, 6.5f, 7f, 20f, 17f, 20f, 18f, 6.5f); line(10f, 10.5f, 10f, 16.5f); line(14f, 10.5f, 14f, 16.5f)
    }
    val Edit = icon("edit") { poly(4f, 20f, 4.6f, 16f, 15.5f, 5.1f, 18.9f, 8.5f, 8f, 19.4f, closed = true); line(13.2f, 7.4f, 16.6f, 10.8f) }
    val Refresh = icon("refresh") {
        moveTo(18.3f, 8.5f); arcTo(7f, 7f, 0f, true, false, 19f, 13f)
        poly(18.6f, 3.8f, 18.4f, 8.6f, 13.7f, 8.4f)
    }
    val Check = icon("check") { poly(5f, 12.5f, 10f, 17.5f, 19f, 7f) }
    val CheckCircle = icon("checkCircle") { circle(12f, 12f, 9f); poly(8f, 12.3f, 11f, 15.3f, 16.2f, 9.5f) }
    val Warning = icon("warning", fill = { circle(12f, 16.6f, 1.15f) }) {
        poly(12f, 3.8f, 21f, 19.5f, 3f, 19.5f, closed = true); line(12f, 9.5f, 12f, 13.4f)
    }
    val Error = icon("error", fill = { circle(12f, 16.2f, 1.15f) }) { circle(12f, 12f, 9f); line(12f, 7.5f, 12f, 12.6f) }
    val Info = icon("info", fill = { circle(12f, 7.9f, 1.15f) }) { circle(12f, 12f, 9f); line(12f, 11f, 12f, 16.5f) }
    val Block = icon("block") { circle(12f, 12f, 9f); line(5.7f, 5.7f, 18.3f, 18.3f) }
    val Lock = icon("lock", fill = { circle(12f, 15.3f, 1.4f) }) {
        rrect(5f, 10.5f, 19f, 20.5f, 2.5f); moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 16f, 7.5f); lineTo(16f, 10.5f)
    }
    val Storage = icon("storage", fill = { circle(17f, 16.3f, 1.1f) }) { rrect(3f, 13f, 21f, 19.5f, 2f); poly(3.4f, 13f, 6f, 5f, 18f, 5f, 20.6f, 13f) }
    val Gauge = icon("gauge", fill = { circle(12f, 16f, 1.5f) }) {
        moveTo(3.5f, 17f); arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 17f); line(12f, 16f, 8f, 11.5f)
    }
    val Clock = icon("clock") { circle(12f, 12f, 9f); poly(12f, 7f, 12f, 12f, 15.5f, 14f) }
    val Server = icon("server", fill = { circle(7.5f, 7.25f, 1.1f); circle(7.5f, 16.75f, 1.1f) }) {
        rrect(3.5f, 4f, 20.5f, 10.5f, 2f); rrect(3.5f, 13.5f, 20.5f, 20f, 2f)
    }
    val Key = icon("key") { circle(8f, 15f, 4f); line(10.9f, 12.1f, 19f, 4f); line(16f, 7f, 18.5f, 9.5f); line(13.6f, 9.4f, 15.6f, 11.4f) }
    val Shield = icon("shield") {
        moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f); curveTo(19.5f, 16f, 16.3f, 19.3f, 12f, 21f)
        curveTo(7.7f, 19.3f, 4.5f, 16f, 4.5f, 11.5f); lineTo(4.5f, 6f); close(); poly(8.6f, 12f, 11f, 14.4f, 15.6f, 9.8f)
    }
    val Folder = icon("folder") { poly(3.5f, 6.5f, 9.5f, 6.5f, 11.5f, 8.5f, 20.5f, 8.5f, 20.5f, 18.5f, 3.5f, 18.5f, closed = true) }
    val Person = icon("person") { circle(12f, 8f, 3.8f); moveTo(4.5f, 20f); curveTo(5.5f, 15f, 18.5f, 15f, 19.5f, 20f) }
    val Magnet = icon("magnet") {
        moveTo(6.5f, 4f); lineTo(6.5f, 12f); arcTo(5.5f, 5.5f, 0f, false, false, 17.5f, 12f); lineTo(17.5f, 4f)
        moveTo(10.5f, 4f); lineTo(10.5f, 12f); arcTo(1.5f, 1.5f, 0f, false, false, 13.5f, 12f); lineTo(13.5f, 4f)
        line(6.5f, 4f, 10.5f, 4f); line(13.5f, 4f, 17.5f, 4f); line(6.5f, 8f, 10.5f, 8f); line(13.5f, 8f, 17.5f, 8f)
    }
    val File = icon("file") { poly(6f, 3f, 14f, 3f, 19f, 8f, 19f, 21f, 6f, 21f, closed = true); poly(14f, 3f, 14f, 8f, 19f, 8f) }
    val Transcode = icon("transcode") {
        line(4f, 8f, 17f, 8f); poly(13.5f, 4.5f, 17f, 8f, 13.5f, 11.5f); line(20f, 16f, 7f, 16f); poly(10.5f, 12.5f, 7f, 16f, 10.5f, 19.5f)
    }
    val Power = icon("power") { moveTo(7f, 6.3f); arcTo(7.5f, 7.5f, 0f, true, false, 17f, 6.3f); line(12f, 3f, 12f, 11f) }
    val Pulse = icon("pulse") { poly(3f, 12f, 7f, 12f, 10f, 5f, 14f, 19f, 17f, 12f, 21f, 12f) }
    val Eye = icon("eye") {
        moveTo(2.5f, 12f); curveTo(5f, 7f, 9f, 5f, 12f, 5f); curveTo(15f, 5f, 19f, 7f, 21.5f, 12f)
        curveTo(19f, 17f, 15f, 19f, 12f, 19f); curveTo(9f, 19f, 5f, 17f, 2.5f, 12f); close(); circle(12f, 12f, 3f)
    }
    val EyeOff = icon("eyeOff") {
        moveTo(2.5f, 12f); curveTo(5f, 7f, 9f, 5f, 12f, 5f); curveTo(15f, 5f, 19f, 7f, 21.5f, 12f)
        curveTo(19f, 17f, 15f, 19f, 12f, 19f); curveTo(9f, 19f, 5f, 17f, 2.5f, 12f); close(); line(4f, 4f, 20f, 20f)
    }
    val List = icon("list", fill = { circle(4.5f, 6.5f, 1.2f); circle(4.5f, 12f, 1.2f); circle(4.5f, 17.5f, 1.2f) }) {
        line(8.5f, 6.5f, 20f, 6.5f); line(8.5f, 12f, 20f, 12f); line(8.5f, 17.5f, 20f, 17.5f)
    }
    val Palette = icon("palette", fill = { moveTo(12f, 3f); arcTo(9f, 9f, 0f, false, true, 12f, 21f); close() }) { circle(12f, 12f, 9f) }
    val Users = icon("users") {
        circle(9f, 8.5f, 3.3f); moveTo(3f, 19.5f); curveTo(3.8f, 15f, 14.2f, 15f, 15f, 19.5f)
        moveTo(15.5f, 5.4f); arcTo(3.3f, 3.3f, 0f, false, true, 15.5f, 11.6f); moveTo(17.5f, 14.8f); curveTo(19.5f, 15.5f, 20.6f, 17.2f, 21f, 19.5f)
    }

    /** Marchio dell'app: una "Y" il cui gambo e' una freccia di download che arriva su un vassoio. */
    val Menu = icon("menu") { line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 20f, 17f) }
    val Mark = icon("mark") { line(6.5f, 3.5f, 12f, 10f); line(17.5f, 3.5f, 12f, 10f); line(12f, 10f, 12f, 18f); poly(8.6f, 14.6f, 12f, 18f, 15.4f, 14.6f); line(6f, 21f, 18f, 21f) }
}
