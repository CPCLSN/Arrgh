package dev.arrgh.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Il Vault e' cifrato con AES-GCM; le chiavi stanno nell'Android Keystore e non sono esportabili.
 * - Blocco attivo (default): chiave legata allo sblocco (biometria o PIN), usabile per [AUTH_WINDOW_S] s dopo lo sblocco.
 *   load()/save() lanciano UserNotAuthenticatedException se la finestra e' scaduta: il chiamante chiede lo sblocco e riprova.
 * - Blocco spento (scelta dell'utente): chiave senza sblocco; i dati restano cifrati su disco ma l'app si apre direttamente.
 */
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
    private val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun lockEnabled() = prefs.getBoolean("lock", true)

    private fun key(alias: String, authBound: Boolean): SecretKey {
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val b = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (authBound) {
            b.setUserAuthenticationRequired(true)
            b.setUserAuthenticationParameters(AUTH_WINDOW_S,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            b.setInvalidatedByBiometricEnrollment(false)
        }
        kg.init(b.build())
        return kg.generateKey()
    }

    private fun decrypt(blob: String, k: SecretKey): String {
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }

    private fun encrypt(plain: String, k: SecretKey): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, k)
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    /** Migra i dati della v0.1.x (chiave senza sblocco) alla chiave corrente. */
    private fun migrate() {
        val old = prefs.getString("data", null) ?: return
        val v = try { Vault.fromJson(decrypt(old, key(OLD_ALIAS, false))) } catch (e: Exception) { Vault() }
        if (v.profiles.isNotEmpty()) save(v)
        prefs.edit().remove("data").apply()
        runCatching { ks.deleteEntry(OLD_ALIAS) }
    }

    /** Nessun vault salvato in nessuna modalita' (installazione nuova). */
    fun isEmpty() = prefs.getString("data2", null) == null && prefs.getString("data3", null) == null

    fun load(): Vault {
        val lock = lockEnabled()
        val k = if (lock) key(ALIAS, true) else key(ALIAS_PLAIN, false) // puo' lanciare UserNotAuthenticatedException
        migrate()
        val blob = prefs.getString(if (lock) "data2" else "data3", null) ?: return Vault()
        return try { Vault.fromJson(decrypt(blob, k)) }
        catch (e: java.security.GeneralSecurityException) { if (e is android.security.keystore.UserNotAuthenticatedException) throw e; Vault() }
    }

    fun save(v: Vault) {
        val lock = lockEnabled()
        val blob = encrypt(v.toJson(), if (lock) key(ALIAS, true) else key(ALIAS_PLAIN, false))
        prefs.edit().putString(if (lock) "data2" else "data3", blob).apply()
    }

    /** Cambia modalita' e ricifra il vault; l'eventuale blob dell'altra modalita' viene cancellato. */
    fun switchLock(enable: Boolean, v: Vault) {
        val before = lockEnabled()
        prefs.edit().putBoolean("lock", enable).apply()
        try { save(v) } catch (e: Exception) { prefs.edit().putBoolean("lock", before).apply(); throw e }
        prefs.edit().remove(if (enable) "data3" else "data2").apply()
    }

    companion object {
        const val AUTH_WINDOW_S = 120
        private const val ALIAS = "arrgh_profiles_v2"
        private const val ALIAS_PLAIN = "arrgh_profiles_plain"
        private const val OLD_ALIAS = "arrgh_profiles"
    }
}
