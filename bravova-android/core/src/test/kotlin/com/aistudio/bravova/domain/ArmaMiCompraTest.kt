package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArmaMiCompraTest {
    private fun p(sku: String, name: String, price: Int, cat: String = "Despensa") = Product(sku, name, price, cat, "Un", true, "", "", "")

    private val catalog = listOf(
        p("BRV-1", "Bravo Arroz Selecto 5 Lb", 250),
        p("BRV-2", "Bravo Aceite de Soya 32 Oz", 300),
        p("BRV-3", "Pechuga de Pollo Lb", 150, "Carnes"),
        p("BRV-4", "Bravo Cafe Molido 1 Lb", 400),
        p("BRV-5", "Papel Higienico Doble Hoja 4/1", 200, "Hogar"),
    )
    private val lookup: (String) -> Product? = { sku -> catalog.firstOrNull { it.sku == sku } }

    @Test fun detectsCartRequests() {
        assertTrue(ArmaMiCompra.isCartRequest("Arma mi compra: arroz y aceite", hasImage = false))
        assertTrue(ArmaMiCompra.isCartRequest("Ármame la compra de la semana con 3000 pesos", hasImage = false))
        assertTrue(ArmaMiCompra.isCartRequest("esta es mi lista", hasImage = true))
        assertFalse(ArmaMiCompra.isCartRequest("¿Cómo hago un sancocho?", hasImage = false))
        assertFalse(ArmaMiCompra.isCartRequest("¿Qué dice esta factura?", hasImage = true))
    }

    @Test fun readsTypedListWithQuantitiesAndSkipsMoneyAndPeople() {
        val lines = ArmaMiCompra.linesFromText("Arma mi compra para 4 personas con 2000 pesos: arroz, 2 lb de pollo, aceite y papel de baño")
        assertEquals(listOf("arroz", "pollo", "aceite", "papel de baño"), lines.map { it.text })
        assertEquals("2 lb", lines[1].qty)
    }

    @Test fun aSentenceIsNotAList() {
        assertTrue(ArmaMiCompra.linesFromText("Arma la compra de la semana para 4 personas con 3000 pesos").isEmpty())
    }

    @Test fun readsTranscriptionAndDropsDuplicates() {
        val raw = """```json
            {"articulos":[{"texto":"Arroz","cantidad":"2"},{"texto":"aceite","cantidad":""},{"texto":"arroz","cantidad":"1"},{"texto":"x","cantidad":""}]}
            ```"""
        val lines = ArmaMiCompra.parseTranscription(raw)
        assertEquals(listOf("Arroz", "aceite"), lines.map { it.text })
        assertEquals("2", lines[0].qty)
        assertTrue(ArmaMiCompra.parseTranscription("no es json").isEmpty())
    }

    @Test fun candidatesComeFromEachLineWithoutFiller() {
        val engine = BravIaEngine(emptyList())
        val lines = listOf(ListLine("arroz"), ListLine("cafe"))
        val skus = ArmaMiCompra.candidates(engine, lines, "arma mi compra", catalog).map { it.sku }
        assertEquals(listOf("BRV-1", "BRV-4"), skus)
    }

    @Test fun fitToBudgetLowersQuantitiesFirstThenDropsLeastEssential() {
        // 2×250 + 2×300 + 400 = 1500; presupuesto 1000
        val items = listOf(GroundedItem("BRV-1", 2), GroundedItem("BRV-2", 2), GroundedItem("BRV-4", 1))
        val fit = ArmaMiCompra.fitToBudget(items, 1000, lookup)
        assertTrue(fit.reducedQty)
        // Bajan a 1 y 1 (950 con el café = 950): cabe sin quitar nada
        assertEquals(listOf(1, 1, 1), fit.items.map { it.qty })
        assertTrue(fit.removed.isEmpty())
        assertTrue(BravIaEngine.totalOf(fit.items, lookup) <= 1000)

        val tight = ArmaMiCompra.fitToBudget(items, 600, lookup)
        assertEquals(listOf("BRV-1", "BRV-2"), tight.items.map { it.sku })
        assertEquals(listOf("BRV-4"), tight.removed.map { it.sku })
    }

    @Test fun fitToBudgetWithoutBudgetChangesNothing() {
        val items = listOf(GroundedItem("BRV-1", 3))
        assertEquals(items, ArmaMiCompra.fitToBudget(items, null, lookup).items)
    }

    @Test fun groundKeepsOnlyStoreSkusAndExplainsAdjustments() {
        val reply = ArmaMiCompra.parseReply(
            """{"respuesta":"Listo, RD$999 en total.","productos":[{"sku":"BRV-1","cantidad":2},{"sku":"ARC-9","cantidad":1},{"sku":"BRV-404","cantidad":1},{"sku":"BRV-4","cantidad":1}],"no_encontrados":["mangú instantáneo"]}""",
        )!!
        val plan = CartPlan(listOf(ListLine("arroz"), ListLine("cafe")), budget = 700, people = null)
        val g = ArmaMiCompra.ground(reply, plan, lookup, "BRV")
        assertEquals(listOf("BRV-1", "BRV-4"), g.items.map { it.sku })
        assertEquals(650, g.total)
        assertNull(g.budgetExceededBy)
        assertFalse("999" in g.text)
        assertTrue("**mangú instantáneo**" in g.text)
        assertTrue("bajé algunas cantidades" in g.text)
    }

    @Test fun offlineBuildsTheCartLineByLine() {
        val engine = BravIaEngine(emptyList())
        val plan = CartPlan(listOf(ListLine("arroz", "2"), ListLine("pollo"), ListLine("caviar")), budget = null, people = null)
        val g = ArmaMiCompra.localReply(engine, plan, catalog, lookup, "BRV", hasImage = false)
        assertEquals(listOf("BRV-1" to 2, "BRV-3" to 1), g.items.map { it.sku to it.qty })
        assertTrue("**caviar**" in g.text)
        // Con foto y sin IA no se inventa la lista
        assertTrue(ArmaMiCompra.localReply(engine, CartPlan(emptyList(), null, null), catalog, lookup, "BRV", hasImage = true).items.isEmpty())
    }

    @Test fun unitsFromQuantityText() {
        assertEquals(3, ArmaMiCompra.unitsFrom("3"))
        assertEquals(2, ArmaMiCompra.unitsFrom("2 lb"))
        assertEquals(1, ArmaMiCompra.unitsFrom("media docena"))
        assertEquals(BravIaEngine.MAX_QTY, ArmaMiCompra.unitsFrom("99"))
    }
}
