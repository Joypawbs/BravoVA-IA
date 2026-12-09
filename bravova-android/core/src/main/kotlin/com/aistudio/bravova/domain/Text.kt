package com.aistudio.bravova.domain

import java.text.Normalizer
import java.util.Locale

private val marks = Regex("\\p{M}+")
private val esDO: Locale = Locale.forLanguageTag("es-DO")

/** Para buscar sin tildes ni mayúsculas ("lacteos" encuentra "Lácteos"). */
val String.folded: String
    get() = marks.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase(esDO).trim()

/** Texto para comparar palabras (Bravo IA y el escáner), igual que en iOS */
private val FLU = listOf("jengibre", "miel", "limon", "manzanilla", "sopa", "naranja", "vitamina")
private val SNACKS = listOf("chip", "nacho", "mani", "cheetos", "doritos", "platanito", "refresco")

object BravIaText {
    private val stopwords = setOf(
        "que", "como", "para", "con", "una", "uno", "unos", "unas", "los", "las", "del", "por",
        "hago", "hacer", "quiero", "dame", "tienes", "tienen", "necesito", "puedo", "receta",
        "recetas", "algo", "mas", "muy", "este", "esta", "esto", "mis", "tus", "sus", "hay",
        "precio", "cuanto", "cuesta", "favor", "hola", "buenas", "brav", "bravo", "comprar", "ver",
    )

    /** Minúsculas, sin tildes y sin signos: "¿Cómo hago Mangú?" → "como hago mangu" */
    fun normalize(input: String): String =
        input.folded.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    /** Palabras de 3 letras o más que dicen algo, sin repetir */
    fun keywords(normalized: String): List<String> =
        normalized.split(' ').filter { it.length >= 3 && it !in stopwords }.distinct()

    /**
     * Temas que no salen en el nombre del producto: "gripe" no aparece en un té de jengibre.
     * Clave = inicio de la palabra del cliente; valor = palabras que sí están en el catálogo oficial.
     */
    private val topics: Map<String, List<String>> = mapOf(
        "grip" to FLU, "resfri" to FLU, "catarr" to FLU,
        "picader" to SNACKS, "botan" to SNACKS, "partido" to SNACKS, "juego" to SNACKS,
        "desayun" to listOf("huevo", "pan", "leche", "cafe", "cereal", "avena", "mantequilla", "jugo"),
        "panal" to listOf("huggies", "pampers", "toallita"),
        "pulga" to listOf("shampoo"), "garrapat" to listOf("shampoo"),
    )

    /** Palabras clave más las del tema al que pertenecen, sin repetir */
    fun searchWords(normalized: String): List<String> {
        val words = keywords(normalized)
        return (words + words.flatMap { w -> topics.filterKeys(w::startsWith).values.flatten() }).distinct()
    }

    /** "platanos" ≈ "platano" */
    fun stem(w: String): String = if (w.length > 4) w.dropLast(1) else w

    /** Raíces de las palabras clave de un texto */
    fun stems(text: String): Set<String> = keywords(normalize(text)).map(::stem).toSet()
}
