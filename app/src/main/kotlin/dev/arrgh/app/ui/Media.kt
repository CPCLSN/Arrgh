package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.net.QueueItem
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Ink
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.numeric
import dev.arrgh.app.ui.theme.overline
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

/** Intestazione comune a Film e Serie: ricerca, scelta Libreria/Coda, errore. Il resto e' [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaScaffold(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, placeholder: String,
                           tab: Int, onTab: (Int) -> Unit, firstLabel: String, queueLabel: String,
                           err: String?, onRetry: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.padding(horizontal = Space.screen)) {
            val wide = maxWidth >= 600.dp // orizzontale/tablet: ricerca e scelta sulla stessa riga, per lasciare spazio all'elenco
            val tabs = @Composable { m: Modifier -> PillSegmented(listOf(firstLabel, queueLabel), tab, onTab, m) }
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    SearchField(query, onQuery, onSearch, placeholder, Modifier.weight(1f))
                    tabs(Modifier.width(300.dp))
                } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    // telefono: la coda non e' piu' una seconda barra a schede ma un interruttore accanto alla ricerca (una riga in meno)
                    SearchField(query, onQuery, onSearch, placeholder, Modifier.weight(1f))
                    if (tab == 1 || !queueLabel.endsWith("(0)")) FilterChip(tab == 1, { onTab(if (tab == 1) 0 else 1) }, label = { Text(queueLabel.replace(" (", " · ").removeSuffix(")"), maxLines = 1) },
                        leadingIcon = { Icon(YIcons.Clock, null, Modifier.size(16.dp)) }, modifier = Modifier.heightIn(min = 48.dp))
                }
                err?.let { ErrorBanner(it, onRetry) }
            }
        }
        Spacer(Modifier.height(Space.xs))
        Box(Modifier.fillMaxSize()) { content() }
    }
}

/** Padding standard delle liste a tutta larghezza. */
internal val ListPadding = PaddingValues(start = Space.screen, end = Space.screen, top = Space.s, bottom = Space.xl)

/** Riga di libreria/ricerca: locandina, titolo, chip di stato, trama breve. Tutta la riga e' toccabile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaRow(title: String, year: Int, overview: String, poster: String?, posterLocal: Boolean, auth: ImageLoader, plain: ImageLoader,
                      inLibrary: Boolean, fallback: ImageVector, onClick: () -> Unit,
                      progress: Float? = null, chips: @Composable FlowRowScope.() -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(Space.s), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Poster(poster, posterLocal, auth, plain, Modifier.width(64.dp).height(96.dp), fallback, title)
            Column(Modifier.weight(1f).padding(vertical = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (year > 0) Text("$year", style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs), content = chips)
                if (progress != null) ToneProgress(progress, if (progress >= 1f) Tone.Ok else Tone.Active, Modifier.padding(vertical = Space.xxs))
                if (overview.isNotBlank()) Text(overview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!inLibrary) FilledTonalIconButton(onClick = onClick, modifier = Modifier.align(Alignment.CenterVertically)) { Icon(YIcons.Add, tr(R.string.n_aggiungi_t, title)) }
            else Icon(YIcons.ChevronRight, null, Modifier.align(Alignment.CenterVertically), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

private fun queueStatus(status: String, tracked: String, error: String): Triple<String, Tone, ImageVector> {
    val label = when (status.lowercase()) {
        "downloading" -> "Download"; "paused" -> "In pausa"; "queued" -> "In coda"; "completed" -> tr(R.string.t_completato_b34c)
        "delay" -> "In ritardo"; "failed" -> "Fallito"; "warning" -> "Attenzione"; "downloadclientunavailable" -> tr(R.string.t_client_non_disponibile_4a5f)
        else -> status.ifBlank { "?" }
    }
    return when {
        error.isNotBlank() || tracked.equals("error", true) || status.equals("failed", true) -> Triple(label, Tone.Error, YIcons.Error)
        tracked.equals("warning", true) || status.equals("warning", true) -> Triple(label, Tone.Warn, YIcons.Warning)
        status.equals("downloading", true) -> Triple(label, Tone.Active, YIcons.ArrowDown)
        status.equals("completed", true) -> Triple(label, Tone.Ok, YIcons.CheckCircle)
        status.equals("paused", true) -> Triple(label, Tone.Neutral, YIcons.Pause)
        else -> Triple(label, Tone.Neutral, YIcons.Clock)
    }
}

@Composable
fun QueueList(q: List<QueueItem>?, onRemove: (QueueItem, Boolean, Boolean) -> Unit) {
    var sel by remember { mutableStateOf<QueueItem?>(null) }
    sel?.let { i ->
        var fromClient by remember { mutableStateOf(true) }
        var block by remember { mutableStateOf(false) }
        AppDialog(tr(R.string.t_rimuovere_dalla_coda_6c7d), { sel = null }, tr(R.string.t_rimuovi_3501), onConfirm = { val s = i; sel = null; onRemove(s, fromClient, block) },
            icon = YIcons.Delete, destructive = true) {
            Text(i.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            CheckRow(tr(R.string.t_rimuovi_anche_dal_client_di_downlo_f827), fromClient, { fromClient = it })
            CheckRow(tr(R.string.t_metti_la_release_in_blocklist_375d), block, { block = it }, supporting = tr(R.string.t_non_verra_piu_scaricata_in_automat_805e))
        }
    }
    when {
        q == null -> LoadingBox()
        q.isEmpty() -> EmptyBox(stringResource(R.string.s_mare_calmo_niente_in_coda), YIcons.Clock, tr(R.string.t_qui_compaiono_i_download_in_corso_395a))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
            items(q, key = { it.id }) { i -> QueueRow(i, onRemove = { sel = i }) }
        }
    }
}

@Composable
internal fun QueueRow(i: QueueItem, onRemove: () -> Unit) {
    val (label, tone, icon) = queueStatus(i.status, i.trackedStatus, i.error)
    TonalCard {
        Column(Modifier.padding(start = 14.dp, top = Space.xs, bottom = Space.m)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = Space.s)) {
                    Text(i.subtitle.ifBlank { i.title }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(i.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconAction(YIcons.Delete, tr(R.string.t_rimuovi_dalla_coda_cb1d), onRemove)
            }
            Column(Modifier.padding(end = Space.m, top = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(label, tone, icon)
                    Spacer(Modifier.weight(1f))
                    if (i.timeLeft.isNotBlank()) { Stat(YIcons.Clock, i.timeLeft, tr(R.string.t_tempo_rimanente_b1a8)); Spacer(Modifier.width(Space.m)) }
                    Text("%.0f%%".format(i.progress * 100), style = MaterialTheme.typography.labelLarge.numeric())
                }
                ToneProgress(i.progress.toFloat(), tone)
                if (i.error.isNotBlank()) Text(i.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Testata dei dettagli "locandina protagonista": luce sfocata ricavata dalla locandina a tutta larghezza,
 * locandina grande che sporge in basso e titolo/informazioni accanto. Nessuna altezza fissa sul testo:
 * con titoli lunghi o font grandi la testata cresce invece di tagliare.
 */
@Composable
internal fun DetailHeader(poster: String?, posterLocal: Boolean, auth: ImageLoader, plain: ImageLoader, fallback: ImageVector,
                          raw: org.json.JSONObject? = null, info: @Composable ColumnScope.() -> Unit) {
    // fondale vero (fanart orizzontale) come al cinema; se manca, la luce sfocata della locandina
    val fan = raw?.let { fanartFor(poster, posterLocal, it) }
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth()) {
        if (fan?.first != null) Box(Modifier.fillMaxWidth().height(330.dp)) {
            coil.compose.AsyncImage(model = fan.first, imageLoader = if (fan.second) auth else plain, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(dev.arrgh.app.ui.theme.ArrghTheme.tint.copy(alpha = 0.22f), Color.Transparent))))
            // velo: un'ombra in alto per l'ora e la X, poi una sfumatura lunga verso il fondo (niente bordo netto sotto l'immagine)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.40f), 0.22f to Color.Transparent)))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.45f to bg.copy(alpha = 0.35f), 0.75f to bg.copy(alpha = 0.82f), 1f to bg)))
        } else HeroBackdrop(poster, if (posterLocal) auth else plain, height = 230.dp)
        Row(Modifier.padding(start = Space.screen, end = Space.screen, top = if (fan?.first != null) 150.dp else 80.dp), horizontalArrangement = Arrangement.spacedBy(Space.l),
            verticalAlignment = Alignment.Bottom) {
            Poster(poster, posterLocal, auth, plain, Modifier.width(112.dp).height(168.dp).border(1.dp, lineColor(1.4f), MaterialTheme.shapes.small), fallback)
            Column(Modifier.weight(1f).padding(bottom = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.s), content = info)
        }
    }
}

/** Riquadro di stato "parlante": icona in cerchio del tono, frase in grassetto, dettaglio sotto. */
@Composable
internal fun StatusCard(icon: ImageVector, title: String, body: String?, tone: Tone, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    val c = toneColor(tone)
    Row(modifier.fillMaxWidth().clip(Radii.m).background(c.copy(alpha = 0.09f)).border(1.dp, c.copy(alpha = 0.24f), Radii.m)
        .semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        if (leading != null) leading()
        else Box(Modifier.size(40.dp).clip(CircleShape).background(c.copy(alpha = 0.18f)), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = c) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Riquadri "fatti" (anno, dimensione...): etichetta spaziata in maiuscolo e valore. Vanno a capo con font grandi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Facts(vararg facts: Pair<String, String>) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s), maxItemsInEachRow = 3) {
        facts.filter { it.second.isNotBlank() }.forEach { (k, v) ->
            Column(Modifier.weight(1f).widthIn(min = 92.dp).clip(Radii.s).background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, lineColor(), Radii.s).semantics(mergeDescendants = true) {}.padding(horizontal = Space.m, vertical = 10.dp)) {
                Text(k.uppercase(), style = MaterialTheme.typography.labelSmall.overline(), color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v, style = MaterialTheme.typography.titleSmall.numeric(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Badge rotondo sulla locandina della griglia: spunta = scaricato, occhio/orologio = monitorato, + = non in libreria. */
internal enum class TileBadge { Done, Waiting, Idle, Add }

/**
 * Elemento della griglia Film/Serie: locandina 2:3 con badge e (facoltativa) barra di avanzamento, titolo e riga
 * "anno · stato" (lo stato e' sempre scritto: il badge non e' l'unica informazione). Tutto l'elemento e' toccabile.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MediaTile(title: String, year: Int, poster: String?, posterLocal: Boolean, auth: ImageLoader, plain: ImageLoader, fallback: ImageVector,
                       badge: TileBadge, status: String, statusTone: Tone, onClick: () -> Unit, progress: Float? = null,
                       selected: Boolean = false, onLongClick: (() -> Unit)? = null,
                       /** Pillola sulla locandina in alto a sinistra (stile nzb360): "2,5 GB" se c'e', "Mancante" se no. */
                       cornerLabel: String? = null, cornerWarn: Boolean = false, rating: Double? = null) {
    val st = ArrghTheme.status
    Column(Modifier.fillMaxWidth().clip(Radii.s).combinedClickable(role = Role.Button, onClickLabel = if (badge == TileBadge.Add) tr(R.string.s_aggiungi) else tr(R.string.s_apri), onLongClickLabel = if (onLongClick != null) tr(R.string.t_seleziona_c128) else null,
            onLongClick = onLongClick, onClick = onClick)
        .semantics(mergeDescendants = true) { this.selected = selected }.padding(bottom = Space.xs)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            Poster(poster, posterLocal, auth, plain, Modifier.matchParentSize().border(1.dp, lineColor(0.9f), MaterialTheme.shapes.small)
                .then(if (badge == TileBadge.Add) Modifier.graphicsLayer { alpha = 0.72f } else Modifier), fallback, title)
            val (bg, fg, icon) = when (badge) {
                TileBadge.Done -> Triple(st.ok, Ink, YIcons.Check)
                TileBadge.Waiting -> Triple(st.active, Ink, YIcons.Eye)
                TileBadge.Idle -> Triple(Ink.copy(alpha = 0.72f), Color.White, YIcons.EyeOff)
                TileBadge.Add -> Triple(Ink.copy(alpha = 0.72f), Color.White, YIcons.Add)
            }
            // "scaricato" e' lo stato normale di quasi tutta la libreria: niente spunta su ogni locandina, il badge segnala solo le eccezioni
            cornerLabel?.let { l ->
                val c = if (cornerWarn) st.error else st.ok
                Row(Modifier.align(Alignment.TopStart).padding(6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f))
                    .border(1.dp, c.copy(alpha = 0.55f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (cornerWarn) YIcons.Warning else YIcons.Download, null, Modifier.size(11.dp), tint = c); Spacer(Modifier.width(3.dp))
                    Text(l, style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
            if (badge != TileBadge.Done && !(cornerWarn && badge == TileBadge.Waiting)) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape).background(bg)
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(15.dp), tint = fg) }
            if (selected) {
                Box(Modifier.matchParentSize().border(3.dp, st.brand, MaterialTheme.shapes.small).background(st.brand.copy(alpha = 0.18f), MaterialTheme.shapes.small))
                Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp).clip(CircleShape).background(st.brand), Alignment.Center) {
                    Icon(YIcons.Check, tr(R.string.t_selezionato_7daf), Modifier.size(16.dp), tint = st.onBrand)
                }
            }
            if (progress != null && progress < 1f) ColorProgress(progress, st.active,
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 6.dp), height = 4.dp)
        }
        Spacer(Modifier.height(7.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val c = if (badge == TileBadge.Done) MaterialTheme.colorScheme.outline else toneColor(statusTone)
        Text(buildAnnotatedString {
            if (year > 0) { withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append("$year") } }
            // voto al posto di "Scaricato" (che dice gia' la pillola): l'informazione nuova e' quanto vale il titolo
            if (rating != null && rating > 0 && badge == TileBadge.Done) {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append(" · ") }
                withStyle(SpanStyle(color = ServiceRatingColor)) { append("\u2605 ") }
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("%.1f".format(appLocale(), rating)) }
            } else { if (year > 0) withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append(" · ") }; withStyle(SpanStyle(color = c)) { append(status) } }
        }, style = MaterialTheme.typography.bodySmall.numeric(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Card "appena arrivato": la locandina tinge la card come un trailer. Tutta la card e' toccabile. */
@Composable
internal fun FeaturedCard(kicker: String, title: String, meta: String, poster: String?, posterLocal: Boolean, auth: ImageLoader, plain: ImageLoader,
                          fallback: ImageVector, onClick: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().clip(Radii.l).border(1.dp, lineColor(), Radii.l).clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}) {
        HeroBackdrop(poster, if (posterLocal) auth else plain, Modifier.matchParentSize(), height = 400.dp)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(bg.copy(alpha = 0.9f), bg.copy(alpha = 0.5f), bg.copy(alpha = 0.1f)))))
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusChip(kicker, Tone.Accent)
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Poster(poster, posterLocal, auth, plain, Modifier.width(70.dp).height(104.dp).border(1.dp, lineColor(1.4f), MaterialTheme.shapes.small), fallback, title)
        }
    }
}

/** "aggiunto il" dal JSON grezzo di Radarr/Sonarr (campo added, ISO): per la card "appena arrivato". */
internal fun addedOf(raw: org.json.JSONObject): String = raw.optString("added", "")
internal fun addedLabel(iso: String): String = runCatching {
    java.time.format.DateTimeFormatter.ofPattern("d MMMM", appLocale()).format(java.time.OffsetDateTime.parse(iso))
}.getOrDefault("").let { if (it.isBlank()) "" else tr(R.string.n_aggiunto_il, it) }

/** Trama espandibile (tocca per leggere tutto). */
@Composable
internal fun Overview(text: String) {
    if (text.isBlank()) return
    var open by remember { mutableStateOf(false) }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall).selectable(open, role = Role.Button, onClick = { open = !open }).padding(Space.xs))
}

/** Riga selezionabile con radio (cartelle con percorsi lunghi). */
@Composable
internal fun RadioRow(label: String, supporting: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
        .selectable(selected, role = Role.RadioButton, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(horizontal = Space.m))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Pulsanti d'azione dei dettagli: primario oro, secondario velato, "Elimina" isolato e rosso. Impilati a tutta larghezza (robusti con font grandi). */
@Composable
internal fun DetailActions(primary: Pair<String, () -> Unit>, primaryIcon: ImageVector, secondary: Pair<String, () -> Unit>? = null,
                           secondaryIcon: ImageVector? = null, destructive: Pair<String, () -> Unit>, primaryFilled: Boolean = true) {
    val tall = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        // il pulsante pieno (oro) solo quando l'azione e' davvero quella da fare: per un film gia' scaricato "Cerca ora" e' secondaria
        if (primaryFilled) Button(onClick = primary.second, modifier = tall) {
            Icon(primaryIcon, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(primary.first)
        } else OutlinedButton(onClick = primary.second, modifier = tall, border = BorderStroke(1.dp, lineColor(1.8f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), contentColor = MaterialTheme.colorScheme.onSurface)) {
            Icon(primaryIcon, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(primary.first)
        }
        if (secondary != null) OutlinedButton(onClick = secondary.second, modifier = tall, border = BorderStroke(1.dp, lineColor(1.8f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), contentColor = MaterialTheme.colorScheme.onSurface)) {
            if (secondaryIcon != null) { Icon(secondaryIcon, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)) }; Text(secondary.first)
        }
        val err = toneColor(Tone.Error)
        Spacer(Modifier.height(Space.s))
        OutlinedButton(onClick = destructive.second, modifier = tall, border = BorderStroke(1.dp, err.copy(alpha = 0.3f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = err.copy(alpha = 0.08f), contentColor = err)) {
            Icon(YIcons.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(destructive.first)
        }
    }
}

/** Conferma di eliminazione con opzione "anche i file" (che richiede lo sblocco). */
@Composable
internal fun DeleteWithFilesDialog(title: String, name: String, onDismiss: () -> Unit, onConfirm: (files: Boolean) -> Unit) {
    var files by remember { mutableStateOf(false) }
    AppDialog(title, onDismiss, if (files) tr(R.string.t_elimina_con_i_file_61a2) else tr(R.string.t_elimina_bc46), onConfirm = { onConfirm(files) }, icon = YIcons.Delete, destructive = true) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        CheckRow(tr(R.string.t_elimina_anche_i_file_dal_disco_fea8), files, { files = it }, supporting = tr(R.string.t_richiede_lo_sblocco_biometria_o_pi_e2bc))
    }
}


/** Aggiunto negli ultimi 14 giorni (la vetrina "Appena arrivato" non deve mostrare un film di due mesi fa). */
internal fun recentlyAdded(iso: String, days: Long = 14): Boolean =
    runCatching { java.time.Instant.parse(iso).isAfter(java.time.Instant.now().minus(java.time.Duration.ofDays(days))) }.getOrDefault(false)


/** Colore della stella del voto (oro caldo, uguale in tutti i temi). */
internal val ServiceRatingColor = Color(0xFFFFC93C)

/** Voto da Radarr/Sonarr: TMDB o IMDb (Radarr: ratings.tmdb/imdb.value), oppure ratings.value (Sonarr). */
internal fun ratingOf(raw: org.json.JSONObject): Double? {
    val r = raw.optJSONObject("ratings") ?: return null
    val v = r.optJSONObject("tmdb")?.optDouble("value") ?: r.optJSONObject("imdb")?.optDouble("value") ?: r.optDouble("value")
    return v?.takeIf { !it.isNaN() && it > 0 }
}


/** Fondale (fanart) di un titolo di libreria: stesso servizio e stessa chiave della locandina locale. */
internal fun fanartFor(poster: String?, posterLocal: Boolean, raw: org.json.JSONObject): Pair<String?, Boolean> {
    val base = if (posterLocal) poster?.substringBefore("/api/v3/mediacover/", "") .orEmpty() else ""
    return dev.arrgh.app.net.fanartOf(base, raw).let { (u, local) -> if (local && base.isBlank()) null to false else u to local }
}
