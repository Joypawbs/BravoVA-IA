package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BravIaTextTest {
    @Test fun normalizesAccentsAndSigns() = assertEquals("como hago mangu", BravIaText.normalize("¿Cómo hago Mangú?"))

    @Test fun dropsStopwordsShortWordsAndRepeats() =
        assertEquals(listOf("mangu", "platanos"), BravIaText.keywords("como hago mangu con platanos mangu y"))

    @Test fun stemsPlurals() = assertEquals(setOf("platano", "verde"), BravIaText.stems("Plátanos verdes"))
}
