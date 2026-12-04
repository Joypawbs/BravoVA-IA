package com.aistudio.bravova.dev.app

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Candado de BravDev: huella o cara, con el PIN, patrón o contraseña del teléfono de respaldo.
 * Se pide al abrir la app y cada vez que vuelve del fondo. Sin bloqueo de pantalla no se abre.
 *
 * `enforced` es false solo en las capturas del CI (versión de prueba en el emulador), igual que
 * el simulador en iOS. La versión publicada siempre lleva candado.
 */
class AppLock(private val enforced: Boolean) {
    enum class State {
        LOCKED, CHECKING, UNLOCKED,
        /** El teléfono no tiene bloqueo de pantalla: no hay con qué proteger la app */
        UNAVAILABLE,
    }

    var state by mutableStateOf(if (enforced) State.LOCKED else State.UNLOCKED)
        private set

    /** Se pide sola al abrir o al volver del fondo; si se cancela, espera al botón */
    private var promptPending = true

    val isUnlocked: Boolean get() = state == State.UNLOCKED

    fun lock() {
        if (!enforced) return
        state = State.LOCKED
        promptPending = true
    }

    /** La pide sola una vez por apertura (así cancelar no la vuelve a lanzar en bucle) */
    fun unlockIfPending(activity: FragmentActivity) {
        if (!promptPending || state != State.LOCKED) return
        promptPending = false
        unlock(activity)
    }

    fun unlock(activity: FragmentActivity) {
        if (state != State.LOCKED && state != State.UNAVAILABLE) return
        if (BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            state = State.UNAVAILABLE
            return
        }
        state = State.CHECKING
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                state = State.UNLOCKED
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                state = State.LOCKED
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Abre BravDev")
                .setSubtitle("Para administrar la tienda")
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }

    private companion object {
        const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }
}
