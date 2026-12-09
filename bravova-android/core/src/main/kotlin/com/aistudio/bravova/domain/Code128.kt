package com.aistudio.bravova.domain

/**
 * Código de barras Code 128 (juego B: letras, números y signos ASCII), el mismo que iOS dibuja con
 * CoreImage para la tarjeta Bravísima. Devuelve el ancho de cada barra y espacio en módulos,
 * empezando por barra; quien dibuja solo multiplica por el ancho del módulo.
 */
object Code128 {
    /** Zona en blanco a cada lado, en módulos (la que usa iOS con quietSpace = 4 se queda corta para lectores de caja) */
    const val QUIET = 10

    private const val START_B = 104
    private const val STOP = 106

    /** Patrón de cada símbolo 0–106: anchos barra/espacio alternados (11 módulos; el de parada 13) */
    internal val PATTERNS = listOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112",
    )

    /** ¿Se puede escribir con el juego B? (ASCII visible, del espacio a "~") */
    fun canEncode(text: String): Boolean = text.isNotEmpty() && text.all { it.code in 32..126 }

    /** Símbolos: inicio B, cada carácter, dígito de control (módulo 103) y parada */
    fun symbols(text: String): List<Int> {
        require(canEncode(text)) { "Code 128 B solo admite ASCII visible" }
        val data = text.map { it.code - 32 }
        val check = (START_B + data.withIndex().sumOf { (i, v) -> (i + 1) * v }) % 103
        return listOf(START_B) + data + check + STOP
    }

    /** Anchos en módulos (barra, espacio, barra…) sin la zona en blanco */
    fun widths(text: String): List<Int> = symbols(text).flatMap { s -> PATTERNS[s].map { it.digitToInt() } }

    /** Ancho total en módulos, con la zona en blanco de ambos lados */
    fun totalModules(text: String): Int = widths(text).sum() + 2 * QUIET
}
