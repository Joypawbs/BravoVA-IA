package com.aistudio.bravova.adapters

import android.util.Base64
import com.aistudio.bravova.domain.AssistantPort
import com.aistudio.bravova.domain.AssistantTurn
import com.aistudio.bravova.domain.BravIaEngine
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Fallo de Bravo IA con el mensaje que ya viene en español del servidor (nunca lleva claves) */
class BraviaServerFailure(val code: Int, private val text: String = "") : Exception() {
    override val message: String
        get() = when {
            text.isNotBlank() -> text
            code == EMPTY -> "Gemini no devolvió texto."
            else -> "Bravo IA respondió $code."
        }

    companion object {
        const val EMPTY = -2
    }
}

/**
 * Adaptador de AssistantPort: Bravo IA pasa por nuestro servidor (servidor/ en el repo), que guarda
 * la clave de Gemini, elige el modelo (con respaldo si uno falla) y puede cambiar las reglas sin
 * publicar la app. La app ya no lleva ninguna clave dentro.
 */
class BraviaServerAssistant(private val url: String) : AssistantPort {
    override val isAvailable: Boolean get() = url.startsWith("https://")

    override fun stream(
        instruction: String, schema: String, history: List<AssistantTurn>, prompt: String, imageJpeg: ByteArray?,
    ): Flow<String> = flow {
        val body = requestBody(instruction, schema, history, prompt, imageJpeg)
        try {
            streamOnce(body, forceToken = false) { emit(it) }
        } catch (e: BraviaServerFailure) {
            // Token de App Check vencido o revocado: uno nuevo y otra vez (llega antes del primer texto)
            if (e.code == 401) streamOnce(body, forceToken = true) { emit(it) } else throw e
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun streamOnce(body: String, forceToken: Boolean, onText: suspend (String) -> Unit) {
        val builder = Request.Builder().url(url)
            .header("X-Bravia-Plataforma", "android")
            .post(body.toRequestBody("application/json".toMediaType()))
        // Sin token (emulador, instalación sin Play Integrity) la consulta va igual: el servidor
        // decide si la atiende (Remote Config "bravia_appcheck")
        AppCheckTokens.get(forceToken)?.let { builder.header("X-Firebase-AppCheck", it) }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code != 200) {
                throw BraviaServerFailure(response.code, errorMessage(response.body.string().take(2000)))
            }
            val source = response.body.source()
            var started = false
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val event = runCatching { Json.parseToJsonElement(line.removePrefix("data:").trim()).jsonObject }.getOrNull() ?: continue
                val text = (event["text"] as? JsonPrimitive)?.contentOrNull
                val error = event["error"] as? JsonObject
                when {
                    !text.isNullOrEmpty() -> { started = true; onText(text) }
                    error != null -> throw BraviaServerFailure(
                        (error["code"] as? JsonPrimitive)?.intOrNull ?: 502,
                        (error["message"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    )
                }
            }
            if (!started) throw BraviaServerFailure(BraviaServerFailure.EMPTY)
        }
    }

    /** Abre la conexión, despierta el servidor y deja listo el token de App Check */
    fun warmUp() {
        if (!isAvailable) return
        client.newCall(Request.Builder().url(url).build()).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = Unit
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) = response.close()
        })
        CoroutineScope(Dispatchers.IO).launch { AppCheckTokens.get(false) }
    }

    companion object {
        /** El servidor prueba hasta 3 modelos (10 s sin bytes cada uno) antes de rendirse */
        private val client: OkHttpClient by lazy {
            Http.client.newBuilder().readTimeout(40, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build()
        }

        /** Las reglas van aparte del catálogo para que el servidor pueda cambiarlas (Remote Config) */
        fun requestBody(instruction: String, schema: String, history: List<AssistantTurn>, prompt: String, image: ByteArray?): String {
            val rules = BravIaEngine.RULES
            val split = instruction.startsWith(rules)
            return buildJsonObject {
                put("rules", if (split) rules else "")
                put("context", if (split) instruction.substring(rules.length) else instruction)
                put("schema", schema)
                put("history", buildJsonArray {
                    history.forEach { t -> add(buildJsonObject { put("user", t.fromUser); put("text", t.text) }) }
                })
                put("prompt", prompt)
                if (image != null) put("image", Base64.encodeToString(image, Base64.NO_WRAP))
            }.toString()
        }

        private fun errorMessage(body: String): String = runCatching {
            ((Json.parseToJsonElement(body).jsonObject["error"] as JsonObject)["message"] as JsonPrimitive).content.take(200)
        }.getOrDefault("")
    }
}

/** Token de App Check para el servidor de Bravo IA; null si Firebase no está o no se pudo atestiguar */
object AppCheckTokens {
    suspend fun get(forceRefresh: Boolean): String? = runCatching {
        FirebaseAppCheck.getInstance(FirebaseApp.getInstance()).getAppCheckToken(forceRefresh).await().token
    }.getOrNull()
}
