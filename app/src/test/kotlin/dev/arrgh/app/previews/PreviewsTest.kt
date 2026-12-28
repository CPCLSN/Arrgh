package dev.arrgh.app.previews

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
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
class PreviewsTest {
    private val noop: () -> Unit = {}

    /** Shell finta: barra in alto + contenuto + barra in basso, come in ArrghApp. */
    @OptIn(ExperimentalMaterial3Api::class)
    @androidx.compose.runtime.Composable
    private fun Shell(title: String, tab: Int, content: @androidx.compose.runtime.Composable () -> Unit) {
        val hub = FakeFleet.hub()
        AmbientHost { Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = { Timone(hub, {}, {}) },
            bottomBar = { AppNavBar(newTab(tab), mapOf(1 to hub.active)) {} }) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } } }
    }

    @Test fun icons() = snapBoth("00-icone") {
        val all = listOf(YIcons.Download, YIcons.Upload, YIcons.ArrowDown, YIcons.ArrowUp, YIcons.Movie, YIcons.Tv, YIcons.Calendar, YIcons.Live,
            YIcons.Settings, YIcons.Search, YIcons.Add, YIcons.Close, YIcons.Back, YIcons.ChevronRight, YIcons.More, YIcons.Play, YIcons.Pause,
            YIcons.Stop, YIcons.Delete, YIcons.Edit, YIcons.Refresh, YIcons.Check, YIcons.CheckCircle, YIcons.Warning, YIcons.Error, YIcons.Info,
            YIcons.Block, YIcons.Lock, YIcons.Storage, YIcons.Gauge, YIcons.Clock, YIcons.Server, YIcons.Key, YIcons.Shield, YIcons.Folder,
            YIcons.Person, YIcons.Magnet, YIcons.File, YIcons.Transcode, YIcons.Pulse, YIcons.Eye, YIcons.EyeOff, YIcons.List, YIcons.Palette,
            YIcons.Users, YIcons.Mark)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            all.chunked(6).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { row.forEach { Icon(it, null, Modifier.size(32.dp)) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip("Download", Tone.Active, YIcons.ArrowDown); StatusChip("Seed", Tone.Ok, YIcons.ArrowUp); StatusChip("In coda", Tone.Warn, YIcons.Clock)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip("Errore", Tone.Error, YIcons.Error); StatusChip("In pausa", Tone.Neutral, YIcons.Pause); StatusChip("4K", Tone.Accent)
            }
        }
    }

    @Test fun launcherIcon() = snap("02-icona-app") {
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(androidx.compose.foundation.shape.CircleShape, androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).forEach { sh ->
                Box(Modifier.size(144.dp).clip(sh)) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(dev.arrgh.app.R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(dev.arrgh.app.R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                }
            }
        }
    }

    @Test fun lock() {
        snapBoth("01-blocco") { LockScreen("ARRGH", null, noop) }
        // senza la Surface dell'harness (come in MainActivity): verifica che il testo non ricada sul nero
        snapBare("01-blocco-senza-surface") { LockScreen("ARRGH", null, noop) }
        snap("01-blocco-errore") { LockScreen("ARRGH", "Imposta un blocco schermo (PIN, schema o biometria) per usare ARRGH.", noop) }
    }

    @Test fun downloads() {
        snapBoth("10-download") { Shell("Download", 0) { DownloadsContent(Fake.torrents, Fake.session, null, noop, noop, {}, {}, {}) } }
        snap("11-download-vuoto") { Shell("Download", 0) { DownloadsContent(emptyList(), Fake.session.copy(altSpeed = false), null, noop, noop, {}, {}, {}) } }
        snap("12-download-errore") { Shell("Download", 0) { DownloadsContent(null, null, "failed to connect to /192.168.1.10 (port 9091) after 10000ms", noop, noop, {}, {}, {}) } }
        snap("13-download-font150", fontScale = 1.5f) { Shell("Download", 0) { DownloadsContent(Fake.torrents, Fake.session, null, noop, noop, {}, {}, {}) } }
        snap("14-senza-profilo") { Shell("Download", 0) { SetupNeeded("Transmission", YIcons.Download) } }
    }

    @Test fun incoming() = snapBoth("15-torrent-in-arrivo") {
        Box(Modifier.fillMaxSize().padding(24.dp)) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Aggiungere questo torrent?", style = MaterialTheme.typography.titleLarge)
                    IncomingBody(Fake.longName, listOf("1" to "Casa", "2" to "Seedbox"), "1", {}, false, {})
                }
            }
        }
    }
}
