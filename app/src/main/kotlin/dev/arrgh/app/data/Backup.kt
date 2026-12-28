package dev.arrgh.app.data

import dev.arrgh.app.tr
import dev.arrgh.app.R
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup cifrato dei servizi: password -> PBKDF2-HMAC-SHA256 (600.000 iterazioni, sale casuale) -> AES-256-GCM.
 * Formato testuale: "ARRGH1." + base64url(sale[16] | iv[12] | cifrato+tag). L'intestazione e' autenticata (AAD),
 * quindi un blob manomesso o con password errata non si apre mai a meta'.
 */
object Backup {
    const val PREFIX = "ARRGH1."
    const val LINK = "arrgh://import#"
    private const val ITER = 600_000
    private val AAD = "arrgh-backup-v1".toByteArray()
    const val MIN_PASSWORD = 10

    class BadBackup(msg: String) : Exception(msg)

    private fun key(pw: CharArray, salt: ByteArray, iter: Int): SecretKeySpec {
        val spec = PBEKeySpec(pw, salt, iter, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    fun seal(v: Vault, password: CharArray, iter: Int = ITER): String {
        require(password.size >= MIN_PASSWORD) { tr(R.string.t_la_password_deve_avere_almeno_cara_463f, MIN_PASSWORD) }
        val rnd = SecureRandom(); val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(password, salt, iter), GCMParameterSpec(128, iv)); c.updateAAD(AAD)
        val ct = c.doFinal(dev.arrgh.app.net.Demo.withoutDemo(v).toJson().toByteArray())
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(salt + iv + ct)
    }

    /** Accetta il testo del file, il blob o l'intero link arrgh://import#... */
    fun open(text: String, password: CharArray, iter: Int = ITER): Vault {
        val t = text.trim().substringAfter("#", text.trim())
        if (!t.startsWith(PREFIX)) throw BadBackup(tr(R.string.t_non_e_un_backup_di_arrgh_2b9b))
        val raw = runCatching { Base64.getUrlDecoder().decode(t.removePrefix(PREFIX)) }.getOrElse { throw BadBackup(tr(R.string.t_backup_danneggiato_c97a)) }
        if (raw.size < 16 + 12 + 16) throw BadBackup(tr(R.string.t_backup_danneggiato_c97a))
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(password, raw.copyOfRange(0, 16), iter), GCMParameterSpec(128, raw.copyOfRange(16, 28))); c.updateAAD(AAD)
        val plain = try { c.doFinal(raw, 28, raw.size - 28) } catch (e: java.security.GeneralSecurityException) { throw BadBackup(tr(R.string.t_password_errata_o_backup_danneggia_3130)) }
        return try { Vault.fromJson(String(plain)) } catch (e: Exception) { throw BadBackup(tr(R.string.t_backup_non_leggibile_e0c1)) }
    }

    /** Unisce il backup al vault attuale: stesso id = sostituisce, id nuovo = aggiunge. Non cancella nulla. */
    fun merge(current: Vault, incoming: Vault): Vault {
        fun <T> mix(a: List<T>, b: List<T>, id: (T) -> String): List<T> { val ids = b.map(id).toSet(); return a.filter { id(it) !in ids } + b }
        return Vault(mix(current.profiles, incoming.profiles) { it.id }, mix(current.tokens, incoming.tokens) { it.id })
    }
}
