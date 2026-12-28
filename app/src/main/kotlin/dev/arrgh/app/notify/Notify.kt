package dev.arrgh.app.notify

import dev.arrgh.app.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.arrgh.app.MainActivity
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.DlItem
import dev.arrgh.app.net.RadarrClient
import dev.arrgh.app.net.SeerrClient
import dev.arrgh.app.net.SonarrClient
import dev.arrgh.app.net.TautulliClient
import dev.arrgh.app.net.downloadClientFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/*
 * Notifiche locali: nessun server push. WorkManager sveglia l'app circa ogni 15 minuti (minimo di Android, raggruppato con
 * gli altri lavori di sistema), l'app interroga i TUOI servizi e confronta con il giro precedente. Spente per default.
 */

enum class NotifyKind(val key: String, val title: String, val desc: String) {
    DOWNLOADS("dl", tr(R.string.t_download_completati_1c1b), tr(R.string.t_quando_un_download_arriva_al_100_33d0)),
    ARRIVALS("new", tr(R.string.t_nuovi_arrivi_d759), tr(R.string.t_film_ed_episodi_appena_aggiunti_a_67a9)),
    REQUESTS("req", tr(R.string.t_richieste_da_approvare_82ff), tr(R.string.t_nuove_richieste_in_attesa_su_seerr_73ff)),
}

object NotifyPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("notify", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = p(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("on", on).apply()
    fun kinds(ctx: Context): Set<NotifyKind> = NotifyKind.entries.filter { p(ctx).getBoolean("k_" + it.key, true) }.toSet()
    fun setKind(ctx: Context, k: NotifyKind, on: Boolean) = p(ctx).edit().putBoolean("k_" + k.key, on).apply()
    fun permitted(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

/**
 * Copia degli accessi per il controllo in background. Il vault principale, con il blocco attivo, si apre solo nei 2 minuti
 * dopo lo sblocco: in background non e' leggibile. Questa copia e' cifrata con una chiave del Keystore non esportabile e
 * non legata allo sblocco; esiste solo mentre le notifiche sono accese e si cancella quando le spegni.
 */
object NotifyVault {
    private const val ALIAS = "arrgh_notify_v1"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("notify_vault", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return kg.generateKey()
    }
    fun save(ctx: Context, v0: Vault) {
        val v = dev.arrgh.app.net.Demo.withoutDemo(v0)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        prefs(ctx).edit().putString("v", Base64.encodeToString(c.iv + c.doFinal(v.toJson().toByteArray()), Base64.NO_WRAP)).apply()
    }
    fun load(ctx: Context): Vault? = runCatching {
        val raw = Base64.decode(prefs(ctx).getString("v", null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        Vault.fromJson(String(c.doFinal(raw, 12, raw.size - 12)))
    }.getOrNull()
    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

/** Logica pura dei confronti fra un giro e il successivo (testata in CoreTest). */
object WatchLogic {
    fun done(i: DlItem) = i.progress >= 0.999f

    /** Download finiti da questo giro: erano incompleti al giro prima e ora sono completi. I client che non hanno risposto tengono il loro stato. */
    fun finished(prevIncomplete: Set<String>, now: Map<String, List<DlItem>?>): Pair<List<DlItem>, Set<String>> {
        val fin = mutableListOf<DlItem>(); val inc = mutableSetOf<String>()
        now.forEach { (pid, items) ->
            if (items == null) { inc += prevIncomplete.filter { it.startsWith("$pid|") }; return@forEach }
            items.forEach { i -> val k = "$pid|${i.id}"; if (!done(i)) inc += k else if (k in prevIncomplete) fin += i }
        }
        return fin to inc
    }

    /**
     * (Non piu' usato per le notifiche dalla 0.30.1; resta per un eventuale indicatore.) Servizi da segnalare: giu' in questo giro e in quello prima. Se non risponde nessuno il telefono e' offline o fuori casa:
     * nessun avviso e lo stato non cambia. Ritorna (da avvisare ora, tornati su, nuovi falliti, nuovi segnalati).
     */
    fun health(prevFailed: Set<String>, prevAlerted: Set<String>, ok: Map<String, Boolean>): HealthStep {
        if (ok.isEmpty() || ok.values.none { it }) return HealthStep(emptySet(), emptySet(), prevFailed, prevAlerted)
        val failed = ok.filterValues { !it }.keys
        val down = failed.filter { it in prevFailed }.toSet()
        return HealthStep(down - prevAlerted, prevAlerted - failed, failed, (prevAlerted - (prevAlerted - failed)) + down)
    }
    data class HealthStep(val alert: Set<String>, val recovered: Set<String>, val failed: Set<String>, val alerted: Set<String>)

    /** Elementi piu' recenti dell'ultimo visto (millisecondi); al primo giro (last = 0) solo la linea di base, nessun avviso. */
    fun <T> newer(last: Long, items: List<T>, at: (T) -> Long): Pair<List<T>, Long> {
        val max = items.maxOfOrNull(at) ?: last
        if (last <= 0L) return emptyList<T>() to max
        return items.filter { at(it) > last }.sortedByDescending(at) to maxOf(max, last)
    }
}

object Watch {
    private const val WORK = "arrgh-watch"
    private const val GROUP = "arrgh"

    fun schedule(ctx: Context, replace: Boolean = false) {
        val req = PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req)
    }
    fun runNow(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("$WORK-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WatchWorker>().build())
    fun stop(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK)
        ctx.getSharedPreferences("notify_state", Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("arrgh_down") // avviso tr(R.string.t_servizi_che_non_rispondono_b0b9), tolto nella 0.30.1
        NotifyKind.entries.forEach { k ->
            nm.createNotificationChannel(NotificationChannel("arrgh_${k.key}", k.title,
                NotificationManager.IMPORTANCE_DEFAULT).apply { description = k.desc })
        }
    }

    private fun tap(ctx: Context) = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Una notifica; [lines] > 1 diventano un elenco. Il contenuto e' nascosto sulla schermata di blocco (titoli solo dopo lo sblocco). */
    fun post(ctx: Context, kind: NotifyKind, id: Int, title: String, lines: List<String>) {
        if (!NotifyPrefs.permitted(ctx)) return
        channels(ctx)
        val b = NotificationCompat.Builder(ctx, "arrgh_${kind.key}").setSmallIcon(R.drawable.ic_stat_arrgh).setContentTitle(title)
            .setContentText(lines.firstOrNull().orEmpty()).setContentIntent(tap(ctx)).setAutoCancel(true).setGroup(GROUP)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(ctx, "arrgh_${kind.key}").setSmallIcon(R.drawable.ic_stat_arrgh).setContentTitle("ARRGH")
                .setContentText(kind.title).build())
        if (lines.size > 1) b.setStyle(NotificationCompat.InboxStyle().also { s -> lines.take(6).forEach { s.addLine(it) }
            if (lines.size > 6) s.setSummaryText(if (lines.size == 7) tr(R.string.y_e_un_altro) else tr(R.string.n_e_altri, lines.size - 6)) })
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (e: SecurityException) { }
    }
    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    fun test(ctx: Context) = post(ctx, NotifyKind.DOWNLOADS, 9, tr(R.string.t_notifiche_attive_a1b2), listOf(tr(R.string.t_ti_avviso_qui_quando_succede_qualc_8358)))

    /** Un giro di controllo. Da chiamare fuori dal thread principale. */
    suspend fun run(ctx: Context, v: Vault) = coroutineScope {
        val kinds = NotifyPrefs.kinds(ctx)
        val st = ctx.getSharedPreferences("notify_state", Context.MODE_PRIVATE)
        fun set(k: String) = st.getStringSet(k, emptySet())!!.toSet()
        val ps = dev.arrgh.app.net.Demo.withoutDemo(v).let { dv -> dv.profiles.map { it.resolved(dv.tokens) } }
        val dl = ps.filter { it.type.isDownloadClient }
        // i client di download rispondono con l'elenco (solo se servono i download completati)
        val dlRes = if (NotifyKind.DOWNLOADS !in kinds) emptyMap() else dl.map { p -> async(Dispatchers.IO) { p to runCatching { downloadClientFor(p)!!.items() }.getOrNull() } }.awaitAll().toMap()
        val ed = st.edit()

        if (NotifyKind.DOWNLOADS in kinds) {
            val first = !st.contains("dl_inc")
            val (fin, inc) = WatchLogic.finished(set("dl_inc"), dlRes.mapKeys { it.key.id })
            if (!first && fin.isNotEmpty()) post(ctx, NotifyKind.DOWNLOADS, 1, if (fin.size == 1) tr(R.string.t_download_completato_ada8) else tr(R.string.t_download_completati_f7e7, fin.size), fin.map { it.name })
            ed.putStringSet("dl_inc", inc)
        }
        if (NotifyKind.ARRIVALS in kinds) {
            val taut = ps.firstOrNull { it.type == ServiceType.TAUTULLI }
            val arrivals: List<Pair<String, Long>>? = runCatching {
                if (taut != null) {
                    val hidden = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getStringSet("taut_hide_${taut.id}", emptySet())!!
                    TautulliClient(taut).recentlyAdded(20).filter { it.sectionId !in hidden }.map { a -> listOf(a.title, a.subtitle).filter { it.isNotBlank() }.joinToString(" · ") to a.addedAt * 1000 }
                } else ps.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }.flatMap { p ->
                    (if (p.type == ServiceType.SONARR) SonarrClient(p).recentImports(10) else RadarrClient(p).recentImports(10))
                        .map { r -> listOf(r.title, r.subtitle).filter { it.isNotBlank() }.joinToString(" · ") to r.at }
                }
            }.getOrNull()
            if (arrivals != null) {
                val (fresh, last) = WatchLogic.newer(st.getLong("new_at", 0), arrivals) { it.second }
                if (fresh.isNotEmpty()) post(ctx, NotifyKind.ARRIVALS, 2, if (fresh.size == 1) tr(R.string.t_nuovo_arrivo_0b77) else tr(R.string.t_nuovi_arrivi_f31e, fresh.size), fresh.map { it.first }.distinct())
                ed.putLong("new_at", last)
            }
        }
        if (NotifyKind.REQUESTS in kinds) ps.firstOrNull { it.type == ServiceType.SEERR }?.let { p ->
            runCatching { SeerrClient(p).requests("pending") }.getOrNull()?.let { reqs ->
                val first = !st.contains("req_ids"); val prev = set("req_ids")
                val fresh = reqs.filter { it.id.toString() !in prev }
                if (!first && fresh.isNotEmpty()) post(ctx, NotifyKind.REQUESTS, 3, if (fresh.size == 1) tr(R.string.t_nuova_richiesta_da_approvare_d3b5) else tr(R.string.t_richieste_da_approvare_807a, fresh.size),
                    fresh.map { r -> "${r.title}${if (r.requestedBy.isNotBlank()) " · ${r.requestedBy}" else ""}" })
                ed.putStringSet("req_ids", reqs.map { it.id.toString() }.toSet())
            }
        }
        ed.apply()
    }
}

class WatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        if (!NotifyPrefs.enabled(ctx)) return@withContext Result.success()
        val v = NotifyVault.load(ctx) ?: return@withContext Result.success()
        runCatching { Watch.run(ctx, v) }
        // gia' che ci siamo: il widget si aggiorna anche ad app chiusa
        runCatching { dev.arrgh.app.widget.WidgetSnapshot.refresh(ctx, v) }
        Result.success()
    }
}
