package dev.arrgh.app.ui.theme

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.luminance

/**
 * Tema dell'app: segue il tema di sistema (chiaro/scuro).
 * [dynamic] = colori Material You presi dallo sfondo (opzione nelle impostazioni); i colori di stato restano quelli della palette.
 */
/** Stile scelto nelle impostazioni: Notte (predefinito, tinte per servizio), Bandiera nera (nero e oro), colori dallo sfondo. */
enum class AppStyle(val key: String, val label: String) {
    NOTTE("notte", tr(R.string.t_notte_00b5)), BANDIERA("bandiera", tr(R.string.t_bandiera_nera_5adb)), DINAMICO("dinamico", tr(R.string.t_colori_dallo_sfondo_9ca8));
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: NOTTE }
}

@Composable
fun ArrghTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = false, style: AppStyle = if (dynamic) AppStyle.DINAMICO else AppStyle.BANDIERA, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = when (style) {
        AppStyle.DINAMICO -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        AppStyle.NOTTE -> if (dark) NotteDark else NebbiaLight
        AppStyle.BANDIERA -> if (dark) DarkColors else LightColors
    }
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

object ArrghTheme {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current
    /** Tinta della sezione (o colore di marca). Nel chiaro va scurita per reggere come testo: vedi [tintInk]. */
    val tint: androidx.compose.ui.graphics.Color
        @Composable get() = LocalTint.current.takeOrElse { LocalStatusColors.current.brand }
    val tintInk: androidx.compose.ui.graphics.Color
        @Composable get() = if (LocalStatusColors.current.dark) tint else androidx.compose.ui.graphics.lerp(tint, androidx.compose.ui.graphics.Color.Black, 0.45f)
    /** Colore del testo sopra un riempimento di tinta: scuro appena la tinta è abbastanza chiara (contrasto migliore del bianco sopra luminanza ~0.18). */
    val onTint: androidx.compose.ui.graphics.Color
        @Composable get() = if (tint.luminance() > 0.18f) androidx.compose.ui.graphics.Color(0xFF14110A) else androidx.compose.ui.graphics.Color.White
}
