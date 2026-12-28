package dev.arrgh.app.ui

import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.widget.WidgetItem
import dev.arrgh.app.widget.WidgetSnapshot
import kotlinx.coroutines.launch

/** Scelta dei dati del widget. Niente credenziali nel widget: vedi WidgetSnapshot. */
@Composable
internal fun WidgetSettings(vault: dev.arrgh.app.data.Vault) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(WidgetSnapshot.enabled(ctx)) }
    Panel {
        Text(stringResource(R.string.s_scegli_cosa_puo_mostrare_il_widget_chi),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WidgetItem.entries.forEach { w ->
            SwitchRow(w.label, w in on, { v -> on = if (v) on + w else on - w; WidgetSnapshot.setEnabled(ctx, on)
                // ricalcola subito: senza, il widget resterebbe vuoto fino al giro successivo
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { WidgetSnapshot.refresh(ctx, vault) } } }, supporting = w.hint)
        }
        Text(stringResource(R.string.s_il_widget_si_aggiorna_quando_usi_lapp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
