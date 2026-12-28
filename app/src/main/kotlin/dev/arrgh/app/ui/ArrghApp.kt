package dev.arrgh.app.ui

import dev.arrgh.app.tr
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.arrgh.app.R
import dev.arrgh.app.data.Vault
import dev.arrgh.app.data.SecureStore
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.ArrghTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/** Le 4 schede per intenzione (indici 0-3): Plancia, Download, Libreria, Cerca. 4 = Impostazioni, 5 = Plex. */
internal class NavItem(val label: String, val title: String, val icon: ImageVector)
internal val NAV = listOf(
    NavItem(tr(R.string.s_plancia), tr(R.string.s_plancia), YIcons.Gauge),
    NavItem(tr(R.string.t_download_801a), tr(R.string.t_download_801a), YIcons.Download),
    NavItem(tr(R.string.t_libreria_7f26), tr(R.string.t_libreria_7f26), YIcons.Movie),
    NavItem(tr(R.string.t_esplora_d759), tr(R.string.t_esplora_d759), YIcons.Explore),
)
private const val SETTINGS = 4 // pagine fuori dalla barra: impostazioni e Plex (aperto dalla Plancia o dal registro di bordo)
private const val PLEX = 5
private const val RELOCK_MS = 30_000L

/** Preferenza solo estetica (non segreta): colori dinamici Material You. */
internal class Appearance(val style: dev.arrgh.app.ui.theme.AppStyle, val setStyle: (dev.arrgh.app.ui.theme.AppStyle) -> Unit) { val dynamic get() = style == dev.arrgh.app.ui.theme.AppStyle.DINAMICO }
internal val LocalAppearance = compositionLocalOf { Appearance(dev.arrgh.app.ui.theme.AppStyle.NOTTE) {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArrghApp(act: FragmentActivity, incoming: Incoming?, onIncomingDone: () -> Unit) {
    val store = remember { SecureStore(act) }
    val bio = remember { Biometrics(act) }
    val appName = stringResource(R.string.app_name)
    var vault by remember { mutableStateOf<Vault?>(null) } // null = bloccata
    var lockEnabled by remember { mutableStateOf(store.lockEnabled()) }
    var tab by remember { mutableIntStateOf(0) }
    var backTab by remember { mutableIntStateOf(0) } // dove tornare chiudendo le impostazioni
    var dlSub by rememberSaveable { mutableIntStateOf(0) }
    var libSub by rememberSaveable { mutableIntStateOf(0) }
    var searchSub by rememberSaveable { mutableIntStateOf(0) }
    var showSpeed by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    var error by remember { mutableStateOf<String?>(null) }
    var stoppedAt by remember { mutableLongStateOf(0L) }
    val snackHost = remember { SnackbarHostState() }
    val snackScope = rememberCoroutineScope()
    val snack: (String) -> Unit = { m -> snackScope.launch { snackHost.showSnackbar(m) } }
    val prefs = remember { uiPrefs(act) }
    // stile: chi aveva attivato i colori dinamici li ritrova; tutti gli altri passano al nuovo tr(R.string.t_notte_00b5)
    var style by remember { mutableStateOf(dev.arrgh.app.ui.theme.AppStyle.of(prefs.getString("style", if (prefs.getBoolean("dynamic_color", false)) "dinamico" else null))) }
    // istantanea per il widget: solo le voci scelte, scritta mentre l'app e' sbloccata (il widget non ha credenziali ne' rete)
    LaunchedEffect(vault) {
        val vv = vault ?: return@LaunchedEffect
        // notifiche accese: la copia degli accessi per il controllo in background segue ogni modifica dei servizi
        if (dev.arrgh.app.notify.NotifyPrefs.enabled(act)) withContext(Dispatchers.IO) {
            runCatching { dev.arrgh.app.notify.NotifyVault.save(act, vv); dev.arrgh.app.notify.Watch.schedule(act) }
        }
        while (true) {
            withContext(Dispatchers.IO) { runCatching { dev.arrgh.app.widget.WidgetSnapshot.refresh(act, vv) } }
            delay(60_000)
        }
    }
    var importBlob by remember { mutableStateOf<String?>(null) } // backup arrivato da link o QR, in attesa della password

    fun open() {
        try { val v = store.load(); vault = v; tab = if (v.profiles.isEmpty()) SETTINGS else 0 }
        catch (e: Exception) { error = tr(R.string.t_impossibile_aprire_i_dati_304b, e.javaClass.simpleName) }
    }
    fun unlock() {
        error = null
        // SOLO build di debug, per l'emulatore di sviluppo: un file messo con `adb run-as` in files/ viene unito al vault e cancellato.
        // Mai su un vault bloccato con dati (servirebbe lo sblocco); su un'installazione nuova spegne il blocco, che l'emulatore non ha.
        if (dev.arrgh.app.BuildConfig.DEBUG) java.io.File(act.filesDir, "debug_vault.json").takeIf { it.exists() }?.let { f ->
            runCatching {
                if (store.lockEnabled() && store.isEmpty()) store.switchLock(false, Vault())
                if (!store.lockEnabled()) store.save(dev.arrgh.app.data.Backup.merge(store.load(), Vault.fromJson(f.readText())))
            }
            f.delete(); lockEnabled = store.lockEnabled()
        }
        if (!store.lockEnabled()) { open(); return }
        if (!bio.available()) { error = tr(R.string.y_imposta_blocco, appName); return }
        bio.prompt(onOk = { open() }, onFail = { error = it })
    }
    // salva; se la finestra di sblocco e' scaduta chiede di nuovo lo sblocco e riprova
    fun update(v: Vault) {
        try { store.save(v); vault = v }
        catch (e: android.security.keystore.UserNotAuthenticatedException) {
            bio.prompt(onOk = { store.save(v); vault = v }, onFail = { error = it })
        }
    }
    // attiva/disattiva il blocco: chiede sempre una conferma di identita' (biometria o PIN)
    fun setLock(enable: Boolean) {
        val v = vault ?: return
        if (!bio.available()) {
            if (enable) { snack(tr(R.string.t_imposta_prima_un_blocco_schermo_su_ea22)); return }
            // senza blocco schermo non c'e' nulla da confermare
            store.switchLock(false, v); lockEnabled = false; return
        }
        bio.prompt(onOk = {
            try { store.switchLock(enable, v); lockEnabled = enable; snack(if (enable) tr(R.string.t_blocco_attivato_37c5) else tr(R.string.t_blocco_disattivato_45f4)) }
            catch (e: Exception) { snack(tr(R.string.t_operazione_non_riuscita_af5c, e.javaClass.simpleName)) }
        }, onFail = { snack(it) }, title = if (enable) tr(R.string.t_attiva_il_blocco_6f3b) else tr(R.string.t_disattiva_il_blocco_f582))
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) stoppedAt = System.currentTimeMillis()
            if (ev == Lifecycle.Event.ON_START) {
                val away = System.currentTimeMillis() - stoppedAt
                if (lockEnabled && vault != null && stoppedAt != 0L && away > RELOCK_MS) vault = null // blocca e svuota la memoria
                if (vault == null) unlock()
            }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }

    val appearance = Appearance(style) { s -> style = s; prefs.edit().putString("style", s.key).apply() }
    ArrghTheme(style = style) {
        val v = vault
        if (v == null) {
            LockScreen(appName, error, onUnlock = { unlock() })
            return@ArrghTheme
        }
        incoming?.takeIf { it.backup == null }?.let { IncomingDialog(it, v, snack, onIncomingDone) }
        LaunchedEffect(incoming) { incoming?.backup?.let { importBlob = it; tab = SETTINGS; onIncomingDone() } }
        val clients = v.profiles.filter { it.type.isDownloadClient }.map { it.resolved(v.tokens) }
        val others = v.profiles.filter { !it.type.isDownloadClient }.map { it.resolved(v.tokens) }
        val hub = rememberHub(clients, others)
        val xTabs = exploreTabs(v.profiles.any { it.type == ServiceType.PROWLARR }, v.profiles.any { it.type == ServiceType.SEERR }, v.profiles.any { it.type == ServiceType.TAUTULLI })
        val openSettings = { if (tab != SETTINGS) { if (tab != PLEX) backTab = tab; tab = SETTINGS } }
        val openPlex = { if (tab != PLEX) { if (tab != SETTINGS) backTab = tab; tab = PLEX } }
        // Dalla schermata principale serve un secondo Indietro entro 2 secondi per uscire (registrato per primo: gli altri hanno la precedenza).
        var lastBack by remember { mutableLongStateOf(0L) }
        BackHandler(enabled = vault != null) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastBack < 2000) act.finish()
            else { lastBack = now; android.widget.Toast.makeText(act, tr(R.string.x_indietro_esci), android.widget.Toast.LENGTH_SHORT).show() }
        }
        BackHandler(enabled = tab == SETTINGS || tab == PLEX) { tab = backTab }
        BackHandler(enabled = drawer.isOpen) { snackScope.launch { drawer.close() } }
        val go: (Dest) -> Unit = { d ->
            snackScope.launch { drawer.close() }
            when (d) {
                Dest.DOWNLOAD_ATTIVITA -> { tab = 1; dlSub = 0 }; Dest.DOWNLOAD_TRANSMISSION -> { tab = 1; dlSub = 1 }
                Dest.FILM -> { tab = 2; libSub = 0 }; Dest.SERIE -> { tab = 2; libSub = 1 }
                Dest.RELEASE -> { tab = 3; searchSub = xTabs.indexOf("Release").coerceAtLeast(0) }; Dest.RICHIESTE -> { tab = 3; searchSub = xTabs.indexOf(tr(R.string.t_richieste_2776)).coerceAtLeast(0) }
                Dest.PLEX -> openPlex(); Dest.SETTINGS -> openSettings()
            }
        }
        val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        // tinta della sezione (stile nzb360): cambia con la scheda e con il servizio aperto, con una dissolvenza
        val sectionTint = when {
            style == dev.arrgh.app.ui.theme.AppStyle.BANDIERA -> androidx.compose.ui.graphics.Color.Unspecified
            tab == 1 -> when { dlSub == 1 -> dev.arrgh.app.ui.theme.ServiceTint.Transmission
                else -> when (clients.firstOrNull()?.type) { ServiceType.QBITTORRENT -> dev.arrgh.app.ui.theme.ServiceTint.Qbittorrent; ServiceType.DELUGE -> dev.arrgh.app.ui.theme.ServiceTint.Deluge; ServiceType.SABNZBD -> dev.arrgh.app.ui.theme.ServiceTint.Sabnzbd
                    ServiceType.NZBGET -> dev.arrgh.app.ui.theme.ServiceTint.Nzbget; else -> dev.arrgh.app.ui.theme.ServiceTint.Transmission } }
            tab == 2 -> when (libSub) { 0 -> dev.arrgh.app.ui.theme.ServiceTint.Radarr; 1 -> dev.arrgh.app.ui.theme.ServiceTint.Sonarr; else -> dev.arrgh.app.ui.theme.ServiceTint.Calendar }
            tab == 3 -> if (xTabs.getOrNull(searchSub) == "Release") dev.arrgh.app.ui.theme.ServiceTint.Prowlarr else dev.arrgh.app.ui.theme.ServiceTint.Seerr
            tab == PLEX -> dev.arrgh.app.ui.theme.ServiceTint.Plex
            else -> dev.arrgh.app.ui.theme.ServiceTint.Brand
        }
        val animTint by androidx.compose.animation.animateColorAsState(if (sectionTint == androidx.compose.ui.graphics.Color.Unspecified) ArrghTheme.status.brand else sectionTint,
            androidx.compose.animation.core.tween(450), label = "tinta")
        var svcPrefs by remember { mutableStateOf<dev.arrgh.app.data.Profile?>(null) }
        svcPrefs?.let { p -> ServiceSettingsDialog(p) { svcPrefs = null } }
        CompositionLocalProvider(LocalOpenSettings provides openSettings, LocalAppearance provides appearance,
            LocalOpenServiceSettings provides { p: dev.arrgh.app.data.Profile -> svcPrefs = p },
            dev.arrgh.app.ui.theme.LocalTint provides animTint) {
        // in "Notte" anche pulsanti, interruttori e pulsante Aggiungi seguono la tinta della sezione
        val baseScheme = MaterialTheme.colorScheme
        val tinted = if (style == dev.arrgh.app.ui.theme.AppStyle.NOTTE) {
            val ink = ArrghTheme.tintInk; val on = ArrghTheme.onTint
            baseScheme.copy(primary = if (ArrghTheme.status.dark) animTint else ink, onPrimary = if (ArrghTheme.status.dark) on else androidx.compose.ui.graphics.Color.White,
                primaryContainer = animTint, onPrimaryContainer = on)
        } else baseScheme
        MaterialTheme(colorScheme = tinted, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            AmbientHost {
            BoxWithConstraints {
            val wide = maxWidth >= 600.dp // orizzontale/tablet: barra laterale al posto di quella in basso
            ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = tab < SETTINGS, drawerContent = {
                ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    BoardLog(v.profiles.map { it.resolved(v.tokens) }, hub, lockEnabled, go,
                        onWake = { p -> snackScope.launch {
                            runCatching { withContext(Dispatchers.IO) { dev.arrgh.app.net.Wol.send(p.mac!!, p.lanUrl?.let { u -> with(okhttp3.HttpUrl.Companion) { u.toHttpUrlOrNull()?.host } }) } }
                                .onSuccess { snack(tr(R.string.t_pacchetto_di_risveglio_inviato_a_52d7, p.name)) }.onFailure { snack(tr(R.string.t_errore_7eae, it.message ?: it.javaClass.simpleName)) } } },
                        onAdd = { snackScope.launch { drawer.close() }; openSettings() })
                }
            }) {
            Row {
            if (wide) AppNavRail(selected = tab, onSelect = { tab = it }, badges = mapOf(1 to hub.active))
            Scaffold(
                containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
                topBar = {
                    if (tab >= SETTINGS) TopAppBar(
                        title = { ScreenTitle(if (tab == SETTINGS) tr(R.string.s_impostazioni) else "Plex") },
                        navigationIcon = {
                            // la freccia passa dal tasto Indietro: chiude prima l'eventuale modulo aperto nelle impostazioni
                            IconAction(YIcons.Back, tr(R.string.t_indietro_41b7), { backDispatcher?.onBackPressed() ?: run { tab = backTab } })
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                    ) else Box(Modifier.statusBarsPadding()) { Timone(hub, onMenu = { snackScope.launch { drawer.open() } }, onOpen = { showSpeed = true }) }
                },
                snackbarHost = {
                    SnackbarHost(snackHost) { d ->
                        Snackbar(d, shape = MaterialTheme.shapes.small, containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface, actionColor = MaterialTheme.colorScheme.inversePrimary)
                    }
                },
                bottomBar = { if (!wide && tab < SETTINGS) AppNavBar(selected = tab, onSelect = { tab = it }, badges = mapOf(1 to hub.active)) },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    fun first(t: ServiceType) = v.profiles.firstOrNull { it.type == t }?.resolved(v.tokens)
                    when (tab) {
                        0 -> DashboardScreen(v, hub, snack, goDownloads = { tab = 1; dlSub = 0 }, goLibrary = { tab = 2 }, goPlex = openPlex, goServices = { snackScope.launch { drawer.open() } })
                        1 -> DownloadsHost(clients, hub, bio, snack, first(ServiceType.RADARR), first(ServiceType.SONARR), dlSub) { dlSub = it }
                        2 -> LibraryHost(first(ServiceType.RADARR), first(ServiceType.SONARR), bio, snack, libSub) { libSub = it }
                        3 -> ExploreHost(first(ServiceType.PROWLARR), first(ServiceType.SEERR), first(ServiceType.TAUTULLI), snack, searchSub) { searchSub = it }
                        SETTINGS -> SettingsScreen(v, lockEnabled, { update(it) }, { setLock(it) }, snack, bio, importBlob, { importBlob = null })
                        PLEX -> PlexScreen(first(ServiceType.TAUTULLI), snack)
                        else -> EmptyBox(stringResource(R.string.s_in_arrivo))
                    }
                }
            }
            } // Row
            } // ModalNavigationDrawer
            if (showSpeed) SpeedSheet(hub, snack) { showSpeed = false }
            } // BoxWithConstraints
            } // AmbientHost
        } // MaterialTheme tinta
        }
    }
}

/** Titolo grande della schermata (pesante, stretto), letto come intestazione. */
@Composable
internal fun ScreenTitle(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall, maxLines = 1,
    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })

/** Dimensione in sp che cresce col font di sistema solo fino a [maxScale] (etichette della barra in basso: 4 voci su 360dp). */
@Composable
internal fun cappedSp(base: Float, maxScale: Float): androidx.compose.ui.unit.TextUnit {
    val s = androidx.compose.ui.platform.LocalDensity.current.fontScale
    return androidx.compose.ui.unit.TextUnit(base * minOf(s, maxScale) / s, androidx.compose.ui.unit.TextUnitType.Sp)
}

/** Icona della scheda con l'eventuale contatore (download attivi), letto anche da TalkBack. */
@Composable
private fun NavIcon(item: NavItem, badge: Int) {
    if (badge > 0) BadgedBox(badge = { Badge(containerColor = ArrghTheme.status.warn,
        contentColor = if (ArrghTheme.status.dark) androidx.compose.ui.graphics.Color(0xFF1A0D00) else androidx.compose.ui.graphics.Color.White) {
        Text("$badge", modifier = Modifier.semantics { contentDescription = tr(R.string.t_attivi_a18a, badge) }) } }) { Icon(item.icon, contentDescription = null) }
    else Icon(item.icon, contentDescription = null)
}

/** Barra in basso: 4 schede con icona ed etichetta; la voce attiva ha la pillola oro. Nelle impostazioni nessuna voce e' selezionata. */
@Composable
internal fun AppNavBar(selected: Int, badges: Map<Int, Int> = emptyMap(), onSelect: (Int) -> Unit) {
    // vetro: barra velata, con un filo di luce nella tinta della sezione al posto del divisore grigio
    Column(Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ArrghTheme.tint.copy(alpha = 0.10f), androidx.compose.ui.graphics.Color.Transparent)))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(
            androidx.compose.ui.graphics.Color.Transparent, ArrghTheme.tint.copy(alpha = 0.55f), androidx.compose.ui.graphics.Color.Transparent))))
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f), tonalElevation = 0.dp) {
            NAV.forEachIndexed { i, item ->
                NavigationBarItem(
                    selected = selected == i, onClick = { onSelect(i) },
                    icon = { NavIcon(item, badges[i] ?: 0) },
                    label = { Text(item.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium, fontSize = cappedSp(12f, 1.3f)) },
                    colors = navColors(),
                )
            }
        }
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = ArrghTheme.onTint,
    indicatorColor = ArrghTheme.tint,
    selectedTextColor = MaterialTheme.colorScheme.onSurface,
    unselectedIconColor = MaterialTheme.colorScheme.outline,
    unselectedTextColor = MaterialTheme.colorScheme.outline,
)

/** Barra laterale (schermi larghi): stesse voci della barra in basso. */
@Composable
internal fun AppNavRail(selected: Int, badges: Map<Int, Int> = emptyMap(), onSelect: (Int) -> Unit) {
    NavigationRail(Modifier.fillMaxHeight(), containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)) {
        Spacer(Modifier.weight(1f))
        NAV.forEachIndexed { i, item ->
            NavigationRailItem(selected = selected == i, onClick = { onSelect(i) }, icon = { NavIcon(item, badges[i] ?: 0) },
                label = { Text(item.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.outline, unselectedTextColor = MaterialTheme.colorScheme.outline))
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Schermata di blocco: marchio, nome, eventuale errore, sblocco. */
@Composable
internal fun LockScreen(appName: String, error: String?, onUnlock: () -> Unit) {
    AmbientHost {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(Space.xl),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AppMark(Modifier.size(88.dp))
            Spacer(Modifier.height(Space.xl))
            Text(appName, style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(Space.xs))
            Text(tr(R.string.t_i_tuoi_server_di_casa_a_portata_di_5aba), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.xl))
            if (error != null) { Box(Modifier.widthIn(max = 360.dp)) { ErrorBanner(error) }; Spacer(Modifier.height(Space.m)) }
            Button(onClick = onUnlock, modifier = Modifier.widthIn(min = 220.dp, max = 360.dp).heightIn(min = 52.dp)) {
                Icon(YIcons.Lock, null, Modifier.size(20.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_sblocca))
            }
        }
    }
}

/** Marchio dell'app: lo stesso disegno dell'icona (nave in bottiglia, bianco su nero), con un filo di bordo per staccarlo dal fondo scuro. */
@Composable
internal fun AppMark(modifier: Modifier = Modifier) {
    Box(modifier.clip(MaterialTheme.shapes.extraLarge).background(androidx.compose.ui.graphics.Color.Black)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraLarge), Alignment.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1.45f; scaleY = 1.45f })
    }
}

/** Scheda Download: con il solo Transmission resta la schermata ricca di prima; altrimenti chip Attivita' (tutti i client) e Transmission. */
@Composable
internal fun DownloadsHost(clients: List<dev.arrgh.app.data.Profile>, hub: Hub, bio: Biometrics, snack: (String) -> Unit,
                           radarr: dev.arrgh.app.data.Profile?, sonarr: dev.arrgh.app.data.Profile?, sel: Int, onSel: (Int) -> Unit) {
    val tr = clients.firstOrNull { it.type == ServiceType.TRANSMISSION }
    if (clients.size <= 1 && (tr != null || clients.isEmpty())) { DownloadsScreen(tr, bio, snack, radarr, sonarr); return }
    val tabs = buildList { add(dev.arrgh.app.tr(R.string.z_attivita, hub.items.size)); if (tr != null) add(tr.name.takeIf { it.isNotBlank() && it != "Transmission" }?.let { "$it · TR" } ?: "Transmission") }
    val cur = sel.coerceIn(0, tabs.lastIndex)
    val finder = rememberCoverFinder(radarr, sonarr)
    Column(Modifier.fillMaxSize()) {
        if (tabs.size > 1) {
            SectionTabs(tabs, cur, onSel, Modifier.padding(horizontal = Space.screen))
            Spacer(Modifier.height(Space.s))
        }
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.Crossfade(cur, label = "download") { c -> if (c == 1) DownloadsScreen(tr, bio, snack, radarr, sonarr) else ActivityScreen(hub, finder, snack) }
        }
    }
}

/** Scheda Libreria: Film, Serie e Uscite in un posto solo. */
@Composable
internal fun LibraryHost(radarr: dev.arrgh.app.data.Profile?, sonarr: dev.arrgh.app.data.Profile?, bio: Biometrics, snack: (String) -> Unit, sel: Int, onSel: (Int) -> Unit) {
    val labels = listOf(tr(R.string.t_film_bae9), tr(R.string.t_serie_cd4b), tr(R.string.t_uscite_559f))
    Column(Modifier.fillMaxSize()) {
        SectionTabs(labels, sel, onSel, Modifier.padding(start = Space.screen, end = Space.s),
            trailing = { ServicePrefsButton(when (sel) { 0 -> radarr; 1 -> sonarr; else -> null }) })
        Spacer(Modifier.height(Space.s))
        Box(Modifier.weight(1f)) { when (sel) { 0 -> MoviesScreen(radarr, bio, snack); 1 -> SeriesScreen(sonarr, bio, snack); else -> CalendarScreen(sonarr, radarr) } }
    }
}

