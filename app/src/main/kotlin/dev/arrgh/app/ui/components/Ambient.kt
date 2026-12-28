package dev.arrgh.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.arrgh.app.ui.theme.ArrghTheme

/*
 * "Luce di sala": lo sfondo prende il colore dalla locandina protagonista della schermata.
 * La locandina e' la STESSA gia' mostrata (stesso URL, stesso ImageLoader): nessuna nuova richiesta verso servizi
 * diversi, nessun cambio di autenticazione; Coil la ridimensiona piccola (economica) e la sfoca (RenderEffect, API 31+).
 * Senza locandina resta un alone fisso di marca. Niente androidx.palette: non serve e non aggiunge dipendenze.
 */

/** Stato condiviso: quale locandina illumina la schermata corrente (impostato dalle schermate, disegnato dalla shell). */
@Stable
class AmbientState {
    var url by mutableStateOf<String?>(null); private set
    var loader by mutableStateOf<ImageLoader?>(null); private set
    internal fun set(u: String?, l: ImageLoader?) { url = u; loader = l }
}

val LocalAmbient = staticCompositionLocalOf<AmbientState?> { null }

/** La schermata dichiara la sua locandina protagonista (null = solo alone di marca). Senza shell (anteprime) non fa nulla. */
@Composable
fun PublishAmbient(url: String?, loader: ImageLoader?) {
    val a = LocalAmbient.current ?: return
    DisposableEffect(a, url, loader) {
        a.set(url, loader)
        onDispose { if (a.url == url) a.set(null, null) }
    }
}

/** Contenitore della shell: disegna la luce di sala dietro a [content] (che deve avere fondo trasparente). */
@Composable
fun AmbientHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = remember { AmbientState() }
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AmbientBackdrop(state.url, state.loader)
        // il fondo e' disegnato qui (non da una Surface): il colore del testo va fornito esplicitamente,
        // altrimenti Scaffold/Box trasparenti ricadono sul nero predefinito di LocalContentColor
        CompositionLocalProvider(LocalAmbient provides state, LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
    }
}

/** Testata sfocata dalla locandina, sfumata verso il fondo. Usata dalla shell e dalle testate dei dettagli. */
@Composable
fun AmbientBackdrop(url: String?, loader: ImageLoader?, modifier: Modifier = Modifier, height: Dp = 460.dp, strength: Float = 1f, blur: Dp = 48.dp,
                    fade: Color = MaterialTheme.colorScheme.background) {
    val st = ArrghTheme.status
    val bg = fade
    val ctx = LocalContext.current
    Box(modifier.fillMaxWidth().height(height).clipToBounds()) {
        // alone fisso di marca (visibile anche senza locandina o finche' non arriva)
        // aloni nella tinta della sezione (oro in Plancia, viola nei Download, ambra nei Film...): due fuochi sfalsati, come luci di scena
        val tint = ArrghTheme.tint
        Box(Modifier.matchParentSize().background(Brush.radialGradient(
            listOf(tint.copy(alpha = if (st.dark) 0.26f else 0.20f), Color.Transparent), center = Offset(0f, 0f), radius = 1100f)))
        Box(Modifier.matchParentSize().background(Brush.radialGradient(
            listOf(tint.copy(alpha = if (st.dark) 0.12f else 0.08f), Color.Transparent), center = Offset(1150f, 160f), radius = 900f)))
        if (url != null && loader != null) {
            val req = remember(url) { ImageRequest.Builder(ctx).data(url).size(96).crossfade(true).build() }
            AsyncImage(model = req, imageLoader = loader, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
                    .graphicsLayer { scaleX = 1.25f; scaleY = 1.25f; alpha = (st.ambientAlpha * strength).coerceIn(0f, 1f) }
                    .blur(blur, BlurredEdgeTreatment.Unbounded))
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to bg.copy(alpha = 0.15f), 0.45f to bg.copy(alpha = 0.55f), 0.92f to bg, 1f to bg)))
    }
}

/** Testata dei dettagli: luce della locandina, piu' intensa e meno alta. */
@Composable
fun HeroBackdrop(url: String?, loader: ImageLoader?, modifier: Modifier = Modifier, height: Dp = 240.dp, fade: Color = MaterialTheme.colorScheme.background) =
    AmbientBackdrop(url, loader, modifier, height, strength = 1.5f, blur = 28.dp, fade = fade)

