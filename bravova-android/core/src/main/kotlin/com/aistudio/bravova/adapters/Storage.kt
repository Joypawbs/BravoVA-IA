package com.aistudio.bravova.adapters

import android.content.Context
import android.util.Log
import com.aistudio.bravova.domain.CloudData
import com.aistudio.bravova.domain.PersistencePort
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.RemoteContentPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Adaptador de PersistencePort sobre SharedPreferences: cada valor es un JSON con la clave de iOS. */
class PreferencesStore(context: Context) : PersistencePort {
    private val prefs = context.getSharedPreferences("bravova", Context.MODE_PRIVATE)

    override fun <T> load(serializer: KSerializer<T>, key: String): T? =
        prefs.getString(key, null)?.let { text -> runCatching { json.decodeFromString(serializer, text) }.getOrNull() }

    override fun <T> save(serializer: KSerializer<T>, value: T, key: String) {
        prefs.edit().putString(key, json.encodeToString(serializer, value)).apply()
    }

    override fun string(key: String): String? = prefs.getString(key, null)

    override fun setString(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }

    /** Ajustes sencillos (sí/no) de la pantalla de ajustes */
    fun flag(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    fun setFlag(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()

    private companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    }
}

/** Cliente HTTP compartido (fotos, contenido publicado y Gemini) */
object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }
}

/** Lee lo publicado por BravDev desde la CDN pública de GitHub (gratis, sin claves en la app) */
class GitHubContentReader : RemoteContentPort {
    override suspend fun fetch(): RemoteContent? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(CloudData.RAW_URL).cacheControl(CacheControl.FORCE_NETWORK).build()
            Http.client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build().newCall(request).execute().use { r ->
                if (r.code != 200) null else RemoteContent.json.decodeFromString(RemoteContent.serializer(), r.body.string())
            }
        }.onFailure { Log.i("BravoVa", "Nube: no se pudo leer (${it.javaClass.simpleName})") }.getOrNull()
    }
}

/** Última copia buena en disco: sin conexión se sigue viendo lo último publicado */
class RemoteContentCache(context: Context) {
    private val file = File(context.filesDir, "contenido.json")

    fun load(): RemoteContent? = runCatching {
        RemoteContent.json.decodeFromString(RemoteContent.serializer(), file.readText())
    }.getOrNull()

    fun save(content: RemoteContent) {
        runCatching {
            val tmp = File(file.parentFile, "contenido.json.tmp")
            tmp.writeText(RemoteContent.json.encodeToString(RemoteContent.serializer(), content))
            tmp.renameTo(file)
        }
    }
}
