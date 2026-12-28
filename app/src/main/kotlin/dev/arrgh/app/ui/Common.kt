package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.Http
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space

/** Apre le impostazioni dalla schermata corrente (fornito dalla shell; null nelle anteprime). */
val LocalOpenSettings = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun LoadingBox() = Box(Modifier.fillMaxSize().semantics { contentDescription = tr(R.string.t_caricamento_2be1) }, Alignment.Center) {
    CircularProgressIndicator(strokeWidth = 3.dp)
}

@Composable
fun EmptyBox(text: String, icon: ImageVector = YIcons.Info, body: String? = null) = StateMessage(icon, text, body)

/** Nessun dato perche' il server non risponde: errore a tutto spazio con "Riprova". */
@Composable
fun UnreachableState(message: String, onRetry: (() -> Unit)?) =
    StateMessage(YIcons.Error, tr(R.string.t_server_non_raggiungibile_a098), message, tone = Tone.Error,
        actionLabel = if (onRetry != null) tr(R.string.s_riprova) else null, onAction = onRetry)

/** Servizio non configurato: spiega cosa manca e porta alle impostazioni. */
@Composable
fun SetupNeeded(service: String, icon: ImageVector) {
    val open = LocalOpenSettings.current
    StateMessage(icon, tr(R.string.t_nessun_servizio_1f88, service), tr(R.string.t_aggiungi_un_servizio_nelle_imposta_2104, service),
        tone = Tone.Accent, actionLabel = if (open != null) tr(R.string.t_apri_impostazioni_8e7a) else null, onAction = open)
}

/** Errore in linea: icona, testo leggibile, eventuale "Riprova". Annunciato dai lettori di schermo. */
@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs).clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.errorContainer).semantics { liveRegion = LiveRegionMode.Polite }
        .padding(start = Space.m, end = if (onRetry != null) Space.xs else Space.m, top = Space.s, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(YIcons.Error, tr(R.string.t_errore_20e4), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(Space.s))
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 4,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (onRetry != null) TextButton(onClick = onRetry, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)) { Text(stringResource(R.string.s_riprova)) }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String = tr(R.string.t_conferma_01d0), onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val destructive = confirmLabel.startsWith(tr(R.string.t_elimina_bc46)) || confirmLabel.startsWith(tr(R.string.t_rimuovi_3501))
    AppDialog(title, onDismiss, confirmLabel, onConfirm = { onDismiss(); onConfirm() },
        icon = if (destructive) YIcons.Delete else YIcons.Info, destructive = destructive) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Locandina: quelle locali passano dal client del profilo (API key + header Cloudflare), quelle esterne (TMDB/TVDB) no. */
@Composable
fun Poster(url: String?, local: Boolean, authLoader: ImageLoader, plainLoader: ImageLoader, modifier: Modifier = Modifier, fallback: ImageVector = YIcons.Movie,
           title: String? = null) {
    // con il titolo: segnaposto a sfumatura con iniziali (stabile per titolo), come le copertine della Plancia e dei download
    if (title != null) { CoverArt(url, if (local) authLoader else plainLoader, title, modifier.clip(MaterialTheme.shapes.small)); return }
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
        // segnaposto visibile finche' l'immagine non arriva (o se manca)
        Icon(fallback, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.outline)
        if (url != null) AsyncImage(model = url, imageLoader = if (local) authLoader else plainLoader, contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    }
}

@Composable
fun rememberLoaders(p: Profile): Pair<ImageLoader, ImageLoader> {
    val ctx = LocalContext.current
    return remember(p) {
        ImageLoader.Builder(ctx).callFactory { Http.client(p) }.build() to ImageLoader.Builder(ctx).build()
    }
}

internal fun uiPrefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

/** Velocita' leggibile (B/s -> KB/s, MB/s). */
internal fun fmtRate(bps: Long): String = when {
    bps <= 0 -> "0 KB/s"
    bps >= 1L shl 20 -> "%.1f MB/s".format(bps / (1L shl 20).toDouble())
    else -> "%d KB/s".format(bps / 1024)
}
