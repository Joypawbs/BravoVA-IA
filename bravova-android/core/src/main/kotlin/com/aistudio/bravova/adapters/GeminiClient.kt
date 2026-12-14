package com.aistudio.bravova.adapters

import android.util.Base64
import com.aistudio.bravova.domain.AssistantPort
import com.aistudio.bravova.domain.AssistantTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Fallo de Gemini con el mensaje que se le muestra al cliente (nunca contiene la clave) */
class GeminiFailure(val code: Int, val body: String = "") : Exception() {
    override val message: String
        get() = when (code) {
            NO_KEY -> "Bravo IA no tiene clave de Gemini en esta compilación."
            EMPTY -> "Gemini no devolvió texto."
            429 -> "Bravo IA alcanzó el límite de consultas. Prueba en un minuto."
            503 -> "Gemini está saturado en este momento. Prueba de nuevo en unos segundos."
            403 -> "La clave de Gemini no tiene permiso (403). ${googleMessage(body)}"
            else -> "Gemini respondió $code: ${body.take(160)}"
        }

    /** Sin clave o clave sin permiso: probar otro modelo no sirve */
    val isPermanent: Boolean get() = code == NO_KEY || code == 401 || code == 403

    companion object {
        const val NO_KEY = -1
        const val EMPTY = -2

        private fun googleMessage(body: String): String = runCatching {
            Json.parseToJsonElement(body).jsonObject["error"]!!.jsonObject["message"]!!.let { (it as JsonPrimitive).content.take(160) }
        }.getOrDefault("")
    }
}

/** Adaptador de AssistantPort: Gemini con cambio de modelo si uno falla antes de responder. */
class GeminiAssistant(private val apiKey: String) : AssistantPort {
    override val isAvailable: Boolean get() = apiKey.isNotEmpty()

    override fun stream(
        instruction: String, schema: String, history: List<AssistantTurn>, prompt: String, imageJpeg: ByteArray?,
    ): Flow<String> = flow {
        var lastError: Throwable = GeminiFailure(GeminiFailure.EMPTY)
        for ((attempt, model) in ATTEMPTS.withIndex()) {
            var started = false
            try {
                // Un 503/429 suele ser un pico de segundos: pequeña espera antes del último intento
                if (attempt == ATTEMPTS.lastIndex) delay(1_200)
                val client = GeminiClient(apiKey, model, instruction, schema)
                client.stream(history, prompt, imageJpeg) { started = true; emit(it) }
                // 200 sin texto (filtro de seguridad, corte del modelo): probar el siguiente
                if (!started) throw GeminiFailure(GeminiFailure.EMPTY)
                return@flow
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                lastError = e
                // Ya se mostró texto (no se repite con otro modelo) o la clave no sirve
                if (started || (e as? GeminiFailure)?.isPermanent == true) break
            }
        }
        throw lastError
    }.flowOn(Dispatchers.IO)

    companion object {
        /** Nivel gratuito de AI Studio: el principal y el de respaldo tienen cupos separados */
        const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
        const val FALLBACK_MODEL = "gemini-3.1-flash-lite"
        /** Principal, respaldo y otra vez el principal (los 503 suelen ser picos breves) */
        val ATTEMPTS = listOf(PRIMARY_MODEL, FALLBACK_MODEL, PRIMARY_MODEL)
    }
}

/** Cliente REST de la API de Gemini (generativelanguage.googleapis.com), sin Firebase. */
class GeminiClient(
    private val apiKey: String,
    private val model: String,
    private val systemInstruction: String?,
    /** Esquema JSON como TEXTO: se pega tal cual para que Gemini respete el orden de las claves */
    private val jsonSchema: String?,
    private val maxOutputTokens: Int = 2048,
) {
    /** Respuesta por fragmentos (SSE): cada texto nuevo llega a `onText` */
    suspend fun stream(history: List<AssistantTurn>, prompt: String, image: ByteArray?, onText: suspend (String) -> Unit) {
        try {
            streamOnce(history, prompt, image, schema = true, onText)
        } catch (e: GeminiFailure) {
            // El 400 llega antes del primer fragmento: reintentar sin esquema no duplica texto
            if (e.code == 400 && jsonSchema != null) streamOnce(history, prompt, image, schema = false, onText) else throw e
        }
    }

    private suspend fun streamOnce(
        history: List<AssistantTurn>, prompt: String, image: ByteArray?, schema: Boolean, onText: suspend (String) -> Unit,
    ) {
        if (apiKey.isEmpty()) throw GeminiFailure(GeminiFailure.NO_KEY)
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", apiKey)
            .post(body(history, prompt, image, schema).toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw GeminiFailure(response.code, response.body.string().take(2000))
            val source = response.body.source()
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                text(line.removePrefix("data:").trim())?.takeIf { it.isNotEmpty() }?.let { onText(it) }
            }
        }
    }

    private fun body(history: List<AssistantTurn>, prompt: String, image: ByteArray?, schema: Boolean): String {
        val parts = buildJsonArray {
            if (image != null) add(buildJsonObject {
                put("inlineData", buildJsonObject {
                    put("mimeType", "image/jpeg")
                    put("data", Base64.encodeToString(image, Base64.NO_WRAP))
                })
            })
            if (prompt.isNotEmpty()) add(buildJsonObject { put("text", prompt) })
        }
        val contents = buildJsonArray {
            history.forEach { turn ->
                add(buildJsonObject {
                    put("role", if (turn.fromUser) "user" else "model")
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", turn.text) }) })
                })
            }
            add(buildJsonObject { put("role", "user"); put("parts", parts) })
        }
        val schemaText = jsonSchema.takeIf { schema }
        val root = buildJsonObject {
            put("contents", contents)
            put("generationConfig", buildJsonObject {
                put("maxOutputTokens", maxOutputTokens)
                put("responseMimeType", "application/json")
                if (schemaText != null) put("responseJsonSchema", SCHEMA_MARKER)
            })
            systemInstruction?.let { sys ->
                put("systemInstruction", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", sys) }) }) })
            }
        }.toString()
        // Un objeto JSON pierde el orden de las claves: el esquema se pega como texto literal en su clave exacta
        if (schemaText == null) return root
        val target = "\"responseJsonSchema\":\"$SCHEMA_MARKER\""
        return if (target in root) root.replace(target, "\"responseJsonSchema\":$schemaText") else root.replace("\"$SCHEMA_MARKER\"", schemaText)
    }

    /** Junta el texto de todas las partes del primer candidato (sin los "pensamientos") */
    private fun text(json: String): String? = runCatching {
        val candidate = Json.parseToJsonElement(json).jsonObject["candidates"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val parts = candidate["content"]?.jsonObject?.get("parts") as? JsonArray ?: return null
        parts.mapNotNull { it as? JsonObject }
            .filter { (it["thought"] as? JsonPrimitive)?.booleanOrNull != true }
            .mapNotNull { (it["text"] as? JsonPrimitive)?.contentOrNull }
            .joinToString("")
    }.getOrNull()

    companion object {
        private const val SCHEMA_MARKER = "__BRAVIA_SCHEMA__"

        /** Sin bytes en 10 s se da por caído y se pasa al siguiente modelo */
        private val client: OkHttpClient by lazy {
            Http.client.newBuilder().readTimeout(10, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
        }

        /** Abre la conexión TLS por adelantado para que la primera pregunta no la pague */
        fun warmUp(apiKey: String) {
            if (apiKey.isEmpty()) return
            val r = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/${GeminiAssistant.PRIMARY_MODEL}")
                .header("x-goog-api-key", apiKey).build()
            client.newCall(r).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = Unit
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) = response.close()
            })
        }
    }
}
