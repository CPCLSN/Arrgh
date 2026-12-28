package dev.arrgh.app.previews

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import dev.arrgh.app.ui.*
import dev.arrgh.app.ui.components.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Anteprime della nuova shell: Timone in alto, 4 schede in basso, Plancia, Download, registro di bordo, pannello dei limiti. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class NewShellPreviewsTest {
    /** Come in ArrghApp: Timone sopra, barra in basso con il contatore dei download attivi. */
    @Composable
    private fun Shell(hub: Hub, tab: Int, content: @Composable () -> Unit) {
        AmbientHost { Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = { Timone(hub, {}, {}) },
            bottomBar = { AppNavBar(tab, mapOf(1 to hub.active)) {} }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } } }
    }

    @Composable private fun plain(): ImageLoader = ImageLoader.Builder(LocalContext.current).build()

    @Composable
    private fun Plancia(hub: Hub) = DashboardContent(FakeFleet.dash, hub, FakeFleet.all, imageFor = { _, _, _ -> null }, plexImage = { null to null },
        dlCovers = emptyMap(), coverLoader = null, onDecide = { _, _ -> }, goDownloads = {}, goLibrary = {}, goPlex = {}, goServices = {})

    @Test fun plancia() {
        snapBoth("83-plancia") { val hub = FakeFleet.hub(); Shell(hub, 0) { Plancia(hub) } }
        snap("83-plancia-font150", fontScale = 1.5f) { val hub = FakeFleet.hub(); Shell(hub, 0) { Plancia(hub) } }
        snap("83-plancia-vuota") { val hub = FakeFleet.hub().also { it.items = emptyList() }
            Shell(hub, 0) { DashboardContent(dev.arrgh.app.ui.DashData(loaded = true), hub, FakeFleet.all, { _, _, _ -> null }, { null to null }, emptyMap(), null, { _, _ -> }, {}, {}, {}, {}) } }
    }

    @Test fun attivita() {
        snapBoth("80-nuova-shell") { val hub = FakeFleet.hub(); Shell(hub, 1) {
            Column { PillSegmented(listOf("Attività · ${hub.items.size}", "Casa · TR"), 0, {}, Modifier.padding(horizontal = 16.dpx).fillMaxWidth())
                Spacer(Modifier.height(8.dpx)); ActivityScreen(hub) {} } } }
        snap("80-nuova-shell-font150", fontScale = 1.5f) { val hub = FakeFleet.hub(); Shell(hub, 1) { ActivityScreen(hub) {} } }
    }

    @Test fun downloadTransmission() {
        snapBoth("86-download-tr") { val hub = FakeFleet.hub(); Shell(hub, 1) { DownloadsContent(Fake.torrents, Fake.session, null, {}, {}, {}, {}, {}) } }
        snap("86-download-tr-font150", fontScale = 1.5f) { val hub = FakeFleet.hub(); Shell(hub, 1) { DownloadsContent(Fake.torrents, Fake.session, null, {}, {}, {}, {}, {}) } }
    }

    @Test fun registroDiBordo() {
        snapBoth("81-registro") { val hub = FakeFleet.hub()
            AmbientHost { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { BoardLog(FakeFleet.all, hub, true, {}, {}, {}) } } }
        snap("81-registro-font150", fontScale = 1.5f) { val hub = FakeFleet.hub()
            AmbientHost { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { BoardLog(FakeFleet.all, hub, true, {}, {}, {}) } } }
    }

    @Test fun limiti() {
        snapBoth("85-limiti") { val hub = FakeFleet.hub()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(Modifier.padding(top = 16.dpx)) { SpeedPanel(hub, {}, {}) } } }
    }

    /** Il perche' di un servizio: giu', instabile (risponde ma ha avuto un errore), in controllo. Corpo del dialogo come lo mostra AlertDialog. */
    @Test fun perche() {
        snapBoth("87-perche") { val hub = FakeFleet.hub()
            Column(Modifier.fillMaxSize().padding(16.dpx), verticalArrangement = Arrangement.spacedBy(12.dpx)) {
                listOf("7", "6", "8").forEach { id -> val p = FakeFleet.all.first { it.id == id }
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(20.dpx), verticalArrangement = Arrangement.spacedBy(8.dpx)) {
                            Text(p.name, style = MaterialTheme.typography.titleLarge); ServiceProblemBody(p, hub)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton({}) { Text("Chiudi") }; TextButton({}) { Text("Riprova ora") } }
                        }
                    }
                }
            } }
    }

    @Test fun libreria() {
        snapBoth("88-libreria") { val hub = FakeFleet.hub(); Shell(hub, 2) { val l = plain()
            Column { PillSegmented(listOf("Film", "Serie", "Uscite"), 0, {}, Modifier.padding(horizontal = 16.dpx).fillMaxWidth())
                Spacer(Modifier.height(8.dpx))
                MediaScaffold("", {}, {}, "Cerca film online o filtra la libreria", 0, {}, "Libreria (4)", "Coda (3)", null, {}) {
                    MovieList(FakeMedia.movies, l, l, featured = FakeMedia.movies[0]) {} } } } }
    }

    private fun sr(id: Int, t: String, y: String, tv: Boolean, st: Int, v: Double) = dev.arrgh.app.net.SeerrResult(id, t, y, tv, st, null, null, v,
        "Un uomo torna a casa dopo vent'anni e trova tutto cambiato.")
    private val xRows = listOf(
        ExploreRow("trend", "Di tendenza", "Film e serie di cui si parla questa settimana", seerr = listOf(sr(1, "Avengers: Doomsday", "2026", false, 3, 7.6), sr(2, "Dune: Part Three", "2026", false, 1, 5.1))),
        ExploreRow("plex", "I più visti su Plex", "Negli ultimi 30 giorni, per numero di persone", plex = listOf(
            dev.arrgh.app.net.PlexPopular("1", "Lucky", "2026", true, 13, 4, "", "2"), dev.arrgh.app.net.PlexPopular("2", "Odissea", "2026", false, 5, 3, "", "3"),
            dev.arrgh.app.net.PlexPopular("3", "Tulsa King", "2026", true, 7, 2, "", "2"), dev.arrgh.app.net.PlexPopular("4", "Mutiny", "2026", false, 4, 1, "", "3"))),
        ExploreRow("movies", "Film popolari", seerr = listOf(sr(3, "The Odyssey", "2026", false, 5, 7.9), sr(4, "Clayface", "2026", false, 1, 0.0), sr(5, "Between 2 Families", "2026", false, 2, 6.2), sr(6, "Proxies", "2026", false, 1, 6.0))),
    )

    @Test fun esplora() {
        snapBoth("92-esplora") { val hub = FakeFleet.hub(); Shell(hub, 3) { Column {
            SectionTabs(listOf("Scopri", "Release", "Richieste"), 0, {}, Modifier.padding(horizontal = 16.dpx)); Spacer(Modifier.height(8.dpx))
            DiscoverContent(xRows, null, true, "", {}, {}, null, null, null, { null }, {}, {}) } } }
        snap("92-esplora-font150", fontScale = 1.5f) { val hub = FakeFleet.hub(); Shell(hub, 3) {
            DiscoverContent(xRows, "timeout", true, "", {}, {}, null, null, null, { null }, {}, {}) } }
        snapBoth("93-esplora-scheda") { AmbientHost { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            DiscoverDetailBody(sr(2, "Dune: Part Three", "2026", false, 1, 5.1), dev.arrgh.app.net.SeerrDetail("Dune - Parte tre",
                "Paul Atreides è diventato Imperatore dell'universo conosciuto, ma la guerra santa che porta il suo nome è sfuggita al suo controllo.",
                "Il destino ha un prezzo.", listOf("Fantascienza", "Avventura"), 155, 0, "2026-12-15", "", 1), null, false) {} } } }
    }
}

private val Int.dpx get() = androidx.compose.ui.unit.Dp(this.toFloat())

/** Larghezza tipica di un telefono (~412dp): grafico del Timone e LIMITE insieme. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class WidePhonePreviewsTest {
    @Test fun plancia412() = snapBoth("89-plancia-412dp") { val hub = FakeFleet.hub()
        AmbientHost { Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = { Timone(hub, {}, {}) },
            bottomBar = { AppNavBar(0, mapOf(1 to hub.active)) {} }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) {
                DashboardContent(FakeFleet.dash, hub, FakeFleet.all, { _, _, _ -> null }, { null to null }, emptyMap(), null, { _, _ -> }, {}, {}, {}, {}) } } } }
}
