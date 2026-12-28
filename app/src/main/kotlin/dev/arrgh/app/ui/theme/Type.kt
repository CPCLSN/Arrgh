package dev.arrgh.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Font di sistema (nessun font scaricato). Titoli pesanti e stretti (spaziatura negativa), etichette spaziate,
 * cifre tabulari. Il "condensato" del mockup richiede un font variabile caricato: con il font di sistema si rinuncia
 * e si compensa con peso e spaziatura.
 */
private val Base = Typography()
private val Sys = FontFamily.Default
private val Heavy = FontWeight.Black
private val ExtraBold = FontWeight.ExtraBold

internal val AppTypography = Typography(
    displayLarge = Base.displayLarge.copy(fontFamily = Sys, fontWeight = Heavy, letterSpacing = (-1.5).sp),
    displayMedium = Base.displayMedium.copy(fontFamily = Sys, fontWeight = Heavy, letterSpacing = (-1.2).sp),
    displaySmall = Base.displaySmall.copy(fontFamily = Sys, fontWeight = Heavy, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1.4).sp),
    headlineLarge = Base.headlineLarge.copy(fontFamily = Sys, fontWeight = Heavy, letterSpacing = (-1.1).sp),
    headlineMedium = Base.headlineMedium.copy(fontFamily = Sys, fontWeight = Heavy, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-1.0).sp),
    headlineSmall = Base.headlineSmall.copy(fontFamily = Sys, fontWeight = Heavy, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.7).sp),
    titleLarge = Base.titleLarge.copy(fontFamily = Sys, fontWeight = ExtraBold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.5).sp),
    titleMedium = Base.titleMedium.copy(fontFamily = Sys, fontWeight = ExtraBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.3).sp),
    titleSmall = Base.titleSmall.copy(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.1).sp),
    bodyLarge = Base.bodyLarge.copy(fontFamily = Sys, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = Base.bodyMedium.copy(fontFamily = Sys, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontFamily = Sys, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.1.sp),
    labelLarge = Base.labelLarge.copy(fontFamily = Sys, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    labelMedium = Base.labelMedium.copy(fontFamily = Sys, fontWeight = FontWeight.Bold, letterSpacing = 0.1.sp),
    labelSmall = Base.labelSmall.copy(fontFamily = Sys, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.4.sp),
)

/** Cifre a larghezza fissa per velocita', percentuali e dimensioni (non "ballano" durante l'aggiornamento). */
internal fun TextStyle.numeric() = copy(fontFeatureSettings = "tnum")

/** Impronte, identificativi tecnici e percorsi. */
internal fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace, letterSpacing = 0.sp)

/** Etichetta "sovratitolo": maiuscolo spaziato (usare con testo gia' in maiuscolo). */
internal fun TextStyle.overline() = copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)

/** Cifre grandi dei riepiloghi (velocita', totali). */
internal fun TextStyle.bigNumber() = copy(fontWeight = Heavy, letterSpacing = (-1.2).sp, fontFeatureSettings = "tnum")
