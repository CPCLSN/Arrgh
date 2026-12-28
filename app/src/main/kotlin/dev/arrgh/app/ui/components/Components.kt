package dev.arrgh.app.ui.components

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.numeric

/** Tono semantico: colore + (sempre) icona ed etichetta. */
enum class Tone { Ok, Active, Warn, Error, Neutral, Accent }

@Composable
fun toneColor(t: Tone): Color = ArrghTheme.status.let {
    when (t) { Tone.Ok -> it.ok; Tone.Active -> it.active; Tone.Warn -> it.warn; Tone.Error -> it.error; Tone.Neutral -> it.neutral; Tone.Accent -> it.accent }
}

/**
 * Chip di stato non interattiva: pallino + parola su pillola tenue del colore del tono (mai solo colore).
 * [icon] resta per compatibilita' ma non viene disegnata: il segno grafico e' sempre il pallino, la parola porta il significato.
 */
@Composable
fun StatusChip(label: String, tone: Tone, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Row(modifier.clip(Radii.full).background(c.copy(alpha = ArrghTheme.status.containerAlpha))
        .heightIn(min = 22.dp).padding(start = 7.dp, end = 9.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Barra di avanzamento a pillola (6dp), colorata col tono, su binario tenue. */
@Composable
fun ToneProgress(progress: Float, tone: Tone, modifier: Modifier = Modifier) {
    ColorProgress(progress, toneColor(tone), modifier)
}

/** Come [ToneProgress] ma con un colore qualsiasi (oro di marca, colore di un utente...). */
@Composable
fun ColorProgress(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier.fillMaxWidth().height(height),
        color = color, trackColor = lineColor(1.6f), strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
}

/** Colore dei bordi sottili (velatura di onSurface): funziona in scuro, chiaro e con i colori dinamici. */
@Composable
fun lineColor(mult: Float = 1f): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = ArrghTheme.status.lineAlpha * mult)

/** Card in vetro: velatura chiara sopra la luce di sala, bordo sottile, raggio grande (26). */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val on = MaterialTheme.colorScheme.onSurface
    val a = ArrghTheme.status.glassAlpha
    val base = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (ArrghTheme.status.dark) 0.55f else 0.85f)
    Column(modifier.fillMaxWidth().clip(Radii.l).background(base)
        .background(Brush.verticalGradient(listOf(on.copy(alpha = a * 1.1f), on.copy(alpha = a * 0.5f))))
        .border(1.dp, lineColor(), Radii.l).padding(padding), content = content)
}

/** Superficie tonale piena (righe di elenco, riquadri): raggio 18, bordo sottile. */
@Composable
fun TonalCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, shape: androidx.compose.ui.graphics.Shape = Radii.m,
              color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) {
    val border = BorderStroke(1.dp, lineColor())
    if (onClick != null) Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, color = color, border = border, content = content)
    else Surface(modifier.fillMaxWidth(), shape = shape, color = color, border = border, content = content)
}

/** Pallino colorato (legende, filtri): sempre accanto a una parola. */
@Composable
fun Dot(color: Color, size: Dp = 8.dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(CircleShape).background(color))

/**
 * Chip filtro a pillola: selezionata = piena (testo scuro su chiaro), altrimenti velata con bordo.
 * Facoltativi: pallino del tono e contatore. Area di tocco >= 48dp (garantita da FilterChip).
 */
@Composable
fun PillChip(selected: Boolean, onClick: () -> Unit, label: String, count: Int? = null, dot: Color? = null, leading: ImageVector? = null, modifier: Modifier = Modifier) {
    val on = MaterialTheme.colorScheme.onSurface
    FilterChip(selected, onClick, modifier = modifier, shape = Radii.full,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (count != null) { Spacer(Modifier.width(6.dp)); Text("$count", style = MaterialTheme.typography.labelSmall.numeric(),
                    color = if (selected) MaterialTheme.colorScheme.surface.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline) }
            }
        },
        leadingIcon = when {
            dot != null -> { { Dot(dot) } }
            leading != null -> { { Icon(leading, null, Modifier.size(16.dp)) } }
            else -> null
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = on.copy(alpha = 0.06f), labelColor = on, iconColor = on,
            selectedContainerColor = on, selectedLabelColor = MaterialTheme.colorScheme.surface, selectedLeadingIconColor = MaterialTheme.colorScheme.surface),
        border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = lineColor(1.8f), selectedBorderColor = on))
}

/** Selettore segmentato a pillola (binario velato, segmento attivo in rilievo). Ogni segmento e' alto >= 48dp. */
@Composable
fun PillSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val on = MaterialTheme.colorScheme.onSurface
    Row(modifier.clip(Radii.full).background(on.copy(alpha = 0.06f)).border(1.dp, lineColor(), Radii.full).padding(4.dp).selectableGroup()) {
        options.forEachIndexed { i, l ->
            val sel = i == selected
            Box(Modifier.weight(1f).heightIn(min = Space.touch).clip(Radii.full)
                .background(if (sel) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                .selectable(sel, role = Role.Tab, onClick = { onSelect(i) }).padding(horizontal = Space.s), Alignment.Center) {
                Text(l, style = MaterialTheme.typography.labelLarge, color = if (sel) on else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Anello di completamento (stagioni, serie): binario tenue + arco nel colore dato. */
@Composable
fun ProgressRing(progress: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 4.dp) {
    val track = lineColor(1.8f)
    Canvas(modifier) {
        val w = stroke.toPx(); val d = size.minDimension - w
        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
        drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Icona con area di tocco 48dp e descrizione obbligatoria per i lettori di schermo. */
@Composable
fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, tint: Color = Color.Unspecified) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, description, tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
    }
}

/** Intestazione di sezione: icona + titolo, marcata come heading per l'accessibilita'. */
@Composable
fun SectionHeader(title: String, icon: ImageVector? = null, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = Space.s, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = toneColor(Tone.Accent)); Spacer(Modifier.width(Space.s)) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { heading() })
        trailing?.invoke()
    }
}

/**
 * Sovratitolo di sezione (Plancia, registro): maiuscoletto spaziato e tenue, contatore nel colore di marca,
 * collegamento facoltativo a destra (area di tocco 48dp). Letto come intestazione.
 */
@Composable
fun Eyebrow(title: String, modifier: Modifier = Modifier, count: Int? = null, more: String? = null, onMore: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = Space.m, start = Space.xxs).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
            letterSpacing = androidx.compose.ui.unit.TextUnit(1.3f, androidx.compose.ui.unit.TextUnitType.Sp)),
            color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        if (count != null) { Spacer(Modifier.width(Space.s)); Text("$count", style = MaterialTheme.typography.labelMedium.numeric(), color = ArrghTheme.status.brandInk) }
      }
        if (more != null) {
            if (onMore != null) TextButton(onClick = onMore, contentPadding = PaddingValues(horizontal = Space.s), modifier = Modifier.heightIn(min = Space.touch),
                colors = ButtonDefaults.textButtonColors(contentColor = ArrghTheme.status.brandInk)) {
                Text(more, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            else Text(more, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = Space.xxs))
        }
    }
}

/** Contenitore di gruppo (impostazioni, riepiloghi). */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    TonalCard(modifier) { Column(Modifier.padding(horizontal = 14.dp, vertical = Space.m), content = content) }
}

/** Riga con interruttore: tutta la riga e' toccabile (>= 48dp) e letta come un unico controllo. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, supporting: String? = null, icon: ImageVector? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(Space.m)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(Space.m))
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Riga con casella di spunta, interamente toccabile. */
@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, supporting: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
        .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(end = Space.s),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(horizontal = Space.m))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Messaggio a tutto spazio: vuoto, errore, configurazione mancante. Icona in un riquadro tonale con alone, titolo pesante. */
@Composable
fun StateMessage(icon: ImageVector, title: String, body: String? = null, tone: Tone = Tone.Neutral,
                 actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val c = toneColor(tone)
        Box(Modifier.size(84.dp).background(Brush.radialGradient(listOf(c.copy(alpha = 0.16f), Color.Transparent)), CircleShape), Alignment.Center) {
            Box(Modifier.size(64.dp).clip(Radii.l).background(c.copy(alpha = ArrghTheme.status.containerAlpha))
                .border(1.dp, c.copy(alpha = 0.25f), Radii.l), Alignment.Center) {
                Icon(icon, null, Modifier.size(30.dp), tint = c)
            }
        }
        Spacer(Modifier.height(Space.l))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        if (body != null) {
            Spacer(Modifier.height(Space.s))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Space.l))
            Button(onClick = onAction, modifier = Modifier.heightIn(min = 52.dp)) { Text(actionLabel) }
        }
    }
}

/** Campo di ricerca con azione esplicita "Cerca" (online) e pulsante per svuotare. */
@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(query, onQuery, singleLine = true, modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(YIcons.Search, null, Modifier.padding(start = Space.xs)) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (query.isNotEmpty()) IconAction(YIcons.Close, tr(R.string.t_svuota_la_ricerca_589c), { onQuery("") })
                TextButton(onClick = onSearch, modifier = Modifier.padding(end = Space.xs)) { Text(stringResource(R.string.s_cerca)) }
            }
        },
        shape = Radii.full,
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
            focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), unfocusedBorderColor = lineColor(1.8f)),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }))
}

/** Campo di filtro immediato (nessun pulsante "Cerca": filtra mentre si scrive), con pulsante per svuotare. */
@Composable
fun FilterField(query: String, onQuery: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(query, onQuery, singleLine = true, modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(YIcons.Search, null, Modifier.padding(start = Space.xs)) },
        trailingIcon = if (query.isNotEmpty()) { { IconAction(YIcons.Close, tr(R.string.t_svuota_il_filtro_06b3), { onQuery("") }) } } else null,
        shape = Radii.full,
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
            focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), unfocusedBorderColor = lineColor(1.8f)),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
}

/** Testi brevi separati da un punto mediano, su una riga. */
@Composable
fun MetaLine(vararg parts: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines: Int = 1) {
    Text(parts.filter { it.isNotBlank() }.joinToString("  ·  "), modifier, style = MaterialTheme.typography.bodySmall,
        color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Etichetta + valore con icona piccola (velocita', spazio, banda). */
@Composable
fun Stat(icon: ImageVector, value: String, description: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
         small: Boolean = false) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, description, Modifier.size(if (small) 14.dp else 16.dp), tint = tint)
        Spacer(Modifier.width(if (small) Space.xxs else Space.xs))
        Text(value, style = (if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge).numeric(),
            maxLines = 1)
    }
}

/**
 * Finestra a tutto schermo per contenuti che non stanno in un dialogo (dettagli, release, aggiunta).
 * Il tasto Indietro la chiude (onDismiss). La policy FLAG_SECURE e' ereditata dalla finestra principale (default).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenDialog(title: String, onDismiss: () -> Unit, subtitle: String? = null,
                     actions: @Composable RowScope.() -> Unit = {}, bottomBar: @Composable (() -> Unit)? = null,
                     content: @Composable (PaddingValues) -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Il dialogo ha finestra WRAP_CONTENT: Compose la misura contro l altezza dello schermo intero, ma il sistema la
        // limita all area tra le barre (frame piu' basso di ~190 px): il fondo veniva tagliato e lo scorrimento risultava nullo
        // (riprodotto su emulatore Android 15). Con MATCH_PARENT la finestra e' misurata sull altezza reale.
        val bg = MaterialTheme.colorScheme.background
        val light = bg.luminance() > 0.5f
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                // Compose 1.7 fissava la finestra alla misura del contenuto arrotondata dai dp (1079x2399) e il sistema la centrava sopra la
                // barra di navigazione: scheda spostata in alto e bordi da cui si vedeva la schermata sotto. Risolto con Compose 1.8 (BOM 2025.05);
                // qui in piu' riempimento esplicito, gravita' FILL e nessun inset di sistema che restringa lo spazio del dialogo.
                w.attributes = w.attributes.also { a ->
                    a.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT; a.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    a.gravity = android.view.Gravity.FILL; a.x = 0; a.y = 0; a.horizontalMargin = 0f; a.verticalMargin = 0f
                    a.fitInsetsTypes = 0; a.fitInsetsSides = 0 // minSdk 31
                    a.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
                w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg.toArgb()))
                // finestra sull intero schermo (non solo tra le barre): cosi' gli inset di sistema arrivano a Compose e il padding li applica
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                // icone delle barre di sistema leggibili: scure sul tema chiaro (bianche se il fondale sale sotto la barra di stato)
                @Suppress("DEPRECATION") run { w.navigationBarColor = android.graphics.Color.TRANSPARENT; w.statusBarColor = android.graphics.Color.TRANSPARENT }
                if (android.os.Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply {
                    isAppearanceLightStatusBars = light && title.isNotEmpty(); isAppearanceLightNavigationBars = light
                }
            }
        }
        FullScreenFrame(title, onDismiss, subtitle, actions, bottomBar, content)
    }
}


/** Corpo della finestra a tutto schermo, separato per poterlo mostrare nelle anteprime. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenFrame(title: String, onDismiss: () -> Unit, subtitle: String? = null,
                    actions: @Composable RowScope.() -> Unit = {}, bottomBar: @Composable (() -> Unit)? = null,
                    content: @Composable (PaddingValues) -> Unit) {
    // Con edge-to-edge forzato (targetSdk 35) la finestra del dialogo si estende sotto barra di stato e di navigazione:
    // il fondo della lista finiva coperto ("Elimina" tagliato a meta', scorrimento che sembra fermo). Il padding sugli inset e'
    // idempotente: se la finestra li ha gia' consumati vale 0 (anteprime incluse).
    // senza titolo = finestra "immersiva" (dettagli con fondale): l'immagine sale fin sotto la barra di stato e la X galleggia sopra
    val immersive = title.isEmpty()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(if (immersive) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) else WindowInsets.safeDrawing)) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { if (!immersive)
            TopAppBar(
                title = { Column {
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                } },
                navigationIcon = { IconAction(YIcons.Close, tr(R.string.s_chiudi), onDismiss) },
                actions = actions,
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { bottomBar?.invoke() },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        content = content,
    )
    if (immersive) Box(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(8.dp).size(44.dp).clip(CircleShape)
        .background(Color.Black.copy(alpha = 0.45f)), Alignment.Center) {
        IconAction(YIcons.Close, tr(R.string.s_chiudi), onDismiss, tint = Color.White)
    }
    }
}

/** Barra inferiore di azioni per le finestre a tutto schermo. */
@Composable
fun ActionBar(content: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
        Column {
            HorizontalDivider(color = lineColor())
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** Dialogo coerente: icona in testa, titolo, corpo; azione di conferma rossa se distruttiva. */
@Composable
fun AppDialog(title: String, onDismiss: () -> Unit, confirmLabel: String, onConfirm: () -> Unit,
              icon: ImageVector? = null, destructive: Boolean = false, confirmEnabled: Boolean = true,
              dismissLabel: String? = tr(R.string.s_annulla), dismissEnabled: Boolean = true, dismissOnOutside: Boolean = true,
              content: @Composable ColumnScope.() -> Unit) {
    val err = MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = { if (dismissOnOutside) onDismiss() },
        icon = icon?.let { { Icon(it, null, tint = if (destructive) err else MaterialTheme.colorScheme.primary) } },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s), content = content) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled,
                colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = err) else ButtonDefaults.textButtonColors()) { Text(confirmLabel) }
        },
        dismissButton = dismissLabel?.let { { TextButton(onClick = onDismiss, enabled = dismissEnabled) { Text(it) } } },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

/** Riquadro evidenziato per avvisi in linea (HTTP in chiaro, origine esterna...). */
@Composable
fun Callout(text: String, tone: Tone, icon: ImageVector, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Row(modifier.fillMaxWidth().clip(Radii.m).background(c.copy(alpha = ArrghTheme.status.containerAlpha * 0.7f))
        .border(1.dp, c.copy(alpha = 0.22f), Radii.m).padding(Space.m), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(18.dp), tint = c)
        Spacer(Modifier.width(Space.s))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}


/**
 * Schede di sezione (Libreria: Film/Serie/Uscite, Cerca, Download): testo con una lineetta oro sotto la scheda attiva.
 * Piu' leggere del selettore a pillola: separano le sezioni senza un'altra barra piena sotto il Timone. Area di tocco 48dp.
 */
@Composable
fun SectionTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
                trailing: (@Composable () -> Unit)? = null) {
    // [trailing]: azione a destra sulla stessa riga (es. preferenze del servizio della scheda corrente)
    if (trailing != null) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTabs(options, selected, onSelect, Modifier.weight(1f))
            trailing()
        }
        return
    }
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        options.forEachIndexed { i, l ->
            val sel = i == selected
            Column(Modifier.heightIn(min = Space.touch).clip(MaterialTheme.shapes.small).selectable(sel, role = Role.Tab, onClick = { onSelect(i) }).padding(horizontal = Space.xs),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(l, style = MaterialTheme.typography.titleSmall, fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium,
                    color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(5.dp))
                Box(Modifier.width(if (sel) 22.dp else 0.dp).height(3.dp).clip(Radii.full).background(dev.arrgh.app.ui.theme.ArrghTheme.tintInk))
            }
        }
    }
}
