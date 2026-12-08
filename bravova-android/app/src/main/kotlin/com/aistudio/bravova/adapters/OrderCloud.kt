package com.aistudio.bravova.adapters

import android.util.Log
import com.aistudio.bravova.domain.CloudOrder
import com.aistudio.bravova.domain.OrderCloudPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Pedidos de la cuenta en Cloud Firestore, por su API REST con el token de la sesión (sin el SDK,
 * igual que en iOS). Las reglas de la base solo dejan a cada usuario leer y escribir los suyos.
 */
class FirestoreOrderCloud(private val token: suspend () -> String?) : OrderCloudPort {

    override suspend fun fetch(uid: String): List<CloudOrder>? = withContext(Dispatchers.IO) {
        val bearer = token() ?: return@withContext null
        // Una consulta (runQuery) y no el listado de la colección: esta base solo deja leer
        // colecciones con consultas, que son las que pasan por las reglas de seguridad
        val query = buildJsonObject {
            put("structuredQuery", buildJsonObject {
                put("from", buildJsonArray { add(buildJsonObject { put("collectionId", COLLECTION) }) })
            })
        }.toString()
        runCatching {
            val request = Request.Builder().url("$BASE/users/$uid:runQuery").header("Authorization", "Bearer $bearer")
                .post(query.toRequestBody(JSON_TYPE)).build()
            val body = call(request) ?: return@runCatching null
            json.parseToJsonElement(body).jsonArray.mapNotNull { row -> row.jsonObject["document"]?.jsonObject?.let(::read) }
                .also { Log.i("BravoVa", "Pedidos en la nube: ${it.size} leídos") }
        }.onFailure { Log.i("BravoVa", "Pedidos en la nube: no se pudieron leer (${it.javaClass.simpleName})") }.getOrNull()
    }

    override suspend fun push(uid: String, orders: List<CloudOrder>): Boolean = withContext(Dispatchers.IO) {
        val bearer = token() ?: return@withContext false
        // Un solo envío por tanda (Firestore acepta hasta 500 escrituras juntas)
        orders.chunked(MAX_WRITES).all { chunk ->
            val writes = buildJsonArray { chunk.forEach { add(write(uid, it)) } }
            val payload = buildJsonObject { put("writes", writes) }.toString()
            val request = Request.Builder().url("$BASE:commit").header("Authorization", "Bearer $bearer")
                .post(payload.toRequestBody(JSON_TYPE)).build()
            runCatching { call(request) != null }.getOrDefault(false)
                .also { ok -> if (ok) Log.i("BravoVa", "Pedidos en la nube: ${chunk.size} subidos") }
        }
    }

    private fun read(doc: JsonObject): CloudOrder? {
        val fields = doc["fields"]?.jsonObject ?: return null
        val key = doc["name"]?.jsonPrimitive?.content?.substringAfterLast('/') ?: return null
        return CloudOrder(
            key = key,
            json = fields["order"]?.jsonObject?.get("stringValue")?.jsonPrimitive?.content,
            updatedAt = fields["updatedAt"]?.jsonObject?.get("integerValue")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            deleted = fields["deleted"]?.jsonObject?.get("booleanValue")?.jsonPrimitive?.boolean ?: false,
        )
    }

    private fun write(uid: String, order: CloudOrder) = buildJsonObject {
        put("update", buildJsonObject {
            put("name", "$DOCUMENTS/users/$uid/$COLLECTION/${order.key}")
            put("fields", buildJsonObject {
                put("order", buildJsonObject { put("stringValue", order.json.orEmpty()) })
                put("updatedAt", buildJsonObject { put("integerValue", order.updatedAt.toString()) })
                put("deleted", buildJsonObject { put("booleanValue", order.deleted) })
            })
        })
    }

    /** El cuerpo de la respuesta si salió bien; null si no */
    private fun call(request: Request): String? = Http.client.newCall(request).execute().use { r ->
        if (r.isSuccessful) r.body.string() else null.also { Log.i("BravoVa", "Pedidos en la nube: HTTP ${r.code} ${r.body.string().take(ERROR_PREVIEW)}") }
    }


    private companion object {
        const val PROJECT = "gen-lang-client-0590253686"
        /** La base que ya tenía el proyecto (plan gratis): los pedidos van en su propia colección */
        const val DATABASE = "ai-studio-android-bravova-a4e573d9-b4f2-44a4-af7f-b9667f2faaf3"
        const val DOCUMENTS = "projects/$PROJECT/databases/$DATABASE/documents"
        const val BASE = "https://firestore.googleapis.com/v1/$DOCUMENTS"
        const val COLLECTION = "bravovaOrders"
        const val MAX_WRITES = 400
        /** Cuánto del mensaje de error se anota en el registro */
        const val ERROR_PREVIEW = 300
        val JSON_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true }
    }
}
