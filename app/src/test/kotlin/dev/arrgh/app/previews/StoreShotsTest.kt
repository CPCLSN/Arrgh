package dev.arrgh.app.previews

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.*
import dev.arrgh.app.ui.components.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Immagini per la scheda dello store: inglese, 1080x1920, dati di esempio neutri (niente nomi di release, indirizzi o poster). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h640dp-xxhdpi")
class StoreShotsTest {
    private fun p(id: String, n: String, t: ServiceType) = Profile(id = id, name = n, type = t, baseUrl = "https://x.example", secret = "k")
    private val clients = listOf(p("1", "Home", ServiceType.TRANSMISSION), p("2", "Seedbox", ServiceType.QBITTORRENT), p("3", "Usenet", ServiceType.SABNZBD))
    private val others = listOf(p("4", "Shows", ServiceType.SONARR), p("5", "Movies", ServiceType.RADARR), p("6", "Indexers", ServiceType.PROWLARR),
        p("7", "Requests", ServiceType.SEERR), p("8", "Plex stats", ServiceType.TAUTULLI))
    private val all = clients + others

    private fun hub(): Hub = Hub(clients, others).also { h ->
        h.items = listOf(
            DlItem("a", "Ubuntu 24.04.1 Desktop amd64", "Home", DlKind.TORRENT, DlState.DOWNLOADING, "d", 0.64f, 6_100_000_000, 5_400_000, 100_000, 420),
            DlItem("b", "Fedora Workstation Live 41", "Usenet", DlKind.USENET, DlState.DOWNLOADING, "d", 0.31f, 2_200_000_000, 900_000, 0, 1500),
            DlItem("c", "Debian 12 netinst", "Seedbox", DlKind.TORRENT, DlState.SEEDING, "s", 1f, 650_000_000, 0, 410_000, -1, 2.41),
            DlItem("d", "Arch Linux 2024.12 x86_64", "Seedbox", DlKind.TORRENT, DlState.COMPLETED, "pausedUP", 1f, 1_200_000_000, 0, 0, -1, 1.8))
        h.loaded = true
        repeat(30) { i -> h.history.add((2_000_000L + (i % 7) * 900_000L + i * 60_000L) to 300_000L) }
        h.limits["1"] = SpeedLimits(0, 0); h.limits["2"] = SpeedLimits(0, 0); h.limits["3"] = SpeedLimits(0, 0, upSupported = false)
        others.forEach { h.reach[it.id] = true }; clients.forEach { h.reach[it.id] = true }
    }

    private fun movie(id: Int, t: String, y: Int, o: String, have: Boolean) =
        Movie(id, t, y, o, null, false, true, have, if (have) 4_000_000_000 else 0, "released", 10 + id, org.json.JSONObject())
    private val movies = listOf(
        movie(1, "The Long Voyage", 2024, "A retired navigator sets out on one last trip across the ocean.", true),
        movie(2, "Blue Harbor", 2023, "Two strangers meet in a small port town during a storm.", true),
        movie(3, "Northern Lights", 2022, "A documentary about the people who live under the aurora.", false),
        movie(4, "Paper Moon Café", 2021, "A quiet comedy about a family-run café.", true),
        movie(5, "Signal", 2025, "A radio engineer discovers a mystery in old recordings.", false),
        movie(6, "Last Train Home", 2019, "A journey home that changes everything.", true))

    @Composable private fun Shell(hub: Hub, tab: Int, content: @Composable () -> Unit) {
        AmbientHost { Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = { Timone(hub, {}, {}) },
            bottomBar = { AppNavBar(tab, mapOf(1 to hub.active)) {} }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } } }
    }

    @Test fun dashboard() = snap("store-1-dashboard") { val h = hub()
        val dash = DashData(
            todo = listOf(Todo("s1", "SEERR", "Wicked", "requested by alex", 12, ServiceType.SEERR, "7"),
                Todo("q1", "SONARR", "Harbor Lights · 2x09", "Import blocked: quality below cutoff", null, ServiceType.SONARR, "4")),
            plex = emptyList(),
            today = listOf(Today("Harbor Lights", "2x10 · The Return", time = "21:00", isSeries = true),
                Today("Signal", "Digital release", isSeries = false)),
            minFree = 1_230_000_000_000, minTotal = 4_000_000_000_000, loaded = true)
        Shell(h, 0) { DashboardContent(dash, h, all, { _, _, _ -> null }, { null to null }, emptyMap(), null, { _, _ -> }, {}, {}, {}, {}) } }

    @Test fun downloads() = snap("store-2-downloads") { val h = hub()
        val t = listOf(
            Torrent("a", "Ubuntu 24.04.1 Desktop amd64", 0.42, 4, 6_400_000, 120_000, 1260, 6_100_000_000, 0.1, ""),
            Torrent("b", "Debian 12 netinst", 1.0, 6, 0, 850_000, -1, 650_000_000, 2.4, ""),
            Torrent("c", "Fedora Workstation Live 41", 0.07, 0, 0, 0, -1, 2_200_000_000, 0.0, ""),
            Torrent("d", "Arch Linux 2024.12 x86_64", 1.0, 6, 0, 210_000, -1, 1_200_000_000, 1.8, ""))
        Shell(h, 1) { DownloadsContent(t, SessionInfo(altSpeed = false, downloadDir = "/data", freeBytes = 1_230_000_000_000), null, {}, {}, {}, {}, {}) } }

    @Test fun library() = snap("store-3-library") { val h = hub(); Shell(h, 2) { val l = ImageLoader.Builder(LocalContext.current).build()
        Column { PillSegmented(listOf("Movies", "Series", "Upcoming"), 0, {}, Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            MediaScaffold("", {}, {}, "Search or filter movies", 0, {}, "Library (6)", "Queue (0)", null, {}) { MovieList(movies, l, l, featured = movies[0]) {} } } } }

    private fun sr(id: Int, t: String, y: String, tv: Boolean, st: Int, v: Double) =
        SeerrResult(id, t, y, tv, st, null, null, v, "A story about people, places and the sea.")
    private val rows = listOf(
        ExploreRow("trend", "Trending", "Movies and shows people are talking about this week",
            seerr = listOf(sr(1, "The Long Voyage", "2026", false, 3, 7.6), sr(2, "Blue Harbor", "2026", false, 1, 5.1))),
        ExploreRow("movies", "Popular movies", seerr = listOf(sr(3, "Northern Lights", "2026", false, 5, 7.9), sr(4, "Signal", "2026", false, 1, 0.0),
            sr(5, "Paper Moon Café", "2026", false, 2, 6.2))))
    @Test fun explore() = snap("store-4-explore") { val h = hub(); Shell(h, 3) { Column {
        SectionTabs(listOf("Discover", "Releases", "Requests"), 0, {}, Modifier.padding(horizontal = 16.dp)); Spacer(Modifier.height(8.dp))
        DiscoverContent(rows, null, true, "", {}, {}, null, null, null, { null }, {}, {}) } } }

    @Test fun detail() = snap("store-5-detail") { AmbientHost { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        DiscoverDetailBody(sr(2, "Blue Harbor", "2026", false, 1, 5.1), SeerrDetail("Blue Harbor",
            "Two strangers meet in a small port town during a storm, and a chance encounter changes both of their lives.",
            "Every harbor has a story.", listOf("Drama", "Romance"), 112, 0, "2026-12-15", "", 1), null, false) {} } } }
}

private val Int.dp get() = androidx.compose.ui.unit.Dp(this.toFloat())
