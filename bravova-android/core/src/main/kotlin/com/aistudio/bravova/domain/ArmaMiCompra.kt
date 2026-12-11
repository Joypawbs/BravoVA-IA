package com.aistudio.bravova.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/*
 * «Arma mi compra»: de una frase o de la foto de una lista escrita a mano a un carrito completo
 * que respeta el presupuesto. Igual que en Domain/ArmaMiCompra.swift (iOS).
 *
 * 1. Con foto, Gemini solo TRANSCRIBE la lista (texto y cantidad por línea), sin elegir productos.
 * 2. Por cada línea se buscan en el catálogo sus productos candidatos (el mismo buscador de Bravo IA),
 *    y Gemini elige un SKU por línea de esa lista. Nunca ve el catálogo entero ni pone precios.
 * 3. La app ancla cada SKU al catálogo, suma con sus precios y, si se pasa del presupuesto, ajusta:
 *    primero baja cantidades y luego quita lo menos esencial, y lo dice en la respuesta.
 */

/** Una línea de la lista del cliente: "2 lb de arroz" → texto "arroz", cantidad "2 lb" */
data class ListLine(val text: String, val qty: String = "")

/** Lo que se le pide a Bravo IA al armar la compra */
data class CartPlan(val lines: List<ListLine>, val budget: Int?, val people: Int?)

/** Lo que devuelve Gemini al armar la compra (antes de anclar) */
data class RawCartReply(val answer: String, val products: List<GroundedItem>, val notFound: List<String>)

/** Resultado de ajustar un carrito al presupuesto */
data class BudgetFit(val items: List<GroundedItem>, val removed: List<GroundedItem> = emptyList(), val reducedQty: Boolean = false)

object ArmaMiCompra {
    const val MAX_ITEMS = 30
    const val CANDIDATES_PER_LINE = 8
    const val MAX_LINES = 40

    private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val money = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    private fun rd(v: Int) = "RD$" + money.format(v)

    // ¿Es una petición de armar la compra?

    private val intentRx = rx("""\b(arma|armame|armar|hazme|haz|prepara|preparame|monta|montame)\b.{0,25}\b(compra|carrito|lista|despensa)\b""")

    /** "Arma mi compra…", "hazme la compra de la semana" o una foto con "mi lista" */
    fun isCartRequest(query: String, hasImage: Boolean): Boolean {
        val n = BravIaText.normalize(query)
        if (intentRx.containsMatchIn(n)) return true
        return hasImage && rx("""\b(lista|compra)\b""").containsMatchIn(n)
    }

    // 1. Leer la lista

    val TRANSCRIBE_INSTRUCTION = """
        Lees fotos de listas de compras de supermercado o de tienda de mascotas, muchas veces escritas a mano en español dominicano.
        Transcribe cada artículo tal como está escrito, uno por elemento, corrigiendo solo la ortografía evidente ("aseite" = aceite). Si una línea trae cantidad o peso ("2 lb", "3", "1 paquete"), ponla en "cantidad" y deja en "texto" solo el artículo.
        No inventes artículos ni completes la lista. Si una línea no se lee, no la pongas. Si la foto no es una lista de compras, devuelve "articulos" vacío.
        RESPONDE solo con JSON: {"articulos":[{"texto":"…","cantidad":"…"}]}.
    """.trimIndent()

    val TRANSCRIBE_SCHEMA =
        """{"type":"object","properties":{"articulos":{"type":"array","maxItems":$MAX_LINES,"items":{"type":"object","properties":{"texto":{"type":"string"},"cantidad":{"type":"string"}},"required":["texto","cantidad"]}}},"required":["articulos"]}"""

    const val TRANSCRIBE_PROMPT = "Transcribe la lista de compras de esta foto."

    private fun str(v: Any?): String? = (v as? JsonPrimitive)?.contentOrNull

    private fun jsonObject(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    /** Lee el JSON de la transcripción; descarta líneas vacías o repetidas */
    fun parseTranscription(raw: String): List<ListLine> {
        val arr = jsonObject(raw)?.get("articulos") as? JsonArray ?: return emptyList()
        val seen = mutableSetOf<String>()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val text = str(o["texto"])?.trim() ?: return@mapNotNull null
            val qty = str(o["cantidad"])?.trim().orEmpty()
            if (text.length < 2 || !seen.add(BravIaText.normalize(text))) null else ListLine(text.take(60), qty.take(20))
        }.take(MAX_LINES)
    }

    private val leadingQtyRx = rx("""^\s*(\d+(?:[.,]\d+)?\s*(?:lb|lbs|libras?|kg|kilos?|paquetes?|paq|unidades?|und|uds?|latas?|botellas?|fundas?|cajas?|docenas?|galon(?:es)?|litros?|potes?|x)?)\s*(?:de\s+)?(.+)$""")
    /** Partes de la frase que hablan del dinero o de las personas, no de un artículo */
    private val nonItemRx = rx("""(peso|presupuesto|\$|persona|gente|\bsemana|quincena|\bmes\b|\barma|\bcompra\b)""")

    /** Una lista escrita ("arroz, 2 lb de pollo, aceite y papel de baño" o una por renglón).
     *  Con menos de dos artículos no es lista: es una frase y Bravo IA arma la compra completa. */
    fun linesFromText(text: String): List<ListLine> {
        val colon = text.indexOf(':')
        val body = if (colon >= 0) text.substring(colon + 1) else text
        val parts = body.replace(Regex("""\s+y\s+""", RegexOption.IGNORE_CASE), ",")
            .split(',', ';', '\n', '•', '·')
            .map { it.trim().trim('-', '*', '.', ' ') }
            .filter { it.isNotEmpty() && !nonItemRx.containsMatchIn(it) && it.split(' ').filter(String::isNotBlank).size <= 6 }
        if (parts.size < 2) return emptyList()
        val seen = mutableSetOf<String>()
        return parts.mapNotNull { part ->
            val m = leadingQtyRx.find(part)
            val line = if (m != null) ListLine(m.groupValues[2].trim(), m.groupValues[1].trim()) else ListLine(part)
            if (line.text.length < 2 || !seen.add(BravIaText.normalize(line.text))) null else line
        }.take(MAX_LINES)
    }

    /** Sin lista, lo básico de la despensa dominicana para buscar candidatos (el modelo decide qué entra) */
    fun staples(prefix: String, query: String): List<ListLine> {
        val n = BravIaText.normalize(query)
        if (prefix == "ARC") {
            val dog = "perr" in n
            val cat = "gat" in n
            val words = mutableListOf<String>()
            if (dog || !cat) words += listOf("alimento perro", "snack perro", "shampoo perro", "juguete perro")
            if (cat || !dog) words += listOf("alimento gato", "arena gato", "snack gato")
            return words.map { ListLine(it) }
        }
        return listOf(
            "arroz", "habichuelas", "aceite", "azucar", "sal", "pasta espagueti", "huevos", "leche", "pan",
            "cafe", "pollo", "salami", "queso", "platano", "salsa tomate", "avena", "papel higienico",
            "jabon", "detergente", "agua",
        ).map { ListLine(it) }
    }

    // 2. Qué productos ve el modelo

    /** Los candidatos de cada línea (sin relleno), más los de la frase, sin repetir y con tope */
    fun candidates(engine: BravIaEngine, lines: List<ListLine>, query: String, storeProducts: List<Product>, limit: Int = BravIaEngine.RELEVANT_LIMIT): List<Product> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Product>()
        fun take(ps: List<Product>) { ps.forEach { if (out.size < limit && seen.add(it.sku)) out += it } }
        lines.forEach { take(engine.selectCandidates(it.text, storeProducts, null, limit = CANDIDATES_PER_LINE, fill = false)) }
        take(engine.selectCandidates(query, storeProducts, null, limit = 40, fill = false))
        return out
    }

    /** Esquema de la respuesta: "respuesta" primero (se ve en vivo), luego el carrito y lo que no hay */
    val RESPONSE_SCHEMA =
        """{"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array","maxItems":$MAX_ITEMS,"items":{"type":"object","properties":{"sku":{"type":"string"},"cantidad":{"type":"integer","minimum":1,"maximum":${BravIaEngine.MAX_QTY}}},"required":["sku","cantidad"]}},"no_encontrados":{"type":"array","items":{"type":"string"}}},"required":["respuesta","productos","no_encontrados"]}"""

    /** Mensaje del turno. La instrucción de sistema es la de siempre (prefijo estable en caché) */
    fun prompt(plan: CartPlan, query: String, candidates: List<Product>, fromList: Boolean): String = buildString {
        append(BravIaEngine.relevantCatalog(candidates))
        append("MODO ARMA MI COMPRA: el cliente quiere un carrito completo listo para pagar. En este modo puedes poner hasta $MAX_ITEMS productos y no hace falta receta.\n")
        if (fromList) {
            append("LISTA DEL CLIENTE (un artículo por línea):\n")
            append(plan.lines.mapIndexed { i, l -> "${i + 1}. ${l.text}" + (if (l.qty.isEmpty()) "" else " (cantidad: ${l.qty})") }.joinToString("\n"))
            append("\n")
            append("Para CADA línea elige el producto del CATÁLOGO RELEVANTE que mejor le corresponde y la cantidad de unidades que pide (si pide libras de algo que se vende por libra, la cantidad son las libras). Si una línea no tiene un producto que de verdad le corresponda, escríbela tal cual en \"no_encontrados\" en vez de poner otra cosa.\n")
        } else {
            append("No hay lista: arma tú una compra completa y equilibrada para lo que pide el cliente (entre 8 y 20 productos del CATÁLOGO RELEVANTE), con cantidades para las personas que indica.\n")
        }
        plan.budget?.let {
            append("PRESUPUESTO DEL CLIENTE: RD$$it. Suma precio × cantidad y no te pases: elige presentaciones económicas y marcas Bravo cuando sirvan. La app comprueba la suma.\n")
        }
        plan.people?.let { append("PERSONAS: $it.\n") }
        append("Ordena \"productos\" de lo más esencial a lo menos esencial. En \"respuesta\" escribe una o dos frases, sin precios.\n")
        append("MENSAJE DEL CLIENTE: ").append(query)
    }

    // 3. Leer, anclar y ajustar

    fun parseReply(raw: String): RawCartReply? {
        val base = BravIaEngine.parseReply(raw) ?: return null
        val notFound = (jsonObject(raw)?.get("no_encontrados") as? JsonArray).orEmpty()
            .mapNotNull { str(it)?.trim() }.filter { it.isNotEmpty() }
        return RawCartReply(base.answer, base.products, notFound)
    }

    /** Ajusta al presupuesto sin inventar nada: 1) baja de a una unidad la línea más cara que tenga
     *  más de una; 2) si aún se pasa, quita desde el final (lo menos esencial). Siempre deja al menos uno. */
    fun fitToBudget(items: List<GroundedItem>, budget: Int?, lookup: (String) -> Product?): BudgetFit {
        if (budget == null) return BudgetFit(items)
        val list = items.toMutableList()
        val removed = mutableListOf<GroundedItem>()
        var reduced = false
        fun price(it: GroundedItem) = lookup(it.sku)?.price ?: 0
        fun total() = BravIaEngine.totalOf(list, lookup)
        while (total() > budget) {
            val i = list.indices.filter { list[it].qty > 1 }.maxByOrNull { price(list[it]) * list[it].qty } ?: break
            list[i] = list[i].copy(qty = list[i].qty - 1)
            reduced = true
        }
        while (total() > budget && list.size > 1) removed.add(0, list.removeAt(list.lastIndex))
        return BudgetFit(list, removed, reduced)
    }

    /** Respuesta final, lista para mostrar: solo SKUs del catálogo de la tienda, sumados por la app */
    fun ground(reply: RawCartReply, plan: CartPlan, lookup: (String) -> Product?, storePrefix: String): GroundedReply {
        val valid = BravIaEngine.mergeItems(reply.products.filter { it.sku.startsWith("$storePrefix-") && lookup(it.sku) != null })
        val fit = fitToBudget(valid.take(MAX_ITEMS), plan.budget, lookup)
        var text = BravIaEngine.sanitize(reply.answer)
        if (text.isBlank()) {
            text = if (fit.items.isEmpty()) "No encontré en el catálogo productos para tu lista." else "Aquí tienes tu compra armada."
        }
        text += notes(fit, reply.notFound, plan.budget, lookup)
        val total = BravIaEngine.totalOf(fit.items, lookup)
        return GroundedReply(
            text, fit.items, recipe = null, suggestion = null, total = total,
            budgetExceededBy = plan.budget?.let { b -> if (total > b) total - b else null },
        )
    }

    /** Lo que la app añade al texto (después de limpiarlo): lo que no hay y lo que se ajustó */
    fun notes(fit: BudgetFit, notFound: List<String>, budget: Int?, lookup: (String) -> Product?): String = buildString {
        val missing = notFound.map { BravIaEngine.sanitize(it) }.filter { it.isNotBlank() }.take(12)
        if (missing.isNotEmpty()) {
            append("\n\nNo lo encontré en el catálogo: ").append(missing.joinToString(", ") { "**$it**" }).append(".")
        }
        if (budget != null && (fit.removed.isNotEmpty() || fit.reducedQty)) {
            append("\n\nPara no pasarte de ${rd(budget)}")
            if (fit.reducedQty) append(" bajé algunas cantidades")
            if (fit.removed.isNotEmpty()) {
                val names = fit.removed.mapNotNull { lookup(it.sku)?.name }.map { "**$it**" }
                append(if (fit.reducedQty) " y" else "").append(" dejé fuera: ").append(names.joinToString(", "))
            }
            append(".")
        }
    }

    // 4. Sin IA: lo mejor del buscador, línea por línea

    fun localReply(engine: BravIaEngine, plan: CartPlan, storeProducts: List<Product>, lookup: (String) -> Product?, storePrefix: String, hasImage: Boolean): GroundedReply {
        if (hasImage || plan.lines.isEmpty()) {
            val text = if (hasImage) {
                "Ahora mismo no puedo leer la foto de tu lista porque Bravo IA está sin conexión. Escríbela (por ejemplo: arroz, aceite, 2 lb de pollo) y te armo la compra."
            } else {
                "Sin conexión con Bravo IA solo puedo armar la compra a partir de una lista. Escríbela separada por comas (por ejemplo: arroz, aceite, 2 lb de pollo)."
            }
            return GroundedReply(text, emptyList(), null, null, 0, null)
        }
        val items = mutableListOf<GroundedItem>()
        val notFound = mutableListOf<String>()
        plan.lines.forEach { line ->
            val p = engine.selectCandidates(line.text, storeProducts, null, limit = 1, fill = false).firstOrNull()
            if (p != null) items += GroundedItem(p.sku, unitsFrom(line.qty), line.text) else notFound += line.text
        }
        val answer = if (items.isEmpty()) "" else "Armé tu compra con lo que más se parece a cada línea de tu lista. Revísala antes de pagar."
        return ground(RawCartReply(answer, items, notFound), plan, lookup, storePrefix)
    }

    /** "3" → 3, "2 lb" → 2, "media docena" → 1. Sin número, 1. */
    fun unitsFrom(qty: String): Int =
        (Regex("""(\d+)""").find(qty)?.groupValues?.get(1)?.toIntOrNull() ?: 1).coerceIn(1, BravIaEngine.MAX_QTY)
}
