package dev.arrgh.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Raggi "Luce di sala": 8 / 12 / 18 / 26 / 34. Il "pieno" (pillola) non sta in uno slot di Shapes
 * (dialoghi e menu li usano): si usa [Radii.full] esplicitamente su chip, pulsanti e campi di ricerca.
 */
internal val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

object Radii {
    val xs = RoundedCornerShape(8.dp)
    val s = RoundedCornerShape(12.dp)
    val m = RoundedCornerShape(18.dp)
    val l = RoundedCornerShape(26.dp)
    val full = CircleShape
}

/** Scala unica delle spaziature: usare solo questi valori. */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** Margine laterale delle schermate. */
    val screen = 16.dp
    /** Area di tocco minima. */
    val touch = 48.dp
}
