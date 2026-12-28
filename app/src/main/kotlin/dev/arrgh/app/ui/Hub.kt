package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import androidx.compose.runtime.*
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Stato condiviso di "chi sta scaricando e quanto": un solo giro di richieste ogni 5 secondi per tutti i client di download
 * (alimenta il Timone, l'elenco Attivita' e la Plancia), piu' un controllo di raggiungibilita' per gli altri servizi ogni minuto.
 */
class Hub(val clients: List<Profile>, val others: List<Profile>) {
    var items by mutableStateOf<List<DlItem>>(emptyList()); internal set
    var errors by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var loaded by mutableStateOf(false); internal set
    val history = mutableStateListOf<Pair<Long, Long>>()
    val limits = mutableStateMapOf<String, SpeedLimits>()
    /** id profilo -> true raggiungibile, false errore; assente = non ancora controllato. */
    val reach = mutableStateMapOf<String, Boolean>()
    val handles: Map<String, DownloadClient> = clients.mapNotNull { p -> downloadClientFor(p)?.let { p.id to it } }.toMap()

    val down get() = items.sumOf { it.downRate }
    val up get() = items.sumOf { it.upRate }
    val active get() = items.count { it.state == DlState.DOWNLOADING }
    val seeding get() = items.count { it.state == DlState.SEEDING }
    val limited get() = limits.values.any { it.down > 0 || it.up > 0 || it.slow == true }

    /** Messaggio dell'ultimo errore dei servizi non di download, per mostrare il perche' invece di un pallino rosso muto. */
    val reachErr = mutableStateMapOf<String, String>()
    /** Servizi con un "Riprova ora" in corso (per la rotellina). */
    val retrying = mutableStateMapOf<String, Boolean>()
    // giro dei download e controllo dei servizi girano su thread diversi: mappe concorrenti, contatori separati
    private val dlStrikes = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val svcStrikes = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val lastItems = java.util.concurrent.ConcurrentHashMap<String, List<DlItem>>()
    @Volatile private var checking = false

    /** Stato di un servizio: [Health.CHECKING] finche' non c'e' un esito (colore neutro, mai rosso a priori). */
    fun health(id: String): Health = when {
        clients.any { it.id == id } -> when { errors[id] != null -> Health.DOWN; !loaded -> Health.CHECKING; else -> Health.OK }
        else -> when (reach[id]) { true -> Health.OK; false -> Health.DOWN; null -> Health.CHECKING }
    }
    /** Il perche' dell'ultimo errore (anche se il servizio non e' ancora segnato giu'). */
    fun reason(id: String): String? = errors[id] ?: reachErr[id]

    /** "Riprova ora": un solo controllo del servizio, con esito immediato (niente regola dei due errori: l'ha chiesto l'utente). */
    suspend fun checkOne(id: String) = withContext(Dispatchers.IO) {
        retrying[id] = true
        try {
            val c = clients.firstOrNull { it.id == id }
            if (c != null) {
                runCatching { handles[id]!!.items() }
                    .onSuccess { l -> lastItems[id] = l; dlStrikes.remove(id); errors = errors - id; items = clients.flatMap { lastItems[it.id].orEmpty() } }
                    .onFailure { e -> dlStrikes[id] = 2; errors = errors + (id to describeError(e)) }
            } else others.firstOrNull { it.id == id }?.let { p ->
                runCatching { Services.test(p) }
                    .onSuccess { svcStrikes.remove(id); reach[id] = true; reachErr.remove(id) }
                    .onFailure { e -> svcStrikes[id] = 2; reachErr[id] = describeError(e); reach[id] = false }
            }
        } finally { retrying.remove(id) }
    }

    /** Un guasto isolato (rete che cambia, proxy lento, una risposta persa) non deve far diventare rosso un servizio: serve un secondo errore di fila. */
    suspend fun refresh(round: Int) = withContext(Dispatchers.IO) {
        coroutineScope {
            val res = clients.map { p -> p to async { runCatching { handles[p.id]!!.items() } } }.map { (p, d) -> p to d.await() }
            val all = mutableListOf<DlItem>(); val err = mutableMapOf<String, String>()
            res.forEach { (p, r) ->
                r.onSuccess { all += it; lastItems[p.id] = it; dlStrikes.remove(p.id) }.onFailure { e ->
                    val n = dlStrikes.merge(p.id, 1, Int::plus) ?: 1
                    if (n >= 2) err[p.id] = describeError(e) else all += lastItems[p.id].orEmpty()
                }
            }
            items = all; errors = err; loaded = true
            history.add(down to up); while (history.size > 30) history.removeAt(0)
            if (round % 6 == 0) launchAsync { refreshLimits() }
            if (round % 6 == 0 && !checking) launchAsync { checkOthers() }
        }
    }

    /** Lavori lenti (limiti, controllo servizi) fuori dal giro di 5 secondi: non devono far fermare il Timone. */
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun launchAsync(block: suspend () -> Unit) { bg.launch { runCatching { block() } } }
    fun close() { bg.cancel() }

    suspend fun checkOthers() = withContext(Dispatchers.IO) {
        checking = true
        try {
            coroutineScope {
                others.map { p -> async {
                    var r = runCatching { Services.test(p) }
                    if (r.isFailure) { delay(1500); r = runCatching { Services.test(p) } }
                    r.onSuccess { svcStrikes.remove(p.id); reach[p.id] = true; reachErr.remove(p.id) }.onFailure { e ->
                        val n = svcStrikes.merge(p.id, 1, Int::plus) ?: 1
                        reachErr[p.id] = describeError(e)
                        if (n >= 2) reach[p.id] = false
                    }
                } }.awaitAll()
            }
        } finally { checking = false }
    }

    suspend fun refreshLimits() = withContext(Dispatchers.IO) {
        clients.forEach { p -> runCatching { handles[p.id]!!.limits() }.onSuccess { limits[p.id] = it } }
    }
}

@Composable
fun rememberHub(clients: List<Profile>, others: List<Profile>): Hub {
    val hub = remember(clients.map { it.id to it.baseUrl }, others.map { it.id to it.baseUrl }) { Hub(clients, others) }
    DisposableEffect(hub) { onDispose { hub.close() } }
    LaunchedEffect(hub) {
        var round = 0
        while (true) { runCatching { hub.refresh(round) }; round++; delay(5000) }
    }
    return hub
}

val LocalHub = staticCompositionLocalOf<Hub?> { null }

enum class Health { CHECKING, OK, DOWN }

/** "6.1" + "MB/s" per il numero grande del Timone. */
internal fun rateParts(b: Long): Pair<String, String> = when {
    b >= 1_048_576 -> "%.1f".format(appLocale(), b / 1_048_576.0) to "MB/s"
    b >= 1024 -> "%.0f".format(appLocale(), b / 1024.0) to "KB/s"
    else -> "0" to "KB/s"
}
internal fun rateShort(b: Long): String = rateParts(b).let { "${it.first} ${it.second}" }
