package com.aistudio.bravova.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Fechas y horas en español de República Dominicana */
object Dates {
    private val esDO: Locale = Locale.forLanguageTag("es-DO")
    private val time = DateTimeFormatter.ofPattern("h:mm a", esDO)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", esDO)
    private val full = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", esDO)

    private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    /** "3:42 p. m." */
    fun time(millis: Long): String = time.format(at(millis))
    /** "2 dic" */
    fun dayMonth(millis: Long): String = dayMonth.format(at(millis)).replace(".", "")
    /** "2 dic 2026, 3:42 p. m." */
    fun full(millis: Long): String = full.format(at(millis))

    /** "hace 5 minutos", "hace 2 horas", "ayer" */
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val minutes = (now - millis) / 60_000
        return when {
            minutes < 1 -> "ahora"
            minutes < 60 -> "hace $minutes min"
            minutes < 24 * 60 -> "hace ${minutes / 60} h"
            minutes < 48 * 60 -> "ayer"
            else -> dayMonth(millis)
        }
    }
}

