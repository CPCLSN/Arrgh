package dev.arrgh.app.ui

import android.content.Intent
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.mono
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.CfToken
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.Services
import dev.arrgh.app.net.Tls
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private sealed interface Editor {
    data class ProfileEd(val p: Profile?) : Editor
    data class TokenEd(val t: CfToken?) : Editor
}

@Composable
fun SettingsScreen(vault: Vault, lockEnabled: Boolean, onVault: (Vault) -> Unit, onToggleLock: (Boolean) -> Unit, snack: (String) -> Unit,
                   bio: Biometrics? = null, pendingImport: String? = null, onPendingDone: () -> Unit = {}) {
    var editor by remember { mutableStateOf<Editor?>(null) }
    var delProfile by remember { mutableStateOf<Profile?>(null) }
    var delToken by remember { mutableStateOf<CfToken?>(null) }
    var showHealth by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close = { editor = null }

    editor?.let { e ->
        BackHandler { close() }
        when (e) {
            is Editor.ProfileEd -> ProfileForm(e.p, vault.tokens, onCancel = close) { p, newToken ->
                val tokens = if (newToken != null) vault.tokens + newToken else vault.tokens
                val profiles = if (vault.profiles.any { it.id == p.id }) vault.profiles.map { if (it.id == p.id) p else it } else vault.profiles + p
                onVault(Vault(profiles, tokens)); close()
            }
            is Editor.TokenEd -> TokenForm(e.t, onCancel = close) { t ->
                val tokens = if (vault.tokens.any { it.id == t.id }) vault.tokens.map { if (it.id == t.id) t else it } else vault.tokens + t
                onVault(vault.copy(tokens = tokens)); close()
            }
        }
        return
    }
    delProfile?.let { p ->
        ConfirmDialog(tr(R.string.t_eliminare_il_servizio_c4e9), tr(R.string.t_verra_rimosso_da_questo_telefono_7da0, p.name, p.type.label), tr(R.string.t_elimina_bc46),
            onConfirm = { onVault(vault.copy(profiles = vault.profiles - p)) }, onDismiss = { delProfile = null })
    }
    delToken?.let { t ->
        val users = vault.profiles.count { it.cfTokenId == t.id }
        if (users > 0) AppDialog(tr(R.string.t_token_in_uso_a2da), { delToken = null }, "OK", onConfirm = { delToken = null }, icon = YIcons.Info, dismissLabel = null) {
            Text(tr(R.string.n_token_usato, t.name, users), style = MaterialTheme.typography.bodyMedium)
        }
        else ConfirmDialog(tr(R.string.t_eliminare_il_token_41bb), "\"${t.name}\" verra' rimosso da questo telefono (su Cloudflare resta valido: revocalo da li').", tr(R.string.t_elimina_bc46),
            onConfirm = { onVault(vault.copy(tokens = vault.tokens - t)) }, onDismiss = { delToken = null })
    }

    if (showHealth) ServiceHealthDialog(vault) { showHealth = false }
    SettingsList(vault, lockEnabled, onEditProfile = { editor = Editor.ProfileEd(it) }, onDeleteProfile = { delProfile = it },
        onEditToken = { editor = Editor.TokenEd(it) }, onDeleteToken = { delToken = it }, onToggleLock = onToggleLock,
        onHealth = { showHealth = true },
        onDemo = { onVault(vault.copy(profiles = vault.profiles + dev.arrgh.app.net.Demo.profiles())) },
        onRemoveDemo = { onVault(dev.arrgh.app.net.Demo.withoutDemo(vault)) },
        backup = { BackupSection(vault, bio, onVault, snack, pendingImport, onPendingDone) },
        onWake = { p ->
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { dev.arrgh.app.net.Wol.send(p.mac!!, p.lanUrl?.let { u -> with(okhttp3.HttpUrl.Companion) { u.toHttpUrlOrNull()?.host } }) } }
                    .onSuccess { snack(tr(R.string.t_pacchetto_di_risveglio_inviato_a_52d7, p.name)) }
                    .onFailure { snack(tr(R.string.t_errore_7eae, it.message ?: it.javaClass.simpleName)) }
            }
        })
}

private fun serviceIcon(t: ServiceType) = when (t) {
    ServiceType.TRANSMISSION, ServiceType.QBITTORRENT, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET -> YIcons.Download; ServiceType.SONARR -> YIcons.Tv
    ServiceType.RADARR -> YIcons.Movie; ServiceType.TAUTULLI -> YIcons.Live; ServiceType.PROWLARR -> YIcons.Search; ServiceType.SEERR -> YIcons.Movie
}

/** Elenco delle impostazioni a sezioni (parte visiva, senza stato). */
@Composable
internal fun SettingsList(vault: Vault, lockEnabled: Boolean, onEditProfile: (Profile?) -> Unit, onDeleteProfile: (Profile) -> Unit,
                          onEditToken: (CfToken?) -> Unit, onDeleteToken: (CfToken) -> Unit, onToggleLock: (Boolean) -> Unit,
                          onWake: (Profile) -> Unit = {}, onHealth: () -> Unit = {}, onDemo: () -> Unit = {}, onRemoveDemo: () -> Unit = {}, backup: @Composable () -> Unit = {}) {
    val appearance = LocalAppearance.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.s)) {
        SectionHeader(stringResource(R.string.s_servizi), YIcons.Server)
        if (vault.profiles.isEmpty()) FirstRunGuide()
        if (vault.profiles.isEmpty()) OutlinedButton(onClick = onDemo) { Icon(YIcons.Play, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.d_prova_demo)) }
        if (dev.arrgh.app.net.Demo.hasDemo(vault)) {
            Callout(stringResource(R.string.d_demo_nota), Tone.Accent, YIcons.Info)
            OutlinedButton(onClick = onRemoveDemo) { Icon(YIcons.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.d_rimuovi_demo)) }
        }
        vault.profiles.forEach { p ->
            // tocca la scheda per modificare; il cestino elimina (con conferma)
            Surface(onClick = { onEditProfile(p) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(start = Space.m, top = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
                    Icon(serviceIcon(p.type), p.type.label, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(Space.m))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MetaLine(p.type.label, p.baseUrl.removePrefix("https://").removePrefix("http://"))
                        // HTTP e' ammesso solo verso indirizzi di casa: e' una scelta consapevole, non un allarme da ripetere su ogni riga
                        if (p.baseUrl.startsWith("http://")) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(YIcons.Lock, null, Modifier.size(13.dp), tint = toneColor(Tone.Warn)); Spacer(Modifier.width(Space.xs))
                            Text(stringResource(R.string.s_http_in_rete_di_casa_non_cifrato), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        p.cfTokenId?.let { id -> vault.tokens.firstOrNull { it.id == id }?.let {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(YIcons.Key, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(Space.xs))
                                Text(tr(R.string.t_token_cloudflare_a69c, it.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } } }
                    }
                    // la scheda intera apre la modifica; le azioni rare (sveglia, elimina) stanno nel menu, lontane dal pollice
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconAction(YIcons.More, tr(R.string.t_altre_azioni_per_b23d, p.name), { menu = true })
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.s_modifica)) }, leadingIcon = { Icon(YIcons.Edit, null) }, onClick = { menu = false; onEditProfile(p) })
                            val openPrefs = LocalOpenServiceSettings.current
                            if (hasServiceSettings(p) && openPrefs != null) DropdownMenuItem(text = { Text(stringResource(R.string.s_preferenze)) }, leadingIcon = { Icon(YIcons.Settings, null) },
                                onClick = { menu = false; openPrefs(p) })
                            if (p.mac != null) DropdownMenuItem(text = { Text(stringResource(R.string.s_sveglia_wake_on_lan)) }, leadingIcon = { Icon(YIcons.Power, null) }, onClick = { menu = false; onWake(p) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.s_elimina), color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(YIcons.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; onDeleteProfile(p) })
                        }
                    }
                }
            }
        }
        Button(onClick = { onEditProfile(null) }) { Icon(YIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_aggiungi_servizio)) }
        if (vault.profiles.isNotEmpty()) OutlinedButton(onClick = onHealth) { Icon(YIcons.Pulse, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_stato_dei_servizi)) }

        SectionHeader(stringResource(R.string.s_token_cloudflare_access), YIcons.Key, Modifier.padding(top = Space.m))
        Text(stringResource(R.string.s_salvali_una_volta_e_usali_in_piu_servi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        vault.tokens.forEach { t ->
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(start = Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = Space.s)) {
                        Text(t.name, style = MaterialTheme.typography.titleSmall)
                        Text(tr(R.string.n_usato_da, vault.profiles.count { it.cfTokenId == t.id }), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconAction(YIcons.Edit, tr(R.string.t_modifica_token_f435, t.name), { onEditToken(t) })
                    IconAction(YIcons.Delete, tr(R.string.t_elimina_token_ee95, t.name), { onDeleteToken(t) })
                }
            }
        }
        OutlinedButton(onClick = { onEditToken(null) }) { Icon(YIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_aggiungi_token)) }

        SectionHeader(stringResource(R.string.s_sicurezza), YIcons.Lock, Modifier.padding(top = Space.m))
        Panel {
            SwitchRow(tr(R.string.t_blocco_con_biometria_o_pin_2f00), lockEnabled, onToggleLock,
                supporting = if (lockEnabled) tr(R.string.t_l_app_chiede_lo_sblocco_all_apertu_cacc)
                             else tr(R.string.t_spento_chi_usa_il_telefono_sblocca_e81e))
            if (!lockEnabled) Callout(stringResource(R.string.s_consigliato_tenerlo_attivo_i_servizi_s), Tone.Warn, YIcons.Warning)
        }

        SectionHeader(stringResource(R.string.s_backup), YIcons.Lock, Modifier.padding(top = Space.m))
        backup()

        SectionHeader(stringResource(R.string.s_notifiche), YIcons.Pulse, Modifier.padding(top = Space.m))
        NotifySettings(vault, lockEnabled)

        SectionHeader(stringResource(R.string.s_widget), YIcons.Pulse, Modifier.padding(top = Space.m))
        WidgetSettings(vault)

        SectionHeader(stringResource(R.string.s_aspetto), YIcons.Palette, Modifier.padding(top = Space.m))
        StylePicker(appearance.style, appearance.setStyle)
        Text(stringResource(R.string.s_il_tema_chiaro_o_scuro_segue_quello_de), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        run {
            val ictx = LocalContext.current
            var icon by remember { mutableStateOf(AppIcon.current(ictx)) }
            Text(stringResource(R.string.i_icona_app), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Space.s))
            RadioRow(stringResource(R.string.i_icona_teschio), null, icon == AppIcon.DEFAULT) { AppIcon.set(ictx, AppIcon.DEFAULT); icon = AppIcon.DEFAULT }
            RadioRow(stringResource(R.string.i_icona_nave), null, icon == AppIcon.PLAIN) { AppIcon.set(ictx, AppIcon.PLAIN); icon = AppIcon.PLAIN }
            Text(stringResource(R.string.i_icona_nota), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionHeader(stringResource(R.string.s_informazioni), YIcons.Info, Modifier.padding(top = Space.m))
        Panel {
            val ctx = LocalContext.current
            val ver = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
            Text(tr(R.string.t_arrgh_versione_8c41, ver), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.s_arrgh_remains_gloriously_homemade_i_da),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.s_software_libero_gpl_3_0_gnu_general_pu),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.s_le_copertine_dei_download_e_di_esplora),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                // nessun dato parte dall'app: si apre il client di posta con versione dell'app e di Android, che l'utente vede e puo' cancellare
                TextButton(onClick = {
                    val body = "ARRGH $ver, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n\n"
                    val i = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:support@arrgh.app"))
                        .putExtra(Intent.EXTRA_SUBJECT, "ARRGH $ver").putExtra(Intent.EXTRA_TEXT, body)
                    runCatching { ctx.startActivity(i) }
                }) { Text(stringResource(R.string.d_invia_feedback)) }
                TextButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://arrgh.app/privacy/en/".let { if (dev.arrgh.app.appLocale().language == "it") "https://arrgh.app/privacy/" else it }))) } }) {
                    Text(stringResource(R.string.d_privacy))
                }
            }
        }
    }
}

@Composable
internal fun TokenForm(initial: CfToken?, onCancel: () -> Unit, onSave: (CfToken) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var id by remember { mutableStateOf(initial?.clientId ?: "") }
    var secret by remember { mutableStateOf(initial?.clientSecret ?: "") }
    var msg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(if (initial == null) tr(R.string.t_nuovo_token_de80) else tr(R.string.t_modifica_token_0316), style = MaterialTheme.typography.titleLarge)
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.s_nome_es_casa)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(id, { id = it }, label = { Text(stringResource(R.string.s_cf_access_client_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(secret, { secret = it }, label = { Text(stringResource(R.string.s_cf_access_client_secret)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
        }
        msg?.let { ErrorBanner(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.s_annulla)) }
            Button(onClick = {
                if (name.isBlank() || id.isBlank() || secret.isBlank()) msg = tr(R.string.t_compila_tutti_i_campi_f25a)
                else onSave(CfToken(initial?.id ?: UUID.randomUUID().toString(), name.trim(), id.trim(), secret.trim()))
            }) { Text(stringResource(R.string.s_salva)) }
        }
    }
}

private const val NONE = "none"
private const val MANUAL = "manual"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ProfileForm(initial: Profile?, tokens: List<CfToken>, onCancel: () -> Unit, onSave: (Profile, CfToken?) -> Unit) {
    var type by remember { mutableStateOf(initial?.type ?: ServiceType.TRANSMISSION) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.baseUrl ?: "https://") }
    var user by remember { mutableStateOf(initial?.user ?: "") }
    var secret by remember { mutableStateOf(initial?.secret ?: "") }
    val hasManual = initial?.headers?.containsKey("CF-Access-Client-Id") == true
    var cfChoice by remember { mutableStateOf(initial?.cfTokenId ?: if (hasManual) MANUAL else NONE) }
    var cfId by remember { mutableStateOf(initial?.headers?.get("CF-Access-Client-Id") ?: "") }
    var cfSecret by remember { mutableStateOf(initial?.headers?.get("CF-Access-Client-Secret") ?: "") }
    var lan by remember { mutableStateOf(initial?.lanUrl ?: "") }
    var mac by remember { mutableStateOf(initial?.mac ?: "") }
    val cfNames = setOf("CF-Access-Client-Id", "CF-Access-Client-Secret")
    var hdrText by remember { mutableStateOf(initial?.headers.orEmpty().filterKeys { it !in cfNames }.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
    var saveToken by remember { mutableStateOf(false) }
    var tokenName by remember { mutableStateOf("") }
    var tlsMode by remember { mutableStateOf(when { initial?.caPem != null -> "ca"; initial?.pin != null -> "pin"; else -> "sys" }) }
    var pin by remember { mutableStateOf(initial?.pin) }
    var allowHttp by remember { mutableStateOf(initial?.allowHttp ?: false) }
    var caPem by remember { mutableStateOf(initial?.caPem) }
    var caInfo by remember { mutableStateOf<String?>(initial?.caPem?.let { runCatching { Tls.parsePem(it).subjectX500Principal.name }.getOrNull() }) }
    var certDialog by remember { mutableStateOf<java.security.cert.X509Certificate?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val isArr = type.apiKey
    val caPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.take(20000).toByteArray().decodeToString()
            val c = Tls.parsePem(text); caPem = text; caInfo = c.subjectX500Principal.name; msg = null
        } catch (e: Exception) { msg = tr(R.string.t_file_non_valido_serve_un_certifica_fea7) }
    }
    certDialog?.let { c ->
        AppDialog(tr(R.string.t_fidarsi_di_questo_certificato_4d0e), { certDialog = null }, tr(R.string.t_fidati_e_fissa_8813), icon = YIcons.Shield,
            onConfirm = { pin = Tls.sha256Hex(c); certDialog = null; msg = null }) {
            Text(tr(R.string.t_soggetto_a44d, c.subjectX500Principal.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(tr(R.string.t_emesso_da_cd68, c.issuerX500Principal.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(tr(R.string.t_scade_caba, c.notAfter), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.s_sha_256), style = MaterialTheme.typography.labelMedium)
            Text(Tls.colon(Tls.sha256Hex(c)), style = MaterialTheme.typography.bodySmall.mono(), color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(Space.s))
            Callout(stringResource(R.string.s_controlla_limpronta_sul_server_prima_d), Tone.Warn, YIcons.Warning)
        }
    }

    /** Restituisce (profilo da salvare, eventuale nuovo token) oppure null se i dati non sono validi. */
    fun build(): Pair<Profile, CfToken?>? {
        val isHttp = url.trim().startsWith("http://", ignoreCase = true)
        val u = Profile.validateUrl(url, allowHttp && isHttp)
        val lanTrim = lan.trim()
        val lanHttp = lanTrim.startsWith("http://", ignoreCase = true)
        val lanOk = if (lanTrim.isEmpty()) null else Profile.validateUrl(lanTrim, allowHttp && lanHttp)
        val macNorm = if (mac.isBlank()) null else Profile.normalizeMac(mac)
        val (customHeaders, headerErr) = Profile.parseHeaderLines(hdrText)
        msg = when {
            (isHttp || lanHttp) && !allowHttp -> tr(R.string.t_per_usare_http_spunta_la_conferma_362a)
            lanTrim.isNotEmpty() && lanOk == null -> tr(R.string.t_l_indirizzo_di_casa_non_e_valido_s_34fe)
            mac.isNotBlank() && macNorm == null -> tr(R.string.t_mac_non_valido_usa_il_formato_aa_b_4854)
            headerErr != null -> headerErr
            isHttp && !allowHttp -> tr(R.string.t_per_usare_http_spunta_la_conferma_362a)
            name.isBlank() -> tr(R.string.t_il_nome_e_obbligatorio_7ecb)
            u == null -> tr(R.string.t_serve_un_url_https_o_http_se_conse_bf0b)
            isArr && secret.isBlank() -> tr(R.string.t_serve_l_api_key_0618)
            tlsMode == "pin" && pin == null -> tr(R.string.t_fissa_il_certificato_del_server_op_210b)
            tlsMode == "ca" && caPem == null -> tr(R.string.t_scegli_il_file_della_ca_oppure_sce_be75)
            cfChoice == MANUAL && (cfId.isBlank() || cfSecret.isBlank()) -> tr(R.string.t_compila_id_e_secret_del_token_oppu_9371)
            cfChoice == MANUAL && saveToken && tokenName.isBlank() -> tr(R.string.t_dai_un_nome_al_token_da_salvare_6c98)
            else -> null
        }
        if (msg != null || u == null) return null
        val newToken = if (cfChoice == MANUAL && saveToken) CfToken(UUID.randomUUID().toString(), tokenName.trim(), cfId.trim(), cfSecret.trim()) else null
        val manual = customHeaders + (if (cfChoice == MANUAL && newToken == null)
            mapOf("CF-Access-Client-Id" to cfId.trim(), "CF-Access-Client-Secret" to cfSecret.trim()) else emptyMap())
        val ref = newToken?.id ?: tokens.firstOrNull { it.id == cfChoice }?.id
        return Profile(initial?.id ?: UUID.randomUUID().toString(), name.trim(), type, u, if (isArr) "" else user, secret, manual, ref, if (tlsMode == "pin") pin else null, if (tlsMode == "ca") caPem else null, allowHttp && (isHttp || lanHttp), lanOk, macNorm) to newToken
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(if (initial == null) tr(R.string.t_nuovo_servizio_debc) else tr(R.string.t_modifica_servizio_8997), style = MaterialTheme.typography.titleLarge)
        if (initial == null) Panel {
            Text(stringResource(R.string.s_servizio), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                ServiceType.entries.forEach { t -> FilterChip(type == t, { type = t; ok = null }, label = { Text(t.label) },
                    leadingIcon = { Icon(serviceIcon(t), null, Modifier.size(18.dp)) }) }
            }
        }

        FormSection(tr(R.string.t_connessione_e585), YIcons.Server) {
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.s_nome)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.s_url_https_consigliato)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FormHint(tr(R.string.g_hint_url, defaultPort(type)))
            if (url.trim().startsWith("http://", ignoreCase = true) || lan.trim().startsWith("http://", ignoreCase = true)) {
                Callout(stringResource(R.string.s_connessione_non_cifrata_api_key_passwo),
                    Tone.Error, YIcons.Warning)
                CheckRow(tr(R.string.t_ho_capito_consenti_http_per_questo_28cb), allowHttp, { allowHttp = it })
            }
            if (type.usesUser) OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.s_utente_opzionale)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it }, label = { Text(if (isArr) "API key" else tr(R.string.t_password_opzionale_130e)) },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (isArr) FormHint(tr(R.string.g_hint_key))
        }

        FormSection(tr(R.string.t_rete_di_casa_e_risveglio_af04), YIcons.Pulse) {
            OutlinedTextField(lan, { lan = it }, label = { Text(stringResource(R.string.s_indirizzo_di_casa_opzionale)) }, placeholder = { Text(stringResource(R.string.s_http_192_168_1_10_7878)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            FormHint(tr(R.string.t_se_risponde_l_app_usa_questo_indir_2a2c))
            OutlinedTextField(mac, { mac = it }, label = { Text(stringResource(R.string.s_mac_del_server_per_wake_on_lan_opziona)) }, placeholder = { Text(stringResource(R.string.s_aa_bb_cc_dd_ee_ff)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }

        FormSection(tr(R.string.t_header_http_personalizzati_90d9), YIcons.Key) {
            OutlinedTextField(hdrText, { hdrText = it }, label = { Text(stringResource(R.string.s_un_header_per_riga_nome_valore)) }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth())
            FormHint(tr(R.string.t_per_reverse_proxy_e_accessi_partic_2867))
        }

        FormSection(tr(R.string.t_certificato_https_fe12), YIcons.Shield) {
            val modes = listOf("sys" to tr(R.string.x_tls_sistema), "pin" to tr(R.string.t_fissa_484e), "ca" to tr(R.string.x_tls_ca))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (k, l) -> SegmentedButton(tlsMode == k, { tlsMode = k }, SegmentedButtonDefaults.itemShape(i, modes.size), icon = {}) {
                    Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            }
            when (tlsMode) {
                "sys" -> FormHint(tr(R.string.t_usa_le_ca_del_telefono_certificati_cb8f))
                "pin" -> {
                    FormHint(tr(R.string.t_fissa_il_certificato_del_server_l_1369))
                    pin?.let { StatusChip(tr(R.string.x_fissato, Tls.colon(it).take(23)) + "…", Tone.Ok, YIcons.Check) }
                        ?: StatusChip(stringResource(R.string.s_nessun_certificato_fissato), Tone.Warn, YIcons.Warning)
                    OutlinedButton(onClick = {
                        val u = Profile.validateUrl(url)
                        if (u == null) { msg = tr(R.string.y_url_https); return@OutlinedButton }
                        val h = android.net.Uri.parse(u)
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { Tls.fetchChain(h.host!!, if (h.port > 0) h.port else 443) } }
                                .onSuccess { chain -> if (chain.isEmpty()) msg = tr(R.string.t_il_server_non_ha_presentato_certif_5fec) else { certDialog = chain[0]; msg = null } }
                                .onFailure { msg = tr(R.string.t_impossibile_leggere_il_certificato_9b54, it.message ?: it.javaClass.simpleName) }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Icon(YIcons.Shield, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_recupera_e_verifica_certificato)) }
                }
                else -> {
                    FormHint(tr(R.string.t_usa_solo_la_tua_ca_come_radice_di_864b))
                    caInfo?.let { StatusChip("CA: $it", Tone.Ok, YIcons.Check) }
                        ?: StatusChip(stringResource(R.string.s_nessuna_ca_importata_es_root_crt_di_ca), Tone.Warn, YIcons.Warning)
                    OutlinedButton(onClick = { caPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(YIcons.File, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_scegli_file_crt_pem)) }
                }
            }
        }

        FormSection(tr(R.string.t_cloudflare_access_bb9d), YIcons.Key) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                FilterChip(cfChoice == NONE, { cfChoice = NONE }, label = { Text(stringResource(R.string.s_nessuno)) })
                tokens.forEach { t -> FilterChip(cfChoice == t.id, { cfChoice = t.id }, label = { Text(t.name) }) }
                FilterChip(cfChoice == MANUAL, { cfChoice = MANUAL }, label = { Text(stringResource(R.string.s_nuovo_manuale)) })
            }
            if (cfChoice == MANUAL) {
                OutlinedTextField(cfId, { cfId = it }, label = { Text(stringResource(R.string.s_cf_access_client_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cfSecret, { cfSecret = it }, label = { Text(stringResource(R.string.s_cf_access_client_secret)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                CheckRow(tr(R.string.t_salva_come_token_riutilizzabile_7aad), saveToken, { saveToken = it })
                if (saveToken) OutlinedTextField(tokenName, { tokenName = it }, label = { Text(stringResource(R.string.s_nome_del_token)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }

        msg?.let { ErrorBanner(it) }
        ok?.let { Callout(it, Tone.Ok, YIcons.CheckCircle) }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.s_annulla)) }
            OutlinedButton(enabled = !testing, onClick = {
                val (p, nt) = build() ?: return@OutlinedButton
                val resolved = p.resolved(listOfNotNull(nt) + tokens)
                testing = true; ok = null; msg = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { Services.test(resolved) } }
                        .onSuccess { ok = tr(R.string.t_connesso_b5a3, it) }
                        .onFailure { msg = dev.arrgh.app.net.describeError(it) + (if (it is javax.net.ssl.SSLException) "\n" + tr(R.string.g_hint_tls) else "") }
                    testing = false
                }
            }) { Icon(YIcons.Pulse, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(if (testing) tr(R.string.t_provo_7b57) else tr(R.string.t_prova_connessione_dcf7)) }
            Button(onClick = { build()?.let { (p, nt) -> onSave(p, nt) } }) { Text(stringResource(R.string.s_salva)) }
        }
    }
}

@Composable
private fun FormSection(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        SectionHeader(title, icon, Modifier.padding(bottom = Space.xs))
        Column(verticalArrangement = Arrangement.spacedBy(Space.s), content = content)
    }
}

@Composable
private fun FormHint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)


/** Scelta dello stile: tre riquadri con un'anteprima dei colori (fondo, superfici, accenti), come i temi di Ruddarr. */
@Composable
internal fun StylePicker(current: dev.arrgh.app.ui.theme.AppStyle, onPick: (dev.arrgh.app.ui.theme.AppStyle) -> Unit) {
    val T = dev.arrgh.app.ui.theme.ServiceTint
    val looks = listOf(
        Triple(dev.arrgh.app.ui.theme.AppStyle.NOTTE, listOf(Color(0xFF111218), Color(0xFF21242D)), listOf(T.Transmission, T.Radarr, T.Sonarr, T.Prowlarr)),
        Triple(dev.arrgh.app.ui.theme.AppStyle.BANDIERA, listOf(Color(0xFF000000), Color(0xFF1A1A1A)), listOf(Color(0xFFFFC93C), Color(0xFFFFC93C), Color(0xFFF5F5F5))),
        Triple(dev.arrgh.app.ui.theme.AppStyle.DINAMICO, listOf(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.colorScheme.surfaceContainerHigh),
            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary)),
    )
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        looks.forEach { (st, bg, dots) ->
            val on = st == current
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                .border(if (on) 2.dp else 1.dp, if (on) dev.arrgh.app.ui.theme.ArrghTheme.tintInk else lineColor(2f), MaterialTheme.shapes.medium)
                .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { onPick(st) }).padding(Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.small)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(dots.first().copy(alpha = 0.55f), bg[0], bg[0])))) {
                    Row(Modifier.align(Alignment.BottomStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        dots.forEach { Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(it)) }
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp).width(26.dp).height(10.dp).clip(MaterialTheme.shapes.extraSmall).background(bg[1]))
                }
                Text(st.label, style = MaterialTheme.typography.labelLarge, maxLines = 2)
            }
        }
    }
}


/** Porta predefinita del servizio, per il suggerimento sotto l'indirizzo. */
private fun defaultPort(t: ServiceType) = when (t) {
    ServiceType.SONARR -> 8989; ServiceType.RADARR -> 7878; ServiceType.PROWLARR -> 9696; ServiceType.TRANSMISSION -> 9091
    ServiceType.TAUTULLI -> 8181; ServiceType.QBITTORRENT -> 8080; ServiceType.SABNZBD -> 8080; ServiceType.NZBGET -> 6789
    ServiceType.DELUGE -> 8112; ServiceType.SEERR -> 5055
}

/** Guida in tre passi, mostrata solo finche' non c'e' nessun servizio. */
@Composable
private fun FirstRunGuide() {
    Panel {
        Text(stringResource(R.string.g_titolo), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.g_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(R.string.g_passo1, R.string.g_passo2, R.string.g_passo3).forEachIndexed { i, id ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(id), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}
