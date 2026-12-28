package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Backup
import dev.arrgh.app.data.Vault
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_QR = 1500 // oltre, il codice diventa troppo fitto da inquadrare: resta file e link

/** QR in nero su bianco con bordo (i lettori lo vogliono a contrasto pieno, anche col tema scuro). */
internal fun qrBitmap(text: String, px: Int = 720): android.graphics.Bitmap? = runCatching {
    val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, px, px,
        mapOf(com.google.zxing.EncodeHintType.MARGIN to 2, com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.L))
    val bmp = android.graphics.Bitmap.createBitmap(m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888)
    for (x in 0 until m.width) for (y in 0 until m.height) bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    bmp
}.getOrNull()

/** Sezione "Backup": esporta (dopo biometria + password) e importa i servizi in un blob cifrato. */
@Composable
internal fun BackupSection(vault: Vault, bio: Biometrics?, onVault: (Vault) -> Unit, snack: (String) -> Unit, pendingImport: String? = null, onPendingDone: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var askExportPw by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf<String?>(pendingImport) }
    var pasteDialog by remember { mutableStateOf(false) }
    var merged by remember { mutableStateOf<Vault?>(null) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        val blob = exported
        if (uri != null && blob != null) runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(blob.toByteArray()) } }
            .onSuccess { snack(tr(R.string.t_backup_salvato_7f0a)) }.onFailure { snack(tr(R.string.t_errore_7eae, it.message)) }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readNBytes(1_000_001) } }
            .onSuccess { if (it.size > 1_000_000) snack(tr(R.string.t_file_troppo_grande_4ffd)) else importText = String(it) }.onFailure { snack(tr(R.string.t_errore_7eae, it.message)) }
    }

    fun startExport() {
        if (bio != null && bio.available()) bio.prompt({ askExportPw = true }, { snack(it) }, tr(R.string.t_esporta_il_backup_ac5d)) else askExportPw = true
    }

    if (askExportPw) PasswordDialog(tr(R.string.t_proteggi_il_backup_dbc5), tr(R.string.t_scegli_una_password_di_almeno_cara_6c28, Backup.MIN_PASSWORD),
        confirmTwice = true, busy = busy, confirmLabel = tr(R.string.t_crea_backup_8a42), onDismiss = { if (!busy) askExportPw = false }) { pw ->
        busy = true
        scope.launch {
            try { exported = withContext(Dispatchers.Default) { Backup.seal(vault, pw) }; askExportPw = false }
            catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message)) }
            busy = false
        }
    }
    exported?.let { blob ->
        val link = Backup.LINK + blob
        AppDialog(tr(R.string.t_backup_pronto_72d3), { exported = null }, tr(R.string.s_chiudi), onConfirm = { exported = null }, icon = YIcons.Lock, dismissLabel = null) {
            Text(stringResource(R.string.s_cifrato_con_la_tua_password_conservalo), style = MaterialTheme.typography.bodyMedium)
            if (link.length <= MAX_QR) qrBitmap(link)?.let { b ->
                Image(b.asImageBitmap(), tr(R.string.t_codice_qr_del_backup_58f7), Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White))
                Text(stringResource(R.string.s_inquadralo_con_la_fotocamera_del_nuovo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Text(stringResource(R.string.s_troppo_grande_per_un_qr_contiene_certi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Button(onClick = { saver.launch("arrgh-backup.txt") }) { Text(stringResource(R.string.s_salva_file)) }
                OutlinedButton(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("backup", link).also {
                        if (android.os.Build.VERSION.SDK_INT >= 33) it.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
                    snack(tr(R.string.t_link_copiato_4827))
                }) { Text(stringResource(R.string.s_copia_link)) }
            }
        }
    }

    if (pasteDialog) {
        var t by remember { mutableStateOf("") }
        AppDialog(tr(R.string.t_incolla_il_backup_2c2f), { pasteDialog = false }, tr(R.string.t_avanti_516d), onConfirm = { importText = t; pasteDialog = false }, confirmEnabled = t.isNotBlank()) {
            OutlinedTextField(t, { t = it }, label = { Text(stringResource(R.string.s_link_o_codice_arrgh1)) }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6)
        }
    }
    importText?.let { text ->
        PasswordDialog(tr(R.string.t_apri_il_backup_2572), tr(R.string.t_inserisci_la_password_scelta_quand_4bed), confirmTwice = false, busy = busy, confirmLabel = tr(R.string.s_apri),
            onDismiss = { if (!busy) { importText = null; onPendingDone() } }) { pw ->
            busy = true
            scope.launch {
                try { merged = withContext(Dispatchers.Default) { Backup.open(text, pw) }; importText = null }
                catch (e: Backup.BadBackup) { snack(e.message ?: tr(R.string.t_backup_non_valido_aea0)) }
                catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
                busy = false
            }
        }
    }
    merged?.let { m ->
        val news = m.profiles.count { p -> vault.profiles.none { it.id == p.id } }
        val repl = m.profiles.size - news
        ConfirmDialog(tr(R.string.t_importare_il_backup_dac8), tr(R.string.t_servizi_e_token_nuovi_sostituiscon_ded2, m.profiles.size, m.tokens.size, news, repl), tr(R.string.t_importa_6b37),
            onConfirm = { onVault(Backup.merge(vault, m)); merged = null; onPendingDone(); snack(tr(R.string.t_backup_importato_0c11)) }, onDismiss = { merged = null; onPendingDone() })
    }

    Panel {
        Text(stringResource(R.string.s_il_backup_contiene_api_key_password_e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Button(onClick = { startExport() }, enabled = vault.profiles.isNotEmpty()) { Text(stringResource(R.string.s_esporta)) }
            OutlinedButton(onClick = { opener.launch(arrayOf("text/plain", "application/octet-stream")) }) { Text(stringResource(R.string.s_importa_file)) }
            OutlinedButton(onClick = { pasteDialog = true }) { Text(stringResource(R.string.s_incolla)) }
        }
    }
}

/** Dialogo per la password (con conferma ripetuta alla creazione). Mostra l'avanzamento perche' la derivazione della chiave e' volutamente lenta. */
@Composable
internal fun PasswordDialog(title: String, text: String, confirmTwice: Boolean, busy: Boolean, confirmLabel: String, onDismiss: () -> Unit, onOk: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val tooShort = confirmTwice && a.length < Backup.MIN_PASSWORD
    val mismatch = confirmTwice && a != b
    AppDialog(title, onDismiss, if (busy) tr(R.string.t_attendi_20e1) else confirmLabel, onConfirm = { onOk(a.toCharArray()) },
        confirmEnabled = !busy && a.isNotEmpty() && !tooShort && !mismatch, dismissEnabled = !busy, dismissOnOutside = !busy, icon = YIcons.Lock) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(a, { a = it }, label = { Text(stringResource(R.string.s_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), enabled = !busy)
        if (confirmTwice) {
            OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.s_ripeti_la_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), enabled = !busy,
                isError = b.isNotEmpty() && mismatch, supportingText = { if (a.isNotEmpty() && tooShort) Text(tr(R.string.t_almeno_caratteri_b9ad, Backup.MIN_PASSWORD)) else if (b.isNotEmpty() && mismatch) Text(stringResource(R.string.s_le_due_password_non_coincidono)) })
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
