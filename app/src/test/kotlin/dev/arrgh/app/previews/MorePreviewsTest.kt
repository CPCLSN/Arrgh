package dev.arrgh.app.previews

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.data.CfToken
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.Named
import dev.arrgh.app.net.RootFolder
import dev.arrgh.app.ui.*
import dev.arrgh.app.ui.components.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class MorePreviewsTest {
    private val noop: () -> Unit = {}

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Shell(title: String, tab: Int, back: Boolean = false, content: @Composable () -> Unit) {
        // come in ArrghApp: Impostazioni e Plex (vecchi indici 4-5) hanno la barra con Indietro; le schede hanno il Timone e la barra in basso
        val page = back || tab >= 4
        val hub = FakeFleet.hub()
        AmbientHost { Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = { if (page) TopAppBar(title = { ScreenTitle(title) },
                navigationIcon = { IconAction(YIcons.Back, "Indietro", noop) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent)) else Timone(hub, {}, {}) },
            bottomBar = { if (!page) AppNavBar(newTab(tab), mapOf(1 to hub.active)) {} }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun WideShell(title: String, tab: Int, content: @Composable () -> Unit) {
        Row {
            AppNavRail(newTab(tab)) {}
            Scaffold(containerColor = MaterialTheme.colorScheme.background,
                topBar = { Timone(FakeFleet.hub(), {}, {}) }) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) { content() } }
        }
    }

    @Composable private fun loader(): ImageLoader = ImageLoader.Builder(LocalContext.current).build()

    @Test fun movies() {
        snapBoth("20-film") { Shell("Film", 1) {
            val l = loader()
            MediaScaffold("", {}, noop, "Cerca film online o filtra la libreria", 0, {}, "Libreria (4)", "Coda (2)", null, noop) {
                MovieList(FakeMedia.movies, l, l, featured = FakeMedia.movies[0]) {}
            }
        } }
        snap("21-film-coda") { Shell("Film", 1) {
            MediaScaffold("dune", {}, noop, "Cerca film online o filtra la libreria", 1, {}, "Libreria (4)", "Coda (3)", "timeout", noop) {
                QueueList(FakeMedia.queue) { _, _, _ -> }
            }
        } }
        snapBoth("22-film-dettaglio") { val l = loader()
            FullScreenFrame(FakeMedia.movies[0].title, noop, subtitle = "2024") { pad -> MovieDetailBody(FakeMedia.movies[0], l, l, Modifier.padding(pad), noop, {}, noop, noop) } }
        snap("23-aggiungi") {
            FullScreenFrame("Aggiungi a Sonarr", noop, subtitle = "Shogun (2024)", bottomBar = { ActionBar { TextButton(noop) { Text("Annulla") }; Button(noop) { Text("Aggiungi") } } }) { pad ->
                AddBody(Modifier.padding(pad), "Shogun", 2024, null, listOf(Named(1, "HD-1080p"), Named(2, "Ultra-HD"), Named(3, "Qualsiasi")),
                    listOf(RootFolder("/data/media/serie", 1_200_000_000_000), RootFolder("/mnt/archivio/un/percorso/molto/lungo/per/le/serie/tv/vecchie", 80_000_000_000)),
                    1, {}, "/data/media/serie", {}, true, "future", {}, true, {}, true, {})
            }
        }
    }

    @Test fun series() {
        snap("30-serie") { Shell("Serie TV", 2) {
            val l = loader()
            MediaScaffold("", {}, noop, "Cerca serie online o filtra la libreria", 0, {}, "Libreria (3)", "Coda (0)", null, noop) { SeriesList(FakeMedia.series, l, l) {} }
        } }
        snapBoth("31-serie-dettaglio") { val l = loader()
            FullScreenFrame("Andor", noop, subtitle = "2022") { pad -> SeriesDetailBody(FakeMedia.series[0], l, l, Modifier.padding(pad), {}, { _, _ -> }, noop, {}, noop) } }
        snap("32-stagione") {
            FullScreenFrame("Andor", noop, subtitle = "Stagione 2") { pad -> SeasonBody(FakeMedia.episodes, null, Modifier.padding(pad), noop, noop, {}, {}) } }
    }

    @Test fun releases() {
        snapBoth("40-release") { FullScreenFrame("Andor · Stagione 2", noop, subtitle = "Ricerca manuale delle release") { pad ->
            ReleasesBody(FakeMedia.releases, null, ReleaseView(), {}, {}, Modifier.padding(pad)) } }
        snap("41-release-caricamento") { FullScreenFrame("Andor 2x03", noop, subtitle = "Ricerca manuale delle release") { pad ->
            ReleasesBody(null, null, ReleaseView(), {}, {}, Modifier.padding(pad)) } }
        snap("42-release-scartata") {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Release scartata", style = MaterialTheme.typography.titleLarge); PickedBody(FakeMedia.releases[2])
                    }
                }
            }
        }
    }

    @Test fun calendar() {
        snapBoth("50-uscite") { Shell("Prossime uscite", 3) { CalendarContent(14, {}, FakeMedia.calendar, null, noop) } }
        snap("51-uscite-vuoto") { Shell("Prossime uscite", 3) { CalendarContent(7, {}, emptyList(), null, noop) } }
    }

    @Test fun plex() {
        snapBoth("60-plex") { Shell("Plex", 4) { val l = loader()
            PlexContent(FakeMedia.activity, FakeMedia.history, FakeMedia.libs, null, noop, {}, { _, _ -> null }, l, l) } }
        snap("61-plex-errore") { Shell("Plex", 4) { val l = loader()
            PlexContent(null, null, emptyList(), "Unable to resolve host \"tautulli.example\"", noop, {}, { _, _ -> null }, l, l) } }
    }

    @Test fun server() {
        val st = dev.arrgh.app.net.SessionStats(3, 9, 12, 6_400_000, 950_000,
            dev.arrgh.app.net.TransferStats(42_000_000_000, 9_000_000_000, 14, 200_000, 1),
            dev.arrgh.app.net.TransferStats(4_200_000_000_000, 6_100_000_000_000, 900, 9_000_000, 30))
        val body = @Composable { AmbientHost { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { OnlineCard("4.0.6", st); Kpis(st) } } }
        snapBoth("90-server") { body() }
        snap("91-server-font150", fontScale = 1.5f) { body() }
    }

    /** Orizzontale: telefono ruotato (altezza utile ridotta). */
    @Test @Config(qualifiers = "w780dp-h360dp-land-xhdpi") fun landscape() {
        snap("80-orizzontale-download") { WideShell("Download", 0) { DownloadsContent(Fake.torrents, Fake.session, null, noop, noop, {}, {}, {}) } }
        snap("81-orizzontale-film") { WideShell("Film", 1) { val l = loader()
            MediaScaffold("", {}, noop, "Cerca film online o filtra la libreria", 0, {}, "Libreria (4)", "Coda (2)", null, noop) { MovieList(FakeMedia.movies, l, l) {} } } }
        snap("82-orizzontale-dettaglio") { val l = loader()
            FullScreenFrame("Andor", noop, subtitle = "2022") { pad -> SeriesDetailBody(FakeMedia.series[0], l, l, Modifier.padding(pad), {}, { _, _ -> }, noop, {}, noop) } }
    }

    private val vault = Vault(
        listOf(
            Profile("1", "Casa", ServiceType.TRANSMISSION, "http://192.168.1.10:9091", allowHttp = true),
            Profile("2", "Radarr", ServiceType.RADARR, "https://radarr.example.org", secret = "x", cfTokenId = "t1"),
            Profile("3", "Sonarr con un nome lungo per vedere il taglio", ServiceType.SONARR, "https://sonarr.un-dominio-molto-lungo.example.org/percorso", secret = "x"),
        ),
        listOf(CfToken("t1", "Casa", "id", "segreto")),
    )

    @Test fun settings() {
        snapBoth("70-impostazioni") { Shell("Impostazioni", 5, back = true) { SettingsScreen(vault, true, {}, {}, {}) } }
        snap("71-impostazioni-vuote") { Shell("Impostazioni", 5, back = true) { SettingsScreen(Vault(), false, {}, {}, {}) } }
        snapBoth("72-profilo-nuovo") { Shell("Impostazioni", 5, back = true) { ProfileForm(null, vault.tokens, noop) { _, _ -> } } }
        snap("73-profilo-http") { Shell("Impostazioni", 5, back = true) { ProfileForm(vault.profiles[0], vault.tokens, noop) { _, _ -> } } }
        snap("74-token") { Shell("Impostazioni", 5, back = true) { TokenForm(null, noop) {} } }
        snap("75-impostazioni-font150", fontScale = 1.5f) { Shell("Impostazioni", 5, back = true) { SettingsScreen(vault, true, {}, {}, {}) } }
    }
}
