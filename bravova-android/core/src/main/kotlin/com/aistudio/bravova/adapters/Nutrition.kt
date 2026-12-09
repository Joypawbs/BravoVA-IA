package com.aistudio.bravova.adapters

import com.aistudio.bravova.domain.Product
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.DecimalFormat
import java.util.concurrent.TimeUnit

/** Qué producto es un código escaneado, según la base pública (nunca se da por hecho que esté en el catálogo) */
sealed interface BarcodeLookup {
    data object Loading : BarcodeLookup
    data class Found(val name: String, val brand: String?) : BarcodeLookup
    data object Unknown : BarcodeLookup
    data object Failed : BarcodeLookup
}

/** Valores por 100 g de Open Food Facts (de referencia: la foto puede ser de otra marca). */
data class NutritionFacts(val rows: List<Pair<String, String>>, val grade: String?)

object Nutrition {
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val number = DecimalFormat("0.#")
    private val cache = HashMap<String, NutritionFacts?>()

    private val fields = listOf(
        Triple("Energía", "energy-kcal_100g", "kcal"), Triple("Grasas", "fat_100g", "g"),
        Triple("Azúcares", "sugars_100g", "g"), Triple("Proteínas", "proteins_100g", "g"), Triple("Sal", "salt_100g", "g"),
    )

    /**
     * Código de barras de la foto ORIGINAL del catálogo (Open Food Facts): la foto que se ve ahora
     * es de estudio y no lleva código.
     */
    fun barcode(product: Product): String? {
        val url = product.imageUrl?.takeIf { "openfoodfacts.org" in it } ?: return null
        val match = Regex("/products/[0-9/]+/").find(url) ?: return null
        return match.value.removePrefix("/products/").filter(Char::isDigit).takeIf { it.length >= 8 }
    }

    suspend fun facts(product: Product): NutritionFacts? {
        val code = barcode(product) ?: return null
        if (code in cache) return cache[code]
        val result = withContext(Dispatchers.IO) { runCatching { fetch(code) }.getOrNull() }
        cache[code] = result
        return result
    }

    private fun fetch(code: String): NutritionFacts? {
        val request = Request.Builder()
            .url("https://world.openfoodfacts.org/api/v2/product/$code?fields=nutriments,nutriscore_grade")
            .header("User-Agent", "BravoVa-Android/4.0")
            .build()
        val body = client.newCall(request).execute().use { if (it.isSuccessful) it.body.string() else null } ?: return null
        val product = json.parseToJsonElement(body).jsonObject["product"] as? JsonObject ?: return null
        val nutriments = product["nutriments"] as? JsonObject ?: return null
        // El número puede venir como número o como texto; si no es número, se omite
        val rows = fields.mapNotNull { (name, key, unit) ->
            val p = nutriments[key]?.jsonPrimitive ?: return@mapNotNull null
            val value = p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
            name to "${number.format(value)} $unit"
        }
        val grade = product["nutriscore_grade"]?.jsonPrimitive?.contentOrNull?.takeIf { it in setOf("a", "b", "c", "d", "e") }
        return NutritionFacts(rows, grade).takeIf { rows.isNotEmpty() }
    }

    /** Consulta pública: solo se envía el número del código, sin datos del usuario */
    suspend fun lookUp(code: String): BarcodeLookup = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,product_name_es,brands")
                .header("User-Agent", "BravoVa-Android/4.0")
                .build()
            // 404 también trae JSON ("status": 0): es "no está", no un fallo de conexión
            val body = client.newCall(request).execute().use { if (it.isSuccessful || it.code == 404) it.body.string() else null }
                ?: return@runCatching BarcodeLookup.Failed
            val root = json.parseToJsonElement(body).jsonObject
            val product = root["product"] as? JsonObject
            if (root["status"]?.jsonPrimitive?.contentOrNull != "1" || product == null) return@runCatching BarcodeLookup.Unknown
            val name = listOf("product_name_es", "product_name").firstNotNullOfOrNull { k ->
                product[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            } ?: return@runCatching BarcodeLookup.Unknown
            val brand = product["brands"]?.jsonPrimitive?.contentOrNull?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            BarcodeLookup.Found(name, brand)
        }.getOrElse { BarcodeLookup.Failed }
    }
}
