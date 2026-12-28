package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Vault
import dev.arrgh.app.notify.NotifyKind
import dev.arrgh.app.notify.NotifyPrefs
import dev.arrgh.app.notify.NotifyVault
import dev.arrgh.app.notify.Watch
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space

/** Impostazioni delle notifiche locali: interruttore generale, tipi, prova, e cosa comporta per batteria e sicurezza. */
@Composable
internal fun NotifySettings(vault: Vault, lockEnabled: Boolean, snackOrNull: ((String) -> Unit)? = null) {
    val ctx = LocalContext.current
    val snack: (String) -> Unit = snackOrNull ?: { m -> android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_SHORT).show() }
    var on by remember { mutableStateOf(NotifyPrefs.enabled(ctx)) }
    var permitted by remember { mutableStateOf(NotifyPrefs.permitted(ctx)) }
    var kinds by remember { mutableStateOf(NotifyPrefs.kinds(ctx)) }
    fun enable() {
        runCatching { NotifyVault.save(ctx, vault) }.onFailure { snack(tr(R.string.t_errore_7eae, it.message ?: it.javaClass.simpleName)); return }
        NotifyPrefs.setEnabled(ctx, true); on = true
        Watch.channels(ctx); Watch.schedule(ctx, replace = true); Watch.runNow(ctx) // primo giro = linea di base, nessun avviso
        snack(tr(R.string.t_notifiche_attive_a1b2))
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        permitted = ok
        if (ok) enable() else snack(tr(R.string.t_permesso_negato_le_notifiche_resta_a88a))
    }
    Panel {
        SwitchRow(tr(R.string.t_notifiche_f6e9), on, { want ->
            if (want) { if (NotifyPrefs.permitted(ctx)) enable() else ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else { NotifyPrefs.setEnabled(ctx, false); on = false; Watch.stop(ctx); NotifyVault.clear(ctx) }
        }, supporting = if (on) tr(R.string.t_controllo_circa_ogni_15_minuti_anc_d5b0)
                        else tr(R.string.t_spente_nessun_controllo_in_backgro_1e26))
        if (on) {
            if (!permitted) Callout(stringResource(R.string.s_android_non_permette_allapp_di_mostrar), Tone.Warn, YIcons.Warning)
            NotifyKind.entries.forEach { k ->
                SwitchRow(k.title, k in kinds, { v -> NotifyPrefs.setKind(ctx, k, v); kinds = NotifyPrefs.kinds(ctx) }, supporting = k.desc)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedButton(onClick = { Watch.test(ctx); Watch.runNow(ctx) }) { Text(stringResource(R.string.s_prova_e_controlla_ora)) }
                TextButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }) { Text(stringResource(R.string.s_suoni_e_stile)) }
            }
        }
    }
    Text(tr(R.string.y_batteria),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (on && lockEnabled) Text(tr(R.string.y_blocco_notifiche),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
