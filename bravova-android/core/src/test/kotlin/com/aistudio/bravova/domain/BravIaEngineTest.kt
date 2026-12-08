package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BravIaEngineTest {
    @Test fun readsBudgetOnlyWhenMoneyIsMentioned() {
        assertEquals(1500, BravIaEngine.budgetFromQuery("Desayuno para 4 personas con 1,500 pesos"))
        assertEquals(2000, BravIaEngine.budgetFromQuery("tengo un presupuesto de RD$2000"))
        assertNull(BravIaEngine.budgetFromQuery("arroz para 300 personas"))
    }

    @Test fun readsPeople() {
        assertEquals(4, BravIaEngine.peopleFromQuery("Desayuno para 4 personas"))
        assertNull(BravIaEngine.peopleFromQuery("Desayuno rico"))
    }

    @Test fun sanitizeRemovesSkusMoneyAndCalories() {
        val clean = BravIaEngine.sanitize("Te recomiendo **Arroz** (BRV-001) – RD$95\nTotal: RD$500\n~250 kcal por porción")
        assertFalse("BRV-001" in clean)
        assertFalse("RD$" in clean)
        assertFalse("Total" in clean)
        assertFalse("kcal" in clean)
        assertTrue("**Arroz**" in clean)
    }

    @Test fun candidatesMatchOnlyAtWordStart() {
        fun p(sku: String, name: String) = Product(sku, name, 100, "Frutas y vegetales", "Lb", false, "", "", "")
        // Sin la regla, "Rabano" (primero en el catálogo) empataría con "Bano Limpiador" y saldría primero
        val picked = BravIaEngine(emptyList()).selectCandidates("baño", listOf(p("BRV-1", "Rabano Rojo Lb"), p("BRV-2", "Bano Limpiador")), null)
        assertEquals("BRV-2", picked.first().sku)
    }

    @Test fun fluFindsGingerTeaAndPlatesDoNot() {
        fun p(sku: String, name: String, cat: String) = Product(sku, name, 100, cat, "Un", true, "", "", "")
        val catalog = listOf(p("BRV-1", "Bravo Plato Papel #6 25/1", "Desechables"), p("BRV-2", "Bravo Te Jengibre Limon 24 Gr 20/1", "Vida sana"))
        val picked = BravIaEngine(emptyList()).selectCandidates("algo pa' la gripe", catalog, null)
        assertEquals("BRV-2", picked.first().sku)
        assertTrue("jengibre" in BravIaText.searchWords("tengo gripe"))
    }

    @Test fun sanitizeRemovesOfficialLongSkus() {
        val clean = BravIaEngine.sanitize("Lleva **Guacamole** (BRV-14701) y **Pan** [ARC-1008]")
        assertFalse("BRV-14701" in clean)
        assertFalse("ARC-1008" in clean)
        assertTrue("**Guacamole**" in clean)
    }

    @Test fun parsesJsonInsideFences() {
        val raw = "```json\n{\"respuesta\":\"Hola\",\"productos\":[{\"sku\":\" brv-001 \",\"cantidad\":\"2\"}],\"receta_id\":\"\",\"pregunta\":\"null\"}\n```"
        val r = BravIaEngine.parseReply(raw)!!
        assertEquals("Hola", r.answer)
        assertEquals(listOf(GroundedItem("BRV-001", 2)), r.products)
        assertNull(r.recipeId)
        assertNull(r.question)
    }

    @Test fun streamsAnswerWhileJsonIsIncomplete() {
        assertEquals("Hola\n\"amigo\"", BravIaEngine.streamingAnswer("{\"respuesta\":\"Hola\\n\\\"amigo\\\"\",\"productos\":["))
        assertEquals("Esto es pa", BravIaEngine.streamingAnswer("{\"respuesta\": \"Esto es pa"))
        assertNull(BravIaEngine.streamingAnswer("{\"productos\":"))
    }

    @Test fun mergesRepeatedSkusAndCapsQuantity() {
        val merged = BravIaEngine.mergeItems(listOf(GroundedItem("BRV-001", 15), GroundedItem("BRV-002", 0), GroundedItem("BRV-001", 10)))
        assertEquals(listOf(GroundedItem("BRV-001", 20), GroundedItem("BRV-002", 1)), merged)
    }

    @Test fun historyStartsWithClientAndEndsWithReply() {
        val msgs = listOf(
            ChatMessage(fromUser = false, text = "bienvenida"),
            ChatMessage(fromUser = true, text = "hola"),
            ChatMessage(fromUser = false, text = "dime", items = listOf(GroundedItem("BRV-001", 1))),
            ChatMessage(fromUser = true, text = "otra"),
        )
        val turns = BravIaEngine.historyTurns(msgs)
        assertEquals(2, turns.size)
        assertTrue(turns[0].fromUser)
        assertTrue("[productos recomendados: BRV-001]" in turns[1].text)
    }
}
