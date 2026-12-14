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
        val raw = "```json\n{\"respuesta\":\"Hola\",\"productos\":[{\"sku\":\" brv-001 \",\"cantidad\":\"2\",\"motivo\":\"Para desayunar\"}],\"receta_id\":\"\",\"pregunta\":\"null\"}\n```"
        val r = BravIaEngine.parseReply(raw)!!
        assertEquals("Hola", r.answer)
        assertEquals(listOf(GroundedItem("BRV-001", 2.0, "Para desayunar")), r.products)
        assertNull(r.recipeId)
        assertNull(r.question)
    }

    @Test fun dropsFollowUpQuestionRepeatedInAnswer() {
        val raw = "{\"respuesta\":\"Aquí tienes picaderas para el juego. ¿Te gustaría agregar algún refresco?\",\"productos\":[],\"receta_id\":\"\",\"pregunta\":\"¿Prefieres alguna bebida?\"}"
        val r = BravIaEngine.parseReply(raw)!!
        assertEquals("Aquí tienes picaderas para el juego.", r.answer)
        assertEquals("¿Prefieres alguna bebida?", r.question)
        // Sin "pregunta" aparte, la respuesta queda igual; y nunca se queda vacía
        val noQ = BravIaEngine.parseReply("{\"respuesta\":\"Listo. ¿Algo más?\",\"pregunta\":\"\"}")!!
        assertEquals("Listo. ¿Algo más?", noQ.answer)
        assertEquals("¿Para cuántos?", BravIaEngine.stripTrailingQuestions("¿Para cuántos?"))
    }

    @Test fun streamsAnswerWhileJsonIsIncomplete() {
        assertEquals("Hola\n\"amigo\"", BravIaEngine.streamingAnswer("{\"respuesta\":\"Hola\\n\\\"amigo\\\"\",\"productos\":["))
        assertEquals("Esto es pa", BravIaEngine.streamingAnswer("{\"respuesta\": \"Esto es pa"))
        assertEquals("Listo \uD83D\uDED2", BravIaEngine.streamingAnswer("{\"respuesta\":\"Listo \\uD83D\\uDED2\\r\\n\"")?.trimEnd('\n'))
        assertNull(BravIaEngine.streamingAnswer("{\"productos\":"))
    }

    @Test fun detectsJsonLookalikes() {
        assertTrue(BravIaEngine.looksLikeJson("{\"respuesta\":\"hola\""))
        assertTrue(BravIaEngine.looksLikeJson("```json\n{}"))
        assertFalse(BravIaEngine.looksLikeJson("Hola, ¿en qué te ayudo?"))
    }

    @Test fun mergesRepeatedSkusAndCapsQuantity() {
        val merged = BravIaEngine.mergeItems(listOf(GroundedItem("BRV-001", 15.0), GroundedItem("BRV-002", 0.0), GroundedItem("BRV-001", 10.0)))
        assertEquals(listOf(GroundedItem("BRV-001", 20.0), GroundedItem("BRV-002", 1.0)), merged)
    }

    @Test fun historyStartsWithClientAndEndsWithReply() {
        val msgs = listOf(
            ChatMessage(fromUser = false, text = "bienvenida"),
            ChatMessage(fromUser = true, text = "hola"),
            ChatMessage(fromUser = false, text = "dime", items = listOf(GroundedItem("BRV-001", 1.0))),
            ChatMessage(fromUser = true, text = "otra"),
        )
        val turns = BravIaEngine.historyTurns(msgs)
        assertEquals(2, turns.size)
        assertTrue(turns[0].fromUser)
        assertTrue("[productos recomendados: BRV-001]" in turns[1].text)
    }

    @Test fun readsSpanishBudgetAndShortPeopleQueries() {
        assertEquals(2000, BravIaEngine.budgetFromQuery("tengo 2000 pesos"))
        assertEquals(1500, BravIaEngine.budgetFromQuery("presupuesto: 1,500"))
        assertEquals(8, BravIaEngine.peopleFromQuery("¿y para 8?"))
    }

    @Test fun scalesDualOptionAmounts() {
        assertEquals("2 lb de pulpa o 10 chinolas", RecipeScaling.scale("1 lb de pulpa o 5 chinolas", 2.0))
    }

    @Test fun calculatesExactPackageAndPoundQuantities() {
        fun prod(sku: String, name: String, cat: String, unit: String) =
            Product(sku, name, 100, cat, unit, true, "", "", "")

        fun ing(amount: String, name: String, u2b: Int = 1) =
            RecipeIngredient(amount, name, emptyList(), pantry = false, optional = false, unitsToBuy = u2b)

        val mozzarella8oz = prod("BRV-23844", "Bravo Queso Rallado Mozzarella 8 Oz", "Lácteos", "8 Oz")
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("1 lb", "Queso mozzarella"), mozzarella8oz, 1.0), 0.001)
        assertEquals(4.0, BravIaEngine.amountToBuy(ing("1 lb", "Queso mozzarella"), mozzarella8oz, 2.0), 0.001)

        val eggs12 = prod("BRV-30158", "Huevos Blancos 12/1", "Pollo y aves", "")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("4", "Huevos"), eggs12, 1.0), 0.001)
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("4", "Huevos"), eggs12, 2.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("4", "Huevos"), eggs12, 4.0), 0.001)

        val tortillas10 = prod("BRV-5213", "Bravo Tortilla Trigo 10/1", "Comida mexicana", "")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("10", "Tortillas"), tortillas10, 1.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("10", "Tortillas"), tortillas10, 2.0), 0.001)

        val buns8 = prod("BRV-10564", "Bravo Pan Hamburger Ajonjoli 8 Un", "Panes y galletas", "8 Un")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("4", "Panes"), buns8, 2.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("4", "Panes"), buns8, 3.0), 0.001)

        val milk1l = prod("BRV-26161", "Bravo Leche Uht 1.5% 1lt", "Lácteos", "1lt")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("4 tazas", "Leche"), milk1l, 1.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("4 tazas", "Leche"), milk1l, 2.0), 0.001)

        val salami125 = prod("BRV-1387", "Bravo Salami Artesanal Mediano 1.25 Lb", "Embutidos", "1.25 Lb")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("1 lb", "Salami"), salami125, 1.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("1 lb", "Salami"), salami125, 2.0), 0.001)

        val yeast70g = prod("BRV-28828", "Bravo Levadura Seca 70 G", "Alimentación general", "70 G")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("1 sobre (7 g)", "Levadura seca"), yeast70g, 2.0), 0.001)

        val chinola25 = prod("BRV-1008", "Chinola Pqt 2,5 Lb Aprox,", "Frutas y vegetales", "2,5 Lb")
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("1 lb de pulpa o 5 chinolas", "Chinola"), chinola25, 1.0), 0.001)
        assertEquals(2.0, BravIaEngine.amountToBuy(ing("1 lb de pulpa o 5 chinolas", "Chinola"), chinola25, 3.0), 0.001)

        val onionLb = prod("BRV-7556", "Cebolla Roja Criolla Lb", "Frutas y vegetales", "Lb")
        assertEquals(0.5, BravIaEngine.amountToBuy(ing("1 mediana", "Cebolla"), onionLb, 1.0), 0.001)
        assertEquals(1.0, BravIaEngine.amountToBuy(ing("1 mediana", "Cebolla"), onionLb, 2.0), 0.001)
    }

    @Test fun parsesSharedCart5DigitAndLowercaseAndWeighingCompact1lb() {
        val parsed = SharedCart.parse(" brv-27614*2, arc-9288*1.5 ")!!
        assertEquals(listOf(SharedCart.Item("BRV-27614", 2.0), SharedCart.Item("ARC-9288", 1.5)), parsed.items)

        val compact1lb = Product("BRV-999", "Pollo 1lb", 100, "Pollo y aves", "1lb", true, "", "", "")
        assertTrue(compact1lb.isPricedPerPound)
        assertEquals(SaleUnit.POUND, compact1lb.saleUnit)
    }
}
