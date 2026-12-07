package com.aistudio.bravova.domain

import java.text.Normalizer
import java.util.Locale

private val marks = Regex("\\p{M}+")
private val esDO: Locale = Locale.forLanguageTag("es-DO")

/** Para buscar sin tildes ni mayúsculas ("lacteos" encuentra "Lácteos"). */
val String.folded: String
    get() = marks.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "").lowercase(esDO).trim()

/** Texto para comparar palabras (Brav IA y el escáner), igual que en iOS */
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

    /** "platanos" ≈ "platano" */
    fun stem(w: String): String = if (w.length > 4) w.dropLast(1) else w

    /** Raíces de las palabras clave de un texto */
    fun stems(text: String): Set<String> = keywords(normalize(text)).map(::stem).toSet()
}
