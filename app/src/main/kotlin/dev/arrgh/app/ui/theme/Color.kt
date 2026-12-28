package dev.arrgh.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Palette "Bandiera nera": come l'icona (nave in bottiglia, stencil bianco su nero puro), il fondo e' nero puro
 * e i grigi sono neutri, senza tinta: il colore lo porta la locandina (sfondo sfocato) e un solo accento di marca,
 * l'Oro dei dobloni (#FFC93C), il bottino: azione primaria, selezione e dati "vivi". Il tema chiaro e' "pergamena"
 * (carta appena calda, inchiostro quasi nero): li' l'oro non regge come testo, quindi resta solo riempimento
 * (contenitore, alone, interruttori) e il primario si inverte (inchiostro con scritta oro); l'accento come testo
 * diventa inchiostro, come una scritta a stampino.
 * I colori semantici (ok/in corso/attenzione/errore) sono sempre accompagnati da pallino + parola: mai solo colore.
 * "Attenzione" e' arancio (non ambra) per non confondersi con l'oro.
 * Contrasti verificati (WCAG AA >= 4.5:1 per il testo), chip = colore al 14% (scuro) / 12% (chiaro) sopra la superficie:
 * - scuro: testo 19.3 su fondo, 14.2 su Surf3; testo secondario 7.5 e terziario 4.7 su Surf3; oro 13.7 su fondo,
 *   10.1 su Surf3; scritta su oro 12.0; stati su fondo 7.2-12.2, sui propri chip >= 4.9 (errore su Surf2);
 *   badge in nero su ok/in corso 12.2/8.6.
 * - chiaro: testo 17.9 su fondo; secondario 8.1; contorno 5.4 su Surf e 4.5 su SurfHighest; oro su inchiostro 12.8;
 *   testo sull'alone oro 16.6; stati su fondo 5.5-7.1, sui propri chip >= 4.6.
 */

// Scuro (tema principale)
internal val Ink = Color(0xFF000000)
private val D_Surf1 = Color(0xFF111111)
private val D_Surf2 = Color(0xFF1A1A1A)
private val D_Surf3 = Color(0xFF242424)
private val D_Surf4 = Color(0xFF2E2E2E)
private val D_Low = Color(0xFF0A0A0A)
private val D_On = Color(0xFFF5F5F5)
private val D_OnVar = Color(0xFFB4B4B4)
private val D_Tx3 = Color(0xFF8E8E8E)
private val D_OutlineVar = Color(0xFF2C2C2C)
internal val Gold = Color(0xFFFFC93C)
internal val OnGold = Color(0xFF1A1300)
private val D_GoldDeep = Color(0xFF7A5A00)
private val D_Secondary = Color(0xFFB4B4B4)
private val D_OnSecondary = Color(0xFF111111)
private val D_SecondaryCont = Color(0xFF242424)
private val D_OnSecondaryCont = Color(0xFFF5F5F5)
private val D_Error = Color(0xFFFF6170)
private val D_OnError = Color(0xFF2A0509)
private val D_ErrorCont = Color(0xFF4A1820)
private val D_OnErrorCont = Color(0xFFFFDADD)

// Chiaro ("pergamena")
private val L_Bg = Color(0xFFF5F4F0)
private val L_Lowest = Color(0xFFFFFFFF)
private val L_Low = Color(0xFFEFEEE9)
private val L_Surf = Color(0xFFEBEAE4)
private val L_SurfHigh = Color(0xFFE4E3DC)
private val L_SurfHighest = Color(0xFFD9D8D0)
private val L_On = Color(0xFF0B0B0A)
private val L_OnVar = Color(0xFF4A4A46)
private val L_Outline = Color(0xFF5F5E59)
private val L_OutlineVar = Color(0xFFD3D2CA)
private val L_Primary = Color(0xFF0B0B0A)
private val L_Secondary = Color(0xFF4A4A46)
private val L_SecondaryCont = Color(0xFFE4E3DC)
private val L_Error = Color(0xFFB0263A)
private val L_ErrorCont = Color(0xFFFBDDE0)
private val L_OnErrorCont = Color(0xFF410A12)

internal val DarkColors = darkColorScheme(
    primary = Gold, onPrimary = OnGold, primaryContainer = Gold, onPrimaryContainer = OnGold,
    inversePrimary = D_GoldDeep,
    secondary = D_Secondary, onSecondary = D_OnSecondary, secondaryContainer = D_SecondaryCont, onSecondaryContainer = D_OnSecondaryCont,
    tertiary = D_Secondary, onTertiary = D_OnSecondary, tertiaryContainer = D_SecondaryCont, onTertiaryContainer = D_OnSecondaryCont,
    background = Ink, onBackground = D_On, surface = Ink, onSurface = D_On,
    surfaceVariant = D_Surf3, onSurfaceVariant = D_OnVar, surfaceTint = Gold,
    inverseSurface = D_On, inverseOnSurface = D_Surf1,
    error = D_Error, onError = D_OnError, errorContainer = D_ErrorCont, onErrorContainer = D_OnErrorCont,
    outline = D_Tx3, outlineVariant = D_OutlineVar, scrim = Color.Black,
    surfaceBright = D_Surf4, surfaceDim = Ink,
    surfaceContainerLowest = Ink, surfaceContainerLow = D_Low, surfaceContainer = D_Surf1,
    surfaceContainerHigh = D_Surf2, surfaceContainerHighest = D_Surf3,
)

internal val LightColors = lightColorScheme(
    primary = L_Primary, onPrimary = Gold, primaryContainer = Gold, onPrimaryContainer = OnGold,
    inversePrimary = Gold,
    secondary = L_Secondary, onSecondary = Color.White, secondaryContainer = L_SecondaryCont, onSecondaryContainer = L_On,
    tertiary = L_Secondary, onTertiary = Color.White, tertiaryContainer = L_SecondaryCont, onTertiaryContainer = L_On,
    background = L_Bg, onBackground = L_On, surface = L_Bg, onSurface = L_On,
    surfaceVariant = L_SurfHigh, onSurfaceVariant = L_OnVar, surfaceTint = L_Primary,
    inverseSurface = Color(0xFF1A1A1A), inverseOnSurface = Color(0xFFF5F5F5),
    error = L_Error, onError = Color.White, errorContainer = L_ErrorCont, onErrorContainer = L_OnErrorCont,
    outline = L_Outline, outlineVariant = L_OutlineVar, scrim = Color.Black,
    surfaceBright = L_Lowest, surfaceDim = L_SurfHighest,
    surfaceContainerLowest = L_Lowest, surfaceContainerLow = L_Low, surfaceContainer = L_Lowest,
    surfaceContainerHigh = L_Surf, surfaceContainerHighest = L_SurfHigh,
)

/**
 * Colori di stato. Restano quelli della palette anche con i colori dinamici, perche' devono restare riconoscibili.
 * [brand]/[onBrand]: riempimento di marca (oro) per selezione e dati vivi; [movie]: categoria "film" (solo calendario/grafici);
 * [glassAlpha]/[lineAlpha]: velature delle card in vetro e dei bordi, applicate a onSurface (funzionano anche nel chiaro).
 */
@Immutable
data class StatusColors(val ok: Color, val active: Color, val warn: Color, val error: Color, val neutral: Color, val accent: Color, val containerAlpha: Float,
                        val brand: Color = Gold, val onBrand: Color = OnGold, val movie: Color = Color(0xFFF08BD0),
                        val glassAlpha: Float = 0.05f, val lineAlpha: Float = 0.08f, val ambientAlpha: Float = 0.6f, val dark: Boolean = true,
                        /** Oro usabile come testo/segno sottile: oro pieno sul nero, oro scuro (#7A5A00, 6:1) sulla pergamena. */
                        val brandInk: Color = Gold)

internal val DarkStatus = StatusColors(
    ok = Color(0xFF4ADE9B), active = Color(0xFF62A8FF), warn = Color(0xFFFF9A4A), error = D_Error,
    neutral = Color(0xFF9C9C9C), accent = Gold, containerAlpha = 0.14f,
)
internal val LightStatus = StatusColors(
    ok = Color(0xFF0B7148), active = Color(0xFF1A5296), warn = Color(0xFF9A4F00), error = L_Error,
    neutral = Color(0xFF5F5E59), accent = L_On, containerAlpha = 0.12f,
    movie = Color(0xFF8E2C6E), glassAlpha = 0.03f, lineAlpha = 0.10f, ambientAlpha = 0.25f, dark = false, brandInk = Color(0xFF7A5A00),
)

val LocalStatusColors = staticCompositionLocalOf { DarkStatus }


/*
 * Tema "Notte" (predefinito dal restyle A+C): fondo grigio-blu notturno invece del nero puro, cosi' gradienti e luce delle
 * locandine si vedono; superfici leggermente bluastre. L'accento cambia con la sezione (tinta del servizio, stile nzb360):
 * Download viola (Transmission), Film ambra (Radarr), Serie azzurro (Sonarr), Cerca arancio (Prowlarr), Richieste lilla
 * (Seerr), Plex arancio Plex, Uscite indaco; la Plancia resta oro, il colore della marca.
 * Il chiaro "Nebbia" e' freddo e pulito; l'oro resta solo come riempimento.
 */
private val N_Bg = Color(0xFF111218)
private val N_Low = Color(0xFF14151C)
private val N_Surf1 = Color(0xFF1A1C24)
private val N_Surf2 = Color(0xFF21242D)
private val N_Surf3 = Color(0xFF292C37)
private val N_Surf4 = Color(0xFF333743)
private val N_On = Color(0xFFF1F2F7)
private val N_OnVar = Color(0xFFB2B6C4)
private val N_Tx3 = Color(0xFF878C9C)
private val N_OutlineVar = Color(0xFF2B2E3A)

internal val NotteDark = darkColorScheme(
    primary = Gold, onPrimary = OnGold, primaryContainer = Gold, onPrimaryContainer = OnGold, inversePrimary = Color(0xFF7A5A00),
    secondary = N_OnVar, onSecondary = N_Surf1, secondaryContainer = N_Surf3, onSecondaryContainer = N_On,
    tertiary = N_OnVar, onTertiary = N_Surf1, tertiaryContainer = N_Surf3, onTertiaryContainer = N_On,
    background = N_Bg, onBackground = N_On, surface = N_Bg, onSurface = N_On,
    surfaceVariant = N_Surf3, onSurfaceVariant = N_OnVar, surfaceTint = Gold,
    inverseSurface = N_On, inverseOnSurface = N_Surf1,
    error = Color(0xFFFF6170), onError = Color(0xFF2A0509), errorContainer = Color(0xFF4A1820), onErrorContainer = Color(0xFFFFDADD),
    outline = N_Tx3, outlineVariant = N_OutlineVar, scrim = Color.Black,
    surfaceBright = N_Surf4, surfaceDim = N_Bg,
    surfaceContainerLowest = N_Bg, surfaceContainerLow = N_Low, surfaceContainer = N_Surf1,
    surfaceContainerHigh = N_Surf2, surfaceContainerHighest = N_Surf3,
)

private val F_Bg = Color(0xFFF3F4F8)
internal val NebbiaLight = lightColorScheme(
    primary = Color(0xFF14151C), onPrimary = Gold, primaryContainer = Gold, onPrimaryContainer = OnGold, inversePrimary = Gold,
    secondary = Color(0xFF4A4E5C), onSecondary = Color.White, secondaryContainer = Color(0xFFE3E5EC), onSecondaryContainer = Color(0xFF14151C),
    tertiary = Color(0xFF4A4E5C), onTertiary = Color.White, tertiaryContainer = Color(0xFFE3E5EC), onTertiaryContainer = Color(0xFF14151C),
    background = F_Bg, onBackground = Color(0xFF14151C), surface = F_Bg, onSurface = Color(0xFF14151C),
    surfaceVariant = Color(0xFFE3E5EC), onSurfaceVariant = Color(0xFF4A4E5C), surfaceTint = Color(0xFF14151C),
    inverseSurface = Color(0xFF1A1C24), inverseOnSurface = Color(0xFFF1F2F7),
    error = Color(0xFFB0263A), onError = Color.White, errorContainer = Color(0xFFFBDDE0), onErrorContainer = Color(0xFF410A12),
    outline = Color(0xFF5E6272), outlineVariant = Color(0xFFD5D8E1), scrim = Color.Black,
    surfaceBright = Color.White, surfaceDim = Color(0xFFDADCE4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEDEEF3), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE9EBF1), surfaceContainerHighest = Color(0xFFE1E3EA),
)

/** Tinte dei servizi (riconoscibili a colpo d'occhio, leggibili sul fondo Notte). */
object ServiceTint {
    val Brand = Gold
    val Transmission = Color(0xFFA48BFF)
    val Qbittorrent = Color(0xFF5AA2FF)
    val Deluge = Color(0xFF4FC9C9)
    val Sabnzbd = Color(0xFFFFB547)
    val Nzbget = Color(0xFF3DD68C)
    val Radarr = Color(0xFFFFC230)
    val Sonarr = Color(0xFF3FC4F5)
    val Calendar = Color(0xFF8C93FF)
    val Prowlarr = Color(0xFFFF8F4D)
    val Seerr = Color(0xFFC98BFF)
    val Plex = Color(0xFFE5A00D)
}

/** Tinta della sezione corrente; Unspecified = colore di marca. Fornita dalla shell, animata nei cambi di sezione. */
val LocalTint = androidx.compose.runtime.compositionLocalOf { Color.Unspecified }
