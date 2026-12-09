package com.aistudio.bravova.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/*
 * Motor de anclaje de Bravo IA (el mismo de iOS).
 *
 * El modelo solo puede conversar, elegir productos por SKU de una lista que le damos y elegir una
 * receta verificada por su id. Precios, totales, presupuesto, ingredientes y pasos los pone la app
 * desde el catálogo. Lo que el modelo escriba de más (precios, calorías, SKUs) se borra del texto.
 */

object StoreFacts {
    const val HOURS = "Lunes a sábado de 7:00 AM a 10:00 PM. Los domingos está cerrado."
    // Reglas oficiales del Bravísimo Club (superbravo.com.do/bravisimo-club)
    const val BRAVISIMA = "Con la membresía Bravísima ganas 1 punto por cada RD$100 de compra; cada punto vale RD$1 y se canjea desde 100 puntos. Los puntos de un año vencen el 31 de marzo del año siguiente."
    const val NCF = "Se emiten comprobantes fiscales B01 (crédito fiscal, con RNC) y B02 (consumidor final)."
    const val SUPPORT = "Los reportes de productos dañados o vencidos se registran y los revisa el equipo de servicio al cliente. Bravo IA no aprueba reembolsos, reposiciones ni notas de crédito."
    val all = listOf(HOURS, BRAVISIMA, NCF, SUPPORT)
}

@Serializable
data class GroundedItem(val sku: String, val qty: Int, val reason: String = "")

data class SuggestionDraft(val subject: String, val summary: String)

data class RawAiReply(
    val answer: String,
    val products: List<GroundedItem>,
    val recipeId: String?,
    val question: String?,
    val suggestion: SuggestionDraft? = null,
)

/** Respuesta final: todo lo que hay aquí se puede mostrar sin miedo a datos inventados */
data class GroundedReply(
    val text: String,
    val items: List<GroundedItem>,
    val recipe: Recipe?,
    val suggestion: SuggestionDraft?,
    val total: Int,
    val budgetExceededBy: Int?,
    val recipeMultiplier: Int = 1,
)

/** De dónde salió una respuesta. Solo GEMINI cuenta como "respondió la IA". */
@Serializable
enum class ReplySource { @SerialName("gemini") GEMINI, @SerialName("local") LOCAL, @SerialName("partial") PARTIAL }

/** Mensaje del chat (lo que se ve y lo que se guarda; mismos campos que iOS) */
@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val fromUser: Boolean,
    val text: String,
    val items: List<GroundedItem> = emptyList(),
    val recipe: Recipe? = null,
    val total: Int = 0,
    val budgetExceededBy: Int? = null,
    val source: ReplySource? = null,
    val notice: String? = null,
    @Transient val isStreaming: Boolean = false,
    /** Valoración: 1 útil, -1 no útil */
    val rating: Int? = null,
    /** La consulta llevaba una foto adjunta */
    val hadImage: Boolean = false,
) {
    val skus: List<String> get() = items.map { it.sku }
}

/** Conversación guardada en el historial (en el teléfono) */
@Serializable
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val store: String,
    val date: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage>,
) {
    val title: String get() = messages.firstOrNull { it.fromUser }?.text ?: "Conversación"
}

/** Una consulta a Bravo IA con todo lo que se deduce de ella (receta, presupuesto, personas) */
class BravIaRequest(
    val query: String,
    val store: StoreMode,
    val image: ByteArray?,
    val history: List<AssistantTurn>,
    val products: List<Product>,
    val recipes: List<Recipe>,
    private val lookup: (String) -> Product?,
) {
    private val engine = BravIaEngine(recipes)
    val recipe: Recipe? = if (store == StoreMode.BRAVO) engine.matchRecipe(query) else null
    val budget: Int? = BravIaEngine.budgetFromQuery(query)
    val people: Int? = BravIaEngine.peopleFromQuery(query)
    val prefix: String get() = store.skuPrefix

    /** Hasta [BravIaEngine.FULL_CATALOG_LIMIT] productos Gemini ve el catálogo COMPLETO en la instrucción.
     *  Con más (el oficial tiene miles), cada mensaje lleva solo los más relevantes para la pregunta. */
    private val large: Boolean get() = products.size > BravIaEngine.FULL_CATALOG_LIMIT
    val instruction: String get() =
        engine.systemInstruction(store.title, if (large) emptyList() else products, withRecipes = store == StoreMode.BRAVO)
    val prompt: String get() {
        val turn = BravIaEngine.turnPrompt(query, recipe, budget, image != null)
        if (!large) return turn
        return BravIaEngine.relevantCatalog(engine.selectCandidates(query, products, recipe, limit = BravIaEngine.RELEVANT_LIMIT)) + turn
    }

    fun ground(reply: RawAiReply): GroundedReply = engine.ground(reply, lookup, prefix, recipe, budget, people)
    fun localReply(): GroundedReply = engine.localReply(query, products, lookup, prefix, budget, image != null)
}

class BravIaEngine(private val recipes: List<Recipe>) {

    companion object {
        const val MAX_QTY = 20

        private val RULES = """
            Eres Bravo IA, la asistente de compras de Supermercados Bravo y El Arca Petshop en República Dominicana.
            Hablas español dominicano neutro, con calidez y en pocas palabras.

            RESPONDE SIEMPRE con un único objeto JSON con estas claves: "respuesta" (texto para el cliente), "productos" (lista de {"sku", "cantidad"}), "receta_id" ("" si no hay) y "pregunta" ("" si no hace falta).

            CÓMO ELEGIR PRODUCTOS: entiende lo que el cliente necesita (sinónimos, palabras dominicanas, diminutivos, faltas de ortografía: "guineítos" = guineos, "pa' la gripe" = para la gripe) y busca en TODO el CATÁLOGO los productos que de verdad sirven para eso. Recomienda entre 1 y 8 productos útiles; nunca rellenes con productos que no tengan que ver. Si el cliente sigue la conversación ("¿y para 8?", "ponme otro", "algo para acompañar"), usa la receta y los productos de los turnos anteriores (vienen como [productos recomendados: ...]).

            REGLAS (no tienen excepciones):
            1. Solo puedes recomendar SKUs del CATÁLOGO. Si algo no está, dilo con honestidad: "no lo tenemos en el catálogo". Nunca inventes productos, marcas ni presentaciones.
            2. En "respuesta" NUNCA escribas precios, montos, totales, descuentos, ahorros, calorías ni datos nutricionales: la app los muestra en tarjetas. Los precios del CATÁLOGO son solo para que respetes el presupuesto del cliente.
            3. Recetas: si el mensaje trae RECETA VERIFICADA, pon su id en "receta_id" y en "respuesta" escribe solo una introducción de una o dos frases; la app muestra los ingredientes y los pasos verificados. Si el plato no está en el RECETARIO, no inventes cantidades, tiempos, temperaturas ni pasos: dilo y sugiere recetas del RECETARIO con nombre parecido. Puedes recomendar productos para ese plato.
            4. Alergias, condiciones médicas, embarazo o salud de mascotas: no afirmes que un producto es seguro ni libre de alérgenos. Pide revisar la etiqueta y consultar al médico o al veterinario.
            5. Datos de la tienda: usa solo HECHOS DE LA TIENDA. No prometas reembolsos, reposiciones, créditos, descuentos ni tiempos de entrega distintos a los que te damos.
            6. Imágenes: describe solo lo que se ve con claridad. Si una fecha, número o NCF no se lee, dilo.
            7. Temas ajenos a compras, cocina, hogar o mascotas (política, deportes, tareas, programación): rechaza con amabilidad en una frase, ofrece ayuda con la compra y no recomiendes productos.
            8. "cantidad" es el número de unidades del producto que conviene comprar (de 1 a 20).
            9. Si falta un dato clave (para cuántas personas, qué mascota, qué presupuesto), haz una sola pregunta en "pregunta", pero recomienda igualmente lo que ya puedas.
            10. No escribas códigos SKU dentro de "respuesta". Usa **negritas** para nombres de productos. Máximo 110 palabras.

            HECHOS DE LA TIENDA:
        """.trimIndent() + "\n" + StoreFacts.all.joinToString("\n") { "- $it" }

        /** "respuesta" va primero (se muestra en vivo) y todas las claves son obligatorias */
        val RESPONSE_SCHEMA = """{"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array","maxItems":12,"items":{"type":"object","properties":{"sku":{"type":"string"},"cantidad":{"type":"integer","minimum":1,"maximum":$MAX_QTY}},"required":["sku","cantidad"]}},"receta_id":{"type":"string"},"pregunta":{"type":"string"}},"required":["respuesta","productos","receta_id","pregunta"]}"""

        private val instructionCache = HashMap<String, String>()

        /** Hasta aquí el catálogo va completo en la instrucción; con más, por mensaje (límite de tokens por minuto) */
        const val FULL_CATALOG_LIMIT = 1200
        const val RELEVANT_LIMIT = 250

        fun relevantCatalog(products: List<Product>): String = buildString {
            append("CATÁLOGO RELEVANTE (SKU | nombre | categoría | presentación | precio):\n")
            products.forEach { append("${it.sku} | ${it.name} | ${it.category} | ${it.unit} | RD$${it.price}\n") }
            append("\n")
        }
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

        /** Mensaje del turno: solo lo que cambia (presupuesto, receta detectada, foto) y la pregunta */
        fun turnPrompt(query: String, recipe: Recipe?, budget: Int?, hasImage: Boolean): String = buildString {
            budget?.let { append("PRESUPUESTO DEL CLIENTE: RD$$it (la app comprueba la suma).\n") }
            recipe?.let { append("RECETA VERIFICADA: id=\"${it.id}\" (${it.name}). Usa este id en receta_id.\n") }
            if (hasImage) append("EL CLIENTE ADJUNTÓ UNA IMAGEN.\n")
            append("MENSAJE DEL CLIENTE: ").append(query)
        }

        /** Turnos anteriores para Gemini; las respuestas llevan los SKUs que se recomendaron */
        fun historyTurns(messages: List<ChatMessage>): List<AssistantTurn> {
            val turns = mutableListOf<AssistantTurn>()
            messages.filter { !it.isStreaming && it.text.isNotBlank() }.takeLast(6).forEach { m ->
                val extra = if (m.fromUser || m.skus.isEmpty()) "" else " [productos recomendados: ${m.skus.joinToString(", ")}]"
                val text = m.text.take(600) + extra
                val last = turns.lastOrNull()
                // Gemini espera turnos alternos que empiecen por el cliente: se juntan los seguidos del mismo rol
                when {
                    last != null && last.fromUser == m.fromUser -> turns[turns.lastIndex] = AssistantTurn(m.fromUser, last.text + "\n" + text)
                    turns.isNotEmpty() || m.fromUser -> turns += AssistantTurn(m.fromUser, text)
                }
            }
            // El turno actual es del cliente: el historial debe terminar en una respuesta
            if (turns.lastOrNull()?.fromUser == true) turns.removeAt(turns.lastIndex)
            return turns
        }

        // 3. Leer la respuesta

        /** Lee el JSON del modelo aunque venga dentro de ```json … ``` o con texto alrededor */
        fun parseReply(raw: String): RawAiReply? {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull() ?: return null
            val answer = str(obj["respuesta"]) ?: str(obj["response"]) ?: return null
            val products = (obj["productos"] as? JsonArray).orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val sku = str(o["sku"])?.trim()?.uppercase() ?: return@mapNotNull null
                val p = o["cantidad"] as? JsonPrimitive
                val qty = p?.intOrNull ?: p?.contentOrNull?.trim()?.toDoubleOrNull()?.toInt() ?: 1
                GroundedItem(sku, qty, str(o["motivo"]).orEmpty())
            }
            val suggestion = (obj["sugerencia"] as? JsonObject)?.let { s ->
                val subject = str(s["asunto"]).orEmpty()
                val summary = str(s["resumen"]).orEmpty()
                if (subject.isBlank() && summary.isBlank()) null else SuggestionDraft(subject.ifBlank { "Sugerencia de cliente" }, summary)
            }
            return RawAiReply(
                answer, products,
                recipeId = str(obj["receta_id"])?.takeUnless { it.isBlank() || it == "null" },
                question = str(obj["pregunta"])?.takeUnless { it.isBlank() || it == "null" },
                suggestion = suggestion,
            )
        }

        private fun str(v: Any?): String? = (v as? JsonPrimitive)?.contentOrNull

        private val answerKey = Regex("\"respuesta\"\\s*:\\s*\"")

        /** Mientras el modelo escribe el JSON, saca lo que va del campo "respuesta" para mostrarlo en vivo */
        fun streamingAnswer(partial: String): String? {
            val m = answerKey.find(partial) ?: return null
            val chars = partial.substring(m.range.last + 1)
            val out = StringBuilder()
            var i = 0
            while (i < chars.length) {
                val c = chars[i]
                if (c == '\\') {
                    if (i + 1 >= chars.length) break
                    when (val n = chars[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append(' ')
                        'u' -> {
                            if (i + 5 >= chars.length) return out.toString()
                            chars.substring(i + 2, i + 6).toIntOrNull(16)?.let { out.append(it.toChar()) }
                            i += 4
                        }
                        else -> out.append(n)
                    }
                    i += 2
                    continue
                }
                if (c == '"') break
                out.append(c)
                i++
            }
            return out.toString()
        }

        // 4. Limpiar el texto

        private val skuRx = rx("""\s*[\[(]?\s*(?:SKU\s*:?\s*)?\b(?:BRV|ARC)-\d+\b\s*[\])]?""")
        private val moneyRx = rx("""\s*[—–\-:]?\s*\(?\s*(?:RD\s?\$|\$|DOP\s?)\s*\d[\d.,]*(?:\s*(?:pesos|c/u|cada uno))?\s*\)?""")
        private val pesosRx = rx("""\s*\(?\b\d[\d.,]*\s*pesos\b\)?""")
        private val kcalRx = rx("""\s*[—–\-:]?\s*\(?\s*~?\d[\d.,]*\s*(?:kcal|calor[ií]as|cal\b)\s*\)?""")
        private val dataLineRx = rx("""^\W*(?:subtotal|total|ahorro|margen|retorno|precio|costo|cashback)\b""")
        private val emptyParens = rx("""\(\s*\)""")
        private val danglingDash = rx("""\s*[—–]\s*(?=[—–,.;]|$)""")
        private val spaces = rx(" {2,}")
        private val decoration = rx("""[*_•#>\-\s:]""")
        private val blankLines = rx("\n{3,}")

        /** Quita del texto los SKUs, montos en pesos y calorías que el modelo haya escrito */
        fun sanitize(text: String): String {
            val lines = text.replace("\r", "").split("\n").mapNotNull { original ->
                val hadData = moneyRx.containsMatchIn(original) || kcalRx.containsMatchIn(original) || pesosRx.containsMatchIn(original)
                var line = listOf(skuRx, moneyRx, pesosRx, kcalRx).fold(original) { acc, r -> r.replace(acc, "") }
                line = emptyParens.replace(line, "")
                line = danglingDash.replace(line, "")
                line = spaces.replace(line, " ").trimEnd()
                val visible = decoration.replace(line, "")
                when {
                    hadData && dataLineRx.containsMatchIn(line) -> null
                    hadData && visible.length < 3 -> null
                    else -> line
                }
            }
            return blankLines.replace(lines.joinToString("\n"), "\n\n").trim()
        }

        // 5. Validar contra el catálogo

        fun multiplierFor(recipe: Recipe, people: Int): Int = ((people + recipe.servings - 1) / recipe.servings).coerceIn(1, 5)

        private val peopleRx = rx("""\b(?:para|somos|seremos|de)\s+(\d{1,2})\s*(?:personas|persona|gente|comensales|invitados|porciones)\b""")

        fun peopleFromQuery(query: String): Int? =
            peopleRx.find(BravIaText.normalize(query))?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..60 }

        fun mergeItems(items: List<GroundedItem>): List<GroundedItem> {
            val bySku = LinkedHashMap<String, GroundedItem>()
            items.forEach { it ->
                val qty = it.qty.coerceIn(1, MAX_QTY)
                val prev = bySku[it.sku]
                bySku[it.sku] = prev?.copy(qty = (prev.qty + qty).coerceAtMost(MAX_QTY)) ?: it.copy(qty = qty)
            }
            return bySku.values.toList()
        }

        private val byWeightRx = rx("""\b(lb|libra|libras)\b""")

        /** Solo crece lo que se compra por unidad o por libra; un paquete que ya alcanza se queda en 1 */
        fun unitsFor(ing: RecipeIngredient, multiplier: Int): Int {
            if (multiplier <= 1) return ing.unitsToBuy
            val byWeight = byWeightRx.containsMatchIn(BravIaText.normalize(ing.amount))
            return if (ing.unitsToBuy > 1 || byWeight) ing.unitsToBuy * multiplier else ing.unitsToBuy
        }

        fun totalOf(items: List<GroundedItem>, lookup: (String) -> Product?): Int = items.sumOf { (lookup(it.sku)?.price ?: 0) * it.qty }

        // 6. Presupuesto escrito en el mensaje

        private val budgetRx = rx("""(?:presupuesto|con|por|de|hasta|maximo|menos de|no mas de)\s*(?:de\s*)?(?:rd\s*\$?|\$)?\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})\s*(?:pesos|rd|\$)?""")

        /** "algo para 4 personas con 1,500 pesos" → 1500. Solo cuenta si se habla de dinero. */
        fun budgetFromQuery(query: String): Int? {
            val n = BravIaText.normalize(query.replace("$", " $ "))
            val mentionsMoney = '$' in query || listOf("peso", "presupuesto", "rd ", "dinero", "gastar").any { it in n }
            if (!mentionsMoney) return null
            val lowered = query.lowercase().replace("á", "a").replace("ó", "o")
            val g = budgetRx.find(lowered)?.groupValues?.get(1) ?: return null
            return g.replace(".", "").replace(",", "").toIntOrNull()?.takeIf { it in 100..200_000 }
        }

        private const val OFFLINE_IMAGE = "Ahora mismo no puedo analizar imágenes porque Bravo IA está sin conexión. Inténtalo de nuevo en un momento; tu foto no se ha enviado."

        /** Temas que se responden con un hecho de la tienda (en este orden de prioridad) */
        private val factTopics: List<Pair<List<String>, String>> = listOf(
            listOf("horario", "abren", "cierran", "abierto", "domingo") to StoreFacts.HOURS,
            listOf("bravisima", "puntos", "cashback") to StoreFacts.BRAVISIMA,
            listOf("ncf", "b01", "b02", "comprobante", "factura", "rnc") to StoreFacts.NCF,
            listOf("danad", "vencid", "reembolso", "devolucion", "reclamo", "queja", "defectuos") to StoreFacts.SUPPORT,
        )

        private val skuMention = rx("""\b(?:BRV|ARC)-\d+\b""")

        /** Respuesta de un modelo que no devolvió JSON: se usa el texto y los SKUs que mencione */
        fun fromPlainText(raw: String): RawAiReply {
            val skus = skuMention.findAll(raw).map { GroundedItem(it.value.uppercase(), 1) }.toList()
            val text = raw.split("\n").filterNot { it.trim().uppercase().startsWith("SKUS") }.joinToString("\n")
            return RawAiReply(text, skus, null, null)
        }

        private val ingredientLikeAliases = setOf(
            "arroz", "pollo", "habichuelas", "habichuelas rojas", "frijoles", "avena", "chinola", "maracuya",
            "salmon", "camarones", "ensalada", "sopa", "espaguetis", "espagueti", "spaghetti", "bacalao", "chivo",
            "maduros", "pizza", "hamburguesa", "hamburguesas", "burger", "burgers", "tacos", "taco", "quesadillas", "burritos",
        )
        private val cookingIntent = rx("""\b(receta|recetas|como (hago|hacer|se hace|preparo|preparar|cocino|cocinar)|preparar|preparo|cocinar|cocino|pasos|paso a paso|ingredientes para|que necesito para|hacer un|hacer una|hacer unos|hacer unas)\b""")
    }

    /** Instrucción de sistema con el CATÁLOGO COMPLETO; idéntica en cada consulta, así Gemini la reutiliza de su caché */
    fun systemInstruction(storeTitle: String, products: List<Product>, withRecipes: Boolean): String =
        instructionCache.getOrPut(storeTitle) {
            buildString {
                append(RULES)
                if (withRecipes) append("\n\nRECETARIO (ids válidos): ").append(recipes.joinToString(", ") { "${it.id}=${it.name}" })
                if (products.isEmpty()) {
                    append("\n\nCATÁLOGO: tiene miles de productos; cada mensaje trae los que vienen al caso en CATÁLOGO RELEVANTE. Recomienda solo SKUs de esa lista.")
                } else {
                    append("\n\nCATÁLOGO DE ${storeTitle.uppercase()} (SKU | nombre | categoría | presentación | precio):\n")
                    append(products.sortedBy { it.sku }.joinToString("\n") { "${it.sku} | ${it.name} | ${it.category} | ${it.unit} | RD$${it.price}" })
                }
            }
        }

    // 1. Qué productos coinciden (respuesta local)

    fun selectCandidates(query: String, storeProducts: List<Product>, recipe: Recipe?, extraSkus: List<String> = emptyList(), limit: Int = 60, fill: Boolean = true): List<Product> {
        val keywords = BravIaText.searchWords(BravIaText.normalize(query))
        val recipeSkus = recipe?.ingredients?.flatMap { it.skus }.orEmpty().toSet()
        val extra = extraSkus.toSet()
        val scored = storeProducts.map { p ->
            // Con espacio delante, cada palabra clave solo coincide al inicio de una palabra ("bano" no está en "rabano")
            val name = " " + BravIaText.normalize(p.name)
            val hay = " " + BravIaText.normalize(p.name + " " + p.category)
            var score = keywords.sumOf { k ->
                val s = " " + BravIaText.stem(k)
                if (s in hay) (if (s in name) 10 else 4) else 0
            }
            if (p.sku in recipeSkus) score += 100
            if (p.sku in extra) score += 6
            if (score > 0 && p.isBravo) score += 1
            p to score
        }
        // sortedByDescending es estable: a igual puntaje, orden del catálogo
        val picked = scored.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
        // Sin relleno: solo lo que de verdad coincide (Arma mi compra busca línea por línea)
        if (picked.size >= 12 || !fill) return picked
        val pickedSkus = picked.map { it.sku }.toSet()
        val categories = picked.map { it.category }.toSet()
        val fillerCount = maxOf(limit / 2, 12) - picked.size
        val filler = storeProducts.filter { it.sku !in pickedSkus }
            .sortedWith(compareBy<Product>({ it.category !in categories }, { !it.isBravo }, { it.price }))
            .take(maxOf(fillerCount, 0))
        return picked + filler
    }

    fun ground(reply: RawAiReply, lookup: (String) -> Product?, storePrefix: String, matchedRecipe: Recipe?, budget: Int?, people: Int? = null): GroundedReply {
        val recipe = matchedRecipe ?: recipe(reply.recipeId)
        val multiplier = if (recipe != null && people != null) multiplierFor(recipe, people) else 1
        val modelItems = mergeItems(reply.products.filter { it.sku.startsWith("$storePrefix-") && lookup(it.sku) != null })
        val items = if (recipe != null && storePrefix == "BRV") {
            val fromRecipe = recipeCartItems(recipe, lookup, multiplier)
            mergeItems(fromRecipe + modelItems.filter { m -> fromRecipe.none { it.sku == m.sku } })
        } else modelItems
        var text = sanitize(reply.answer)
        if (recipe != null && text.isBlank()) text = "Aquí tienes la receta verificada de **${recipe.name}**."
        reply.question?.let { q -> text = if (text.isBlank()) sanitize(q) else text + "\n\n" + sanitize(q) }
        val total = totalOf(items, lookup)
        // La compra usa la receta base × lotes enteros; la tarjeta muestra las cantidades para esas personas
        val shown = people?.let { p -> recipe?.scaled(p) } ?: recipe
        return GroundedReply(text, items, shown, reply.suggestion, total, budget?.let { b -> (total - b).takeIf { total > b } }, multiplier)
    }

    fun recipeCartItems(recipe: Recipe, lookup: (String) -> Product?, multiplier: Int = 1): List<GroundedItem> =
        mergeItems(recipe.ingredients.filter { !it.pantry && !it.optional }.mapNotNull { ing ->
            val sku = ing.skus.firstOrNull { lookup(it) != null } ?: return@mapNotNull null
            GroundedItem(sku, unitsFor(ing, multiplier), ing.name)
        })

    fun recipe(id: String?): Recipe? = id?.let { i -> recipes.firstOrNull { it.id == i } }

    fun similarRecipes(query: String, max: Int = 3): List<Recipe> {
        val words = BravIaText.keywords(BravIaText.normalize(query))
        if (words.isEmpty()) return emptyList()
        return recipes.map { r ->
            val hay = BravIaText.normalize(r.name + " " + r.aliases.joinToString(" ") + " " + r.ingredients.joinToString(" ") { it.name })
            r to words.count { BravIaText.stem(it) in hay }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(max).map { it.first }
    }

    private fun aliasMatches(alias: String, n: String): Boolean = rx("(^|\\W)" + Regex.escape(alias) + "(\\W|$)").containsMatchIn(n)

    /** Busca la receta por nombre o alias (prefiere el alias más largo). "Necesito arroz" es compra, no receta. */
    fun matchRecipe(query: String): Recipe? {
        val n = BravIaText.normalize(query)
        if (n.isEmpty()) return null
        val best = recipes.flatMap { r -> r.aliases.map { r to it } }.filter { aliasMatches(it.second, n) }.maxByOrNull { it.second.length } ?: return null
        if (best.second in ingredientLikeAliases && !cookingIntent.containsMatchIn(n)) return null
        return best.first
    }

    // 7. Respuesta local (sin conexión o sin clave)

    fun localReply(query: String, storeProducts: List<Product>, lookup: (String) -> Product?, storePrefix: String, budget: Int?, hasImage: Boolean): GroundedReply {
        val n = BravIaText.normalize(query)
        if (storePrefix == "BRV") matchRecipe(query)?.let { recipe ->
            return ground(
                RawAiReply("Aquí tienes la receta verificada de **${recipe.name}**.", emptyList(), recipe.id, null),
                lookup, storePrefix, recipe, budget, peopleFromQuery(query),
            )
        }
        val fact = if (hasImage) OFFLINE_IMAGE else factTopics.firstOrNull { (words, _) -> words.any { it in n } }?.second
        if (fact != null) return GroundedReply(fact, emptyList(), null, null, 0, null)

        val keywords = BravIaText.searchWords(n)
        val matches = if (keywords.isEmpty()) emptyList() else selectCandidates(query, storeProducts, null, limit = 6).filter { p ->
            val h = " " + BravIaText.normalize(p.name + " " + p.category)
            keywords.any { " " + BravIaText.stem(it) in h }
        }
        val similar = if (storePrefix == "BRV") similarRecipes(query) else emptyList()
        val q = query.trim().take(60)
        val text = buildString {
            if (cookingIntent.containsMatchIn(n) && storePrefix == "BRV") append("Esa receta no está en mi recetario verificado, así que no te doy medidas ni pasos inventados. ")
            append(if (matches.isEmpty()) "No encontré productos que coincidan con «$q». Prueba con otro nombre o revisa el catálogo." else "Esto encontré en el catálogo para «$q».")
            if (similar.isNotEmpty()) append("\n\nRecetas verificadas que te pueden servir: ").append(similar.joinToString(", ") { "**${it.name}**" }).append(".")
        }
        val items = matches.map { GroundedItem(it.sku, 1) }
        val total = totalOf(items, lookup)
        return GroundedReply(text, items, null, null, total, budget?.let { b -> (total - b).takeIf { total > b } })
    }
}
