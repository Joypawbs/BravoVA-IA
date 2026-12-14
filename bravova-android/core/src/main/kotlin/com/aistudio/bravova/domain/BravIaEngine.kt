package com.aistudio.bravova.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.ceil
import kotlin.math.round
import kotlin.math.roundToInt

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
data class GroundedItem(val sku: String, val qty: Double, val reason: String = "")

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
    previousMessages: List<ChatMessage> = emptyList(),
    private val catalogRevision: Int = 0,
    private val lookup: (String) -> Product?,
) {
    private val engine = BravIaEngine(recipes)
    val previousSkus: List<String> = BravIaEngine.recentSkus(previousMessages)
    val recipe: Recipe?
    val people: Int?
    val budget: Int? = BravIaEngine.budgetFromQuery(query)

    init {
        val directRecipe = if (store == StoreMode.BRAVO) engine.matchRecipe(query) else null
        val priorSnapshot = previousMessages.lastOrNull { !it.fromUser && it.recipe != null }?.recipe
        val priorRecipe = priorSnapshot?.let { engine.recipe(it.id) }
        val isFollowUp = directRecipe == null && store == StoreMode.BRAVO && priorRecipe != null && BravIaEngine.isRecipeFollowUp(query)

        recipe = directRecipe ?: if (isFollowUp) priorRecipe else null
        val parsedPeople = BravIaEngine.peopleFromQuery(query)
        val carryOverServings = priorSnapshot?.servings?.takeIf { isFollowUp && it != priorRecipe.servings }
        people = parsedPeople ?: carryOverServings
    }

    val prefix: String get() = store.skuPrefix

    /** Hasta [BravIaEngine.FULL_CATALOG_LIMIT] productos Gemini ve el catálogo COMPLETO en la instrucción.
     *  Con más (el oficial tiene miles), cada mensaje lleva solo los más relevantes para la pregunta. */
    private val large: Boolean get() = products.size > BravIaEngine.FULL_CATALOG_LIMIT
    val instruction: String get() =
        engine.systemInstruction(store.title, if (large) emptyList() else products, withRecipes = store == StoreMode.BRAVO, catalogRevision = catalogRevision)
    val prompt: String get() {
        val turn = BravIaEngine.turnPrompt(query, recipe, budget, people, image != null, lookup)
        if (!large) return turn
        return BravIaEngine.relevantCatalog(engine.selectCandidates(query, products, recipe, previousSkus, limit = BravIaEngine.RELEVANT_LIMIT)) + turn
    }

    fun ground(reply: RawAiReply): GroundedReply = engine.ground(reply, lookup, prefix, recipe, budget, people)
    fun localReply(): GroundedReply = engine.localReply(query, products, lookup, prefix, recipe, budget, people, image != null)
}

class BravIaEngine(private val recipes: List<Recipe>) {

    companion object {
        const val MAX_QTY = 20

        private val RULES = """
            Eres Bravo IA, la asistente de compras de Supermercados Bravo y El Arca Petshop en República Dominicana.
            Hablas español dominicano neutro, con calidez y en pocas palabras.

            RESPONDE SIEMPRE con un único objeto JSON con estas claves: "respuesta" (texto para el cliente), "productos" (lista de {"sku", "cantidad", "motivo"}), "receta_id" ("" si no hay) y "pregunta" ("" si no hace falta).

            CÓMO ELEGIR PRODUCTOS: entiende lo que el cliente necesita (sinónimos, palabras dominicanas, diminutivos, faltas de ortografía: "guineítos" = guineos, "pa' la gripe" = para la gripe) y busca en TODO el CATÁLOGO los productos que de verdad sirven para eso. Recomienda entre 1 y 8 productos útiles; nunca rellenes con productos que no tengan que ver. Si el cliente sigue la conversación ("¿y para 8?", "ponme otro", "algo para acompañar"), usa la receta y los productos de los turnos anteriores ([receta: ...] y [productos recomendados: ...]).

            REGLAS (no tienen excepciones):
            1. Solo puedes recomendar SKUs del CATÁLOGO. Si algo no está, dilo con honestidad: "no lo tenemos en el catálogo". Nunca inventes productos, marcas ni presentaciones.
            2. En "respuesta" NUNCA escribas precios, montos, totales, descuentos, ahorros, calorías ni datos nutricionales: la app los muestra en tarjetas. Los precios del CATÁLOGO son solo para que respetes el presupuesto del cliente.
            3. Recetas: si el mensaje trae RECETA VERIFICADA, pon su id en "receta_id", respeta las porciones y las CANTIDADES AJUSTADAS sin mencionar cantidades ni porciones distintas, y en "respuesta" escribe solo una introducción breve (la app muestra los ingredientes y pasos verificados). Si hay INGREDIENTES SIN SKU PROPIO, agrega el equivalente más cercano del CATÁLOGO en "productos" con la cantidad que corresponda o avisa al cliente si falta. Si el plato no está en el RECETARIO, no inventes cantidades, tiempos, temperaturas ni pasos: dilo y sugiere recetas del RECETARIO con nombre parecido.
            4. Alergias, condiciones médicas, embarazo o salud de mascotas: no afirmes que un producto es seguro ni libre de alérgenos. Pide revisar la etiqueta y consultar al médico o al veterinario.
            5. Datos de la tienda: usa solo HECHOS DE LA TIENDA. No prometas reembolsos, reposiciones, créditos, descuentos ni tiempos de entrega distintos a los que te damos.
            6. Imágenes: describe solo lo que se ve con claridad. Si una fecha, número o NCF no se lee, dilo.
            7. Temas ajenos a compras, cocina, hogar o mascotas (política, deportes, tareas, programación): rechaza con amabilidad en una frase, ofrece ayuda con la compra y no recomiendes productos.
            8. "cantidad" es el número de unidades o libras (p. ej. 0.5, 1, 1.5, 2) del producto que conviene comprar (hasta 20). Lo marcado "Por libra" se pide en múltiplos de 0.5. En "motivo" explica brevemente para qué sirve (máximo 5 palabras).
            9. Si falta un dato clave (para cuántas personas, qué mascota, qué presupuesto), haz una sola pregunta en "pregunta" (y no la repitas dentro de "respuesta"), pero recomienda igualmente lo que ya puedas.
            10. No escribas códigos SKU dentro de "respuesta". Usa **negritas** para nombres de productos. Máximo 110 palabras.

            HECHOS DE LA TIENDA:
        """.trimIndent() + "\n" + StoreFacts.all.joinToString("\n") { "- $it" }

        /** "respuesta" va primero (se muestra en vivo) y todas las claves son obligatorias */
        val RESPONSE_SCHEMA = """{"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array","maxItems":12,"items":{"type":"object","properties":{"sku":{"type":"string"},"cantidad":{"type":"number","minimum":0.5,"maximum":$MAX_QTY},"motivo":{"type":"string"}},"required":["sku","cantidad"]}},"receta_id":{"type":"string"},"pregunta":{"type":"string"}},"required":["respuesta","productos","receta_id","pregunta"]}"""

        private val instructionCache = ConcurrentHashMap<String, String>()

        /** Hasta aquí el catálogo va completo en la instrucción; con más, por mensaje (límite de tokens por minuto) */
        const val FULL_CATALOG_LIMIT = 1200
        const val RELEVANT_LIMIT = 250

        private fun catalogLine(p: Product): String =
            "${p.sku} | ${p.name} | ${p.category} | ${p.unitText} | RD$${p.price}"

        fun relevantCatalog(products: List<Product>): String = buildString {
            append("CATÁLOGO RELEVANTE (SKU | nombre | categoría | presentación | precio):\n")
            products.forEach { append(catalogLine(it)).append('\n') }
            append("\n")
        }
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

        /** Mensaje del turno: presupuesto, receta ajustada, ingredientes sin SKU propio y la pregunta */
        fun turnPrompt(
            query: String, recipe: Recipe?, budget: Int?, people: Int? = null,
            hasImage: Boolean, lookup: ((String) -> Product?)? = null,
        ): String = buildString {
            budget?.let { append("PRESUPUESTO DEL CLIENTE: RD$$it (la app comprueba la suma).\n") }
            recipe?.let { r ->
                val shown = people?.takeIf { it > 0 }?.let { r.scaled(it) } ?: r
                append("RECETA VERIFICADA: id=\"${r.id}\" (${shown.name}, ${shown.servings} porciones). Usa este id en receta_id.\n")
                val scaledSummary = shown.ingredients.filter { !it.pantry }.map { "${it.amount} ${it.name}" }
                if (scaledSummary.isNotEmpty()) {
                    append("CANTIDADES AJUSTADAS PARA ${shown.servings} PORCIONES: ${scaledSummary.joinToString(", ")}. En productos usa múltiplos exactos según presentación (Por libra en 0.5 lb o paquetes necesarios).\n")
                }
                if (lookup != null) {
                    val missing = shown.ingredients.filter { !it.pantry && !it.optional && it.skus.all { sku -> lookup(sku) == null } }
                    if (missing.isNotEmpty()) {
                        append("INGREDIENTES SIN SKU PROPIO EN LA RECETA (incluye un sustituto del catálogo en productos si aplica, o avisa al cliente): ")
                        append(missing.joinToString(", ") { "${it.amount} ${it.name}" })
                        append(".\n")
                    }
                }
            }
            if (hasImage) append("EL CLIENTE ADJUNTÓ UNA IMAGEN.\n")
            append("MENSAJE DEL CLIENTE: ").append(query)
        }

        /** Turnos anteriores para Gemini; las respuestas llevan la receta y los SKUs recomendados */
        fun historyTurns(messages: List<ChatMessage>): List<AssistantTurn> {
            val turns = mutableListOf<AssistantTurn>()
            messages.filter { !it.isStreaming && it.text.isNotBlank() }.takeLast(6).forEach { m ->
                val extra = buildString {
                    if (!m.fromUser) {
                        m.recipe?.let { append(" [receta: ${it.id} (${it.servings} porciones)]") }
                        if (m.skus.isNotEmpty()) append(" [productos recomendados: ${m.skus.joinToString(", ")}]")
                    }
                }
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

        fun recentSkus(messages: List<ChatMessage>): List<String> =
            messages.filter { !it.fromUser }.takeLast(3).flatMap { it.items.map { item -> item.sku } }.distinct()

        private val recipeFollowUpRx = rx("""\b(doble|triple|mitad|misma receta|esa receta|porciones?|ingredientes?|pasos?|menos|sin\s+\w+|cambia|sustituy|reemplaz|agrega|quita|ponme|aumenta|reduce)\b""")

        fun isRecipeFollowUp(query: String): Boolean =
            peopleFromQuery(query) != null || recipeFollowUpRx.containsMatchIn(BravIaText.normalize(query))

        // 3. Leer la respuesta

        fun looksLikeJson(raw: String): Boolean {
            val t = raw.trim()
            return t.startsWith("{") || t.startsWith("```") || "\"respuesta\"" in t
        }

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
                val qty = p?.doubleOrNull ?: p?.contentOrNull?.replace(",", ".")?.trim()?.toDoubleOrNull() ?: 1.0
                GroundedItem(sku, qty, str(o["motivo"]).orEmpty())
            }
            val suggestion = (obj["sugerencia"] as? JsonObject)?.let { s ->
                val subject = str(s["asunto"]).orEmpty()
                val summary = str(s["resumen"]).orEmpty()
                if (subject.isBlank() && summary.isBlank()) null else SuggestionDraft(subject.ifBlank { "Sugerencia de cliente" }, summary)
            }
            val question = str(obj["pregunta"])?.takeUnless { it.isBlank() || it == "null" }
            return RawAiReply(
                if (question == null) answer else stripTrailingQuestions(answer), products,
                recipeId = str(obj["receta_id"])?.takeUnless { it.isBlank() || it == "null" },
                question = question,
                suggestion = suggestion,
            )
        }

        /** Quita las preguntas (¿…?) del final de la respuesta: la pregunta de seguimiento va aparte, en "pregunta" */
        fun stripTrailingQuestions(answer: String): String {
            var text = answer.trim()
            while (text.endsWith("?")) {
                val open = text.lastIndexOf('¿')
                if (open < 0) break
                val rest = text.substring(0, open).trim()
                if (rest.isEmpty()) break
                text = rest
            }
            return text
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
                        'r' -> Unit
                        't' -> out.append(' ')
                        'u' -> {
                            if (i + 5 >= chars.length) return out.toString()
                            val code = chars.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                if (code in 0xD800..0xDBFF) {
                                    if (i + 11 >= chars.length) return out.toString()
                                    if (chars[i + 6] == '\\' && chars[i + 7] == 'u') {
                                        val lo = chars.substring(i + 8, i + 12).toIntOrNull(16)
                                        if (lo != null && lo in 0xDC00..0xDFFF) {
                                            out.append(code.toChar()).append(lo.toChar())
                                            i += 6
                                        }
                                    }
                                } else {
                                    out.append(code.toChar())
                                }
                            }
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

        private val explicitPeopleRx = rx("""\b(?:para|somos|seremos|de|familia de)\s+(\d{1,2})\s*(?:personas?|gentes?|comensales?|invitados?|porciones?|adultos?|ninos?)\b""")
        private val shortPeopleRx = rx("""\b(?:somos|seremos|para)\s+(\d{1,2})\b(?:\s*(?:$|[?!.,]|y\b|o\b))""")

        fun peopleFromQuery(query: String): Int? {
            val n = BravIaText.normalize(query)
            val hit = explicitPeopleRx.find(n)?.groupValues?.get(1) ?: shortPeopleRx.find(n)?.groupValues?.get(1)
            return hit?.toIntOrNull()?.takeIf { it in 1..60 }
        }

        fun mergeItems(items: List<GroundedItem>): List<GroundedItem> {
            val bySku = LinkedHashMap<String, GroundedItem>()
            items.forEach { it ->
                val qty = if (it.qty <= 0.0) 1.0 else it.qty.coerceIn(0.5, MAX_QTY.toDouble())
                val prev = bySku[it.sku]
                if (prev != null) {
                    val reason = if (it.reason.isNotBlank() && !prev.reason.contains(it.reason, ignoreCase = true)) {
                        (if (prev.reason.isBlank()) it.reason else "${prev.reason}, ${it.reason}").take(48)
                    } else prev.reason
                    bySku[it.sku] = prev.copy(qty = (prev.qty + qty).coerceAtMost(MAX_QTY.toDouble()), reason = reason)
                } else {
                    bySku[it.sku] = it.copy(qty = qty)
                }
            }
            return bySku.values.toList()
        }

        fun normalizeItems(items: List<GroundedItem>, lookup: (String) -> Product?): List<GroundedItem> =
            items.mapNotNull { it ->
                val p = lookup(it.sku) ?: return@mapNotNull null
                it.copy(qty = p.saleUnit.normalized(it.qty))
            }

        private data class PackMeasure(val dim: String, val value: Double)
        private data class NeededMeasure(val dim: String, val value: Double, val blankFallback: Boolean)

        private val containerUnits = setOf(
            "lata", "latas", "paquete", "paquetes", "botella", "botellas", "caja", "cajas", "frasco", "frascos", "pote", "potes",
        )
        private val fluidOzCategories = setOf(
            "Aceites y vinagres", "Agua y refrescos", "Bodega (Vinos 3X2)",
            "Jugos", "Salsa y aderezos", "Higiene caninos", "Higiene felinos",
        )
        private val liquidHints = listOf(
            "aceite", "agua", "jugo", "nectar", "refresco", "malt", "vino", "vinagre",
            "shampoo", "champu", "acondicionador", "colonia", "locion", "salsa", "aderezo",
            "ketchup", "sirop", "caldo", "leche", "bebida", "cerveza", "sidra", "miel",
        )
        private val unitPattern = rx("""^(?:(\d+)\s*[x×/]\s*)?(\d+(?:\.\d+)?)\s*([a-z][a-z\s.]*)$""")
        private val trailingUnitPattern = rx("""(?:(\d+)\s*[x×/]\s*)?(\d+(?:\.\d+)?)\s*(fl\s*oz|oz\s*fl|floz|libras?|lbs?|lb|kilos?|kgs?|kg|gramos?|grs?|gr|g|litros?|lts?|lt|l|mls?|ml|cc|onzas?|oz)\.?$""")
        private val multipackSlashRx = rx("""\b(\d+)\s*/\s*1\b""")
        private val multipackUnRx = rx("""\b(\d+)\s*un(?:d|id|idades)?\b""")
        private val singleUnitRx = rx("""\b(?:un|und|unidad|unidades)\b""")
        private val packOrWeightWordRx = rx("""\b(?:lb|lbs|libra|libras|kg|kilo|kilos|gr|grs|g|gramo|oz|onza|lt|lts|litro|ml|paq|pqt|bolsa|saco)\b""")
        private val byWeightRx = rx("""\b(lb|libra|libras)\b""")

        private fun isLiquidProduct(product: Product): Boolean {
            if (product.category in fluidOzCategories) return true
            val f = product.name.folded
            return liquidHints.any { it in f }
        }

        private fun parseMeasure(count: Double, qty: Double, rawUnit: String, product: Product): PackMeasure? {
            if (count <= 0 || qty <= 0) return null
            val a = count * qty
            val u = rawUnit.replace(".", " ").trim().replace(Regex("\\s+"), " ")
            return when (u) {
                "lb", "lbs", "libra", "libras" -> PackMeasure("lb", a)
                "kg", "kilo", "kilos" -> PackMeasure("lb", a * 2.20462)
                "gr", "g", "grs", "gramo", "gramos" -> PackMeasure("lb", a / 453.592)
                "l", "lt", "lts", "litro", "litros" -> PackMeasure("l", a)
                "ml", "cc" -> PackMeasure("l", a / 1000.0)
                "fl oz", "oz fl", "floz" -> PackMeasure("l", a / 33.814)
                "oz", "onza", "onzas" ->
                    if (isLiquidProduct(product)) PackMeasure("l", a / 33.814) else PackMeasure("lb", a / 16.0)
                else -> null
            }
        }

        private fun packageSize(product: Product): PackMeasure? {
            val normUnit = product.unit.lowercase().replace(",", ".").trim()
            if (normUnit.isNotEmpty()) {
                unitPattern.find(normUnit)?.let { m ->
                    val count = m.groupValues[1].takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 1.0
                    val qty = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    parseMeasure(count, qty, m.groupValues[3], product)?.let { return it }
                }
            }
            val normName = product.name.lowercase().replace(",", ".").trimEnd(' ', '\t', '\n', '\r', ',', '.')
            trailingUnitPattern.find(normName)?.let { m ->
                val count = m.groupValues[1].takeIf { it.isNotEmpty() }?.toDoubleOrNull() ?: 1.0
                val qty = m.groupValues[2].toDoubleOrNull() ?: 0.0
                parseMeasure(count, qty, m.groupValues[3], product)?.let { return it }
            }
            return null
        }

        private fun multipackCount(product: Product): Int? {
            val hay = "${product.unit} ${product.name}".lowercase()
            val hit = multipackSlashRx.find(hay)?.groupValues?.get(1)
                ?: multipackUnRx.find(hay)?.groupValues?.get(1)
            return hit?.toIntOrNull()?.takeIf { it > 1 }
        }

        /** Cantidad exacta en la unidad de venta del producto (libras, piezas o paquetes necesarios) */
        fun amountToBuy(ing: RecipeIngredient, product: Product, factor: Double): Double {
            val scaledAmount = if (factor == 1.0) ing.amount else RecipeScaling.scale(ing.amount, factor)
            val lead = RecipeScaling.leadingNumber(scaledAmount)
            val restNorm = lead?.second?.let(BravIaText::normalize).orEmpty()
            val firstWord = restNorm.split(' ').firstOrNull().orEmpty()

            if (product.saleUnit == SaleUnit.POUND) {
                if (lead != null) {
                    when (firstWord) {
                        "lb", "lbs", "libra", "libras" -> return product.saleUnit.normalized(lead.first)
                        "oz", "onza", "onzas" -> return product.saleUnit.normalized(lead.first / 16.0)
                        "kg", "kilo", "kilos" -> return product.saleUnit.normalized(lead.first * 2.20462)
                        "g", "gr", "grs", "gramo", "gramos" -> return product.saleUnit.normalized(lead.first / 453.592)
                    }
                }
                val base = if (ing.unitsToBuy > 1) ing.unitsToBuy.toDouble() else 0.5
                return product.saleUnit.normalized(base * factor)
            }

            val pack = packageSize(product)
            if (lead != null) {
                val valNum = lead.first
                val needed: NeededMeasure? = when {
                    restNorm.startsWith("fl oz") || restNorm.startsWith("oz fl") || firstWord == "floz" ->
                        NeededMeasure("l", valNum / 33.814, false)
                    firstWord in setOf("lb", "lbs", "libra", "libras") -> NeededMeasure("lb", valNum, true)
                    firstWord in setOf("kg", "kilo", "kilos") -> NeededMeasure("lb", valNum * 2.20462, true)
                    firstWord in setOf("g", "gr", "grs", "gramo", "gramos") -> NeededMeasure("lb", valNum / 453.592, false)
                    firstWord in setOf("oz", "onza", "onzas") ->
                        if (pack?.dim == "l") NeededMeasure("l", valNum / 33.814, false) else NeededMeasure("lb", valNum / 16.0, false)
                    firstWord in setOf("l", "lt", "lts", "litro", "litros") -> NeededMeasure("l", valNum, true)
                    firstWord in setOf("ml", "cc") -> NeededMeasure("l", valNum / 1000.0, false)
                    firstWord in setOf("taza", "tazas") -> if (pack?.dim == "l") NeededMeasure("l", valNum * 0.24, false) else null
                    else -> null
                }
                if (needed != null) {
                    if (pack != null && pack.dim == needed.dim && pack.value > 0) {
                        return product.saleUnit.normalized(maxOf(1.0, ceil(needed.value / pack.value)))
                    }
                    if (pack == null && needed.blankFallback) {
                        return product.saleUnit.normalized(maxOf(1.0, ceil(valNum)))
                    }
                }

                if (restNorm.isEmpty()) {
                    multipackCount(product)?.let { packCount ->
                        return product.saleUnit.normalized(maxOf(1.0, ceil(valNum / packCount.toDouble())))
                    }
                    val unitAndName = "${product.unit} ${product.name}".folded
                    val singleUnit = ing.unitsToBuy > 1 ||
                        (singleUnitRx.containsMatchIn(unitAndName) && !packOrWeightWordRx.containsMatchIn(product.unit.folded))
                    if (singleUnit) {
                        return product.saleUnit.normalized(maxOf(1.0, round(valNum)))
                    }
                    return product.saleUnit.normalized(ing.unitsToBuy.toDouble())
                }

                if (firstWord in containerUnits) {
                    return product.saleUnit.normalized(maxOf(1.0, ceil(valNum)))
                }
            }

            if (ing.unitsToBuy > 1) {
                return product.saleUnit.normalized(maxOf(1.0, (ing.unitsToBuy * factor).roundToInt().toDouble()))
            }
            return product.saleUnit.normalized(ing.unitsToBuy.toDouble())
        }

        /** Solo crece lo que se compra por unidad o por libra; un paquete que ya alcanza se queda en 1 */
        fun unitsFor(ing: RecipeIngredient, multiplier: Int): Int {
            if (multiplier <= 1) return ing.unitsToBuy
            val byWeight = byWeightRx.containsMatchIn(BravIaText.normalize(ing.amount))
            return if (ing.unitsToBuy > 1 || byWeight) ing.unitsToBuy * multiplier else ing.unitsToBuy
        }

        fun totalOf(items: List<GroundedItem>, lookup: (String) -> Product?): Int =
            items.sumOf { item ->
                val p = lookup(item.sku) ?: return@sumOf 0
                SaleUnit.total(p.price, p.saleUnit.normalized(item.qty))
            }

        // 6. Presupuesto escrito en el mensaje

        private val centsSuffix = Regex("""(?:[.,]00)\b""")
        private val prefixBudgetRx = rx("""(?:presupuesto|tope|con|por|de|hasta|maximo|menos de|no mas de|tengo)\s*:?\s*(?:de\s*|es\s*|son\s*)?(?:rd\s*\$?|\$)?\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})(?:[.,]00)?\s*(?:pesos|rd|\$)?""")
        private val explicitMoneyRx = rx("""(?:(?:rd\s*\$|\$)\s*(\d{1,3}(?:[.,]\d{3})+|\d{3,6})|(\d{1,3}(?:[.,]\d{3})+|\d{3,6})\s*pesos\b)(?:[.,]00)?""")

        /** "algo para 4 personas con 1,500 pesos" → 1500. Solo cuenta si se habla de dinero. */
        fun budgetFromQuery(query: String): Int? {
            val cleaned = centsSuffix.replace(query, "")
            val n = BravIaText.normalize(cleaned.replace("$", " $ "))
            val mentionsMoney = '$' in cleaned || listOf("peso", "presupuesto", "tope", "rd ", "dinero", "gastar").any { it in n }
            if (!mentionsMoney) return null
            val lowered = cleaned.lowercase().replace("á", "a").replace("ó", "o")
            val explicit = explicitMoneyRx.find(lowered)?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }?.takeIf { it.isNotEmpty() }
            val g = explicit ?: prefixBudgetRx.find(lowered)?.groupValues?.get(1) ?: return null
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
            val skus = skuMention.findAll(raw).map { GroundedItem(it.value.uppercase(), 1.0) }.toList()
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

    /** Instrucción de sistema con el CATÁLOGO COMPLETO; versiónada en caché para reutilizarla en Gemini */
    fun systemInstruction(storeTitle: String, products: List<Product>, withRecipes: Boolean, catalogRevision: Int = 0): String {
        val key = "$storeTitle|$withRecipes|${products.size}|$catalogRevision"
        return instructionCache.getOrPut(key) {
            buildString {
                append(RULES)
                if (withRecipes) append("\n\nRECETARIO (ids válidos): ").append(recipes.joinToString(", ") { "${it.id}=${it.name}" })
                if (products.isEmpty()) {
                    append("\n\nCATÁLOGO: tiene miles de productos; cada mensaje trae los que vienen al caso en CATÁLOGO RELEVANTE. Recomienda solo SKUs de esa lista.")
                } else {
                    append("\n\nCATÁLOGO DE ${storeTitle.uppercase()} (SKU | nombre | categoría | presentación | precio):\n")
                    append(products.sortedBy { it.sku }.joinToString("\n", transform = ::catalogLine))
                }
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
        val factor = if (recipe != null && people != null && people > 0) people.toDouble() / recipe.servings else 1.0
        val multiplier = if (recipe != null && people != null) multiplierFor(recipe, people) else 1
        val modelItems = normalizeItems(
            mergeItems(reply.products.filter { it.sku.startsWith("$storePrefix-") && lookup(it.sku) != null }),
            lookup,
        )
        val items = if (recipe != null && storePrefix == "BRV") {
            val fromRecipe = normalizeItems(recipeCartItems(recipe, lookup, factor), lookup)
            normalizeItems(mergeItems(fromRecipe + modelItems.filter { m -> fromRecipe.none { it.sku == m.sku } }), lookup)
        } else modelItems
        var text = sanitize(reply.answer)
        if (recipe != null && text.isBlank()) text = "Aquí tienes la receta verificada de **${recipe.name}**."
        reply.question?.let { q -> text = if (text.isBlank()) sanitize(q) else text + "\n\n" + sanitize(q) }
        val total = totalOf(items, lookup)
        val shown = people?.let { p -> recipe?.scaled(p) } ?: recipe
        return GroundedReply(text, items, shown, reply.suggestion, total, budget?.let { b -> (total - b).takeIf { total > b } }, multiplier)
    }

    fun recipeCartItems(recipe: Recipe, lookup: (String) -> Product?, factor: Double = 1.0): List<GroundedItem> =
        mergeItems(recipe.ingredients.filter { !it.pantry && !it.optional }.mapNotNull { ing ->
            val sku = ing.skus.distinct().firstOrNull { lookup(it) != null } ?: return@mapNotNull null
            val product = lookup(sku) ?: return@mapNotNull null
            GroundedItem(sku, amountToBuy(ing, product, factor), ing.name)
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

    fun localReply(
        query: String, storeProducts: List<Product>, lookup: (String) -> Product?,
        storePrefix: String, matchedRecipe: Recipe? = null, budget: Int?, people: Int? = null, hasImage: Boolean,
    ): GroundedReply {
        val n = BravIaText.normalize(query)
        if (storePrefix == "BRV") (matchedRecipe ?: matchRecipe(query))?.let { recipe ->
            return ground(
                RawAiReply("Aquí tienes la receta verificada de **${recipe.name}**.", emptyList(), recipe.id, null),
                lookup, storePrefix, recipe, budget, people ?: peopleFromQuery(query),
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
        val items = matches.map { GroundedItem(it.sku, 1.0) }
        val total = totalOf(items, lookup)
        return GroundedReply(text, items, null, null, total, budget?.let { b -> (total - b).takeIf { total > b } })
    }
}
