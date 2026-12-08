package com.aistudio.bravova.dev.adapters

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.aistudio.bravova.dev.domain.DraftDisk
import com.aistudio.bravova.dev.domain.TokenStore
import com.aistudio.bravova.domain.CatalogFile
import com.aistudio.bravova.domain.RemoteContent
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * El token de GitHub cifrado con una clave del llavero de Android, que no sale de este teléfono
 * (no va en copias de seguridad ni pasa a otro). Nunca se imprime ni se muestra completo.
 */
class TokenVault(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("bravdev.llavero", Context.MODE_PRIVATE)

    override val token: String?
        get() = prefs.getString(KEY, null)?.let { stored ->
            runCatching {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
                String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
            }.getOrNull()
        }

    override fun save(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return remove()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    override fun remove() {
        prefs.edit().remove(KEY).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return store.getKey(ALIAS, null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "bravdev-github-token"
        const val KEY = "github-token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

/** "github_pat_…a1B2": suficiente para reconocerlo sin revelarlo */
fun tokenHint(token: String?): String? = token?.takeIf { it.length > 8 }?.let { it.take(11) + "…" + it.takeLast(4) }

/** Borrador y última revisión conocida en las preferencias de la app (sobreviven a cerrarla) */
class PrefsDraftDisk(context: Context) : DraftDisk {
    private val prefs = context.getSharedPreferences("bravdev.borrador", Context.MODE_PRIVATE)

    override fun load(key: String): RemoteContent? =
        prefs.getString(key, null)?.let { runCatching { RemoteContent.json.decodeFromString<RemoteContent>(it) }.getOrNull() }

    override fun save(key: String, content: RemoteContent) {
        prefs.edit().putString(key, content.encodedForCloud()).apply()
    }
}

/** El catálogo que trae la app (assets/catalogo.json, el mismo de iOS) */
object CatalogReader {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(context: Context): CatalogFile? = runCatching {
        context.assets.open("catalogo.json").bufferedReader().use { json.decodeFromString<CatalogFile>(it.readText()) }
    }.getOrNull()
}

/** La foto de cada producto (assets/fotos.json, el mismo de BravoVa: sku → url); se lee una vez */
object PhotoReader {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var urls: Map<String, String?>? = null

    fun url(context: Context, sku: String): String? {
        val map = urls ?: runCatching {
            context.assets.open("fotos.json").bufferedReader().use { json.decodeFromString<Map<String, String?>>(it.readText()) }
        }.getOrDefault(emptyMap()).also { urls = it }
        return map[sku]
    }
}
