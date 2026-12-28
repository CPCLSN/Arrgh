package dev.arrgh.app.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.arrgh.app.R

/** Sblocco con impronta/volto (classe forte) oppure PIN/schema del telefono. */
class Biometrics(private val act: FragmentActivity) {
    private val auth = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    fun available() = BiometricManager.from(act).canAuthenticate(auth) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(onOk: () -> Unit, onFail: (String) -> Unit, title: String = "Sblocca " + act.getString(R.string.app_name)) {
        val p = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(code: Int, msg: CharSequence) = onFail(msg.toString())
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title)
            .setAllowedAuthenticators(auth).build())
    }
}
