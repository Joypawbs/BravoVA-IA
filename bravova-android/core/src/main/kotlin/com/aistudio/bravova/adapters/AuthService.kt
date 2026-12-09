package com.aistudio.bravova.adapters

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Inicio de sesión con Firebase Auth (el mismo proyecto que iOS).
 * - Google: hoja de cuentas del sistema (Credential Manager); su token se pasa a Firebase.
 * Los pedidos, listas y Bravísima siguen guardados en el teléfono; la cuenta da nombre y foto.
 * [webClientId] lo genera google-services en la app (R.string.default_web_client_id) y la app lo pasa.
 */
class AuthService(private val context: Context, private val webClientId: String) {
    data class User(val uid: String, val name: String, val email: String, val photo: String?, val provider: String)

    /** Firebase solo existe si el build trajo google-services.json. */
    val isConfigured: Boolean = FirebaseApp.getApps(context).isNotEmpty()

    var user by mutableStateOf<User?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)

    private val auth: FirebaseAuth? = if (isConfigured) FirebaseAuth.getInstance() else null

    init {
        auth?.let { a ->
            user = a.currentUser?.let(::map)
            a.addAuthStateListener { user = it.currentUser?.let(::map) }
        }
    }

    /** [activity] tiene que ser la actividad visible: ahí se abre la hoja de cuentas. */
    suspend fun signInWithGoogle(activity: Context) {
        val a = auth ?: run { errorMessage = "El inicio de sesión no está configurado en esta versión."; return }
        busy = true
        errorMessage = null
        try {
            // "Iniciar sesión con Google" (botón): siempre muestra la lista de cuentas, como en iOS
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val token = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
            a.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = describe(e)
        } finally {
            busy = false
        }
    }

    /** Token de la sesión para la nube de pedidos (Firebase lo renueva solo cuando vence) */
    suspend fun idToken(): String? = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()

    fun signOut() {
        auth?.signOut()
        user = null
    }

    /** Además de Firebase, olvida la cuenta elegida para que la próxima vez se pueda escoger otra. */
    suspend fun forgetChosenAccount() {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    private fun map(u: FirebaseUser) = User(
        uid = u.uid, name = u.displayName.orEmpty(), email = u.email.orEmpty(),
        photo = u.photoUrl?.toString(), provider = "Google",
    )

    private fun describe(e: Exception): String? = when (e) {
        is GetCredentialCancellationException -> null
        is NoCredentialException -> "No hay cuentas de Google en este teléfono. Agrega una en Ajustes › Cuentas."
        is FirebaseNetworkException -> "Sin conexión. Inténtalo de nuevo cuando tengas internet."
        is GetCredentialException -> "No se pudo iniciar sesión con Google (${e.type.substringAfterLast('.')})."
        else -> "No se pudo iniciar sesión: ${e.localizedMessage ?: e::class.simpleName}"
    }
}
