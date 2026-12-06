package io.github.agautheron.famstock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListViewTest {
    private val items = listOf(
        Item(id = 1, category = "ski", name = "Skis", size = "150", owner = "Zoé", price = 300.0, state = "used", updatedAt = 30),
        Item(id = 2, category = "shoes", name = "bottes", size = "9", owner = "", price = null, state = "new", updatedAt = 10),
        Item(id = 3, category = "shoes", name = "Baskets", size = "38", owner = "Émile", price = 50.0, state = "worn", updatedAt = 20,
            purchaseDate = "2025-01-02", extra = mapOf("season" to "Été")),
        Item(id = 4, category = "other", name = "Baskets", size = "", owner = "anna", price = 12.5, state = "good", updatedAt = 40),
    )

    private fun ids(key: SortKey, desc: Boolean = false) =
        items.sortedFor(key, desc, listOf("shoes", "bike", "ski")).map { it.id }

    @Test fun sortsByNameIgnoringCaseThenId() = assertEquals(listOf(3L, 4L, 2L, 1L), ids(SortKey.NAME))

    @Test fun sortsSizesNaturallyWithEmptyLast() {
        assertEquals(listOf(2L, 3L, 1L, 4L), ids(SortKey.SIZE))
        assertEquals(listOf(1L, 3L, 2L, 4L), ids(SortKey.SIZE, desc = true))
    }

    @Test fun sortsOwnersIgnoringAccents() = assertEquals(listOf(4L, 3L, 1L, 2L), ids(SortKey.OWNER))

    @Test fun sortsByPriceStateCategoryAndDate() {
        assertEquals(listOf(4L, 3L, 1L, 2L), ids(SortKey.PRICE))
        assertEquals(listOf(1L, 3L, 4L, 2L), ids(SortKey.PRICE, desc = true))
        assertEquals(listOf(2L, 4L, 1L, 3L), ids(SortKey.STATE))
        assertEquals(listOf(3L, 2L, 1L, 4L), ids(SortKey.CATEGORY))
        assertEquals(listOf(4L, 1L, 3L, 2L), ids(SortKey.UPDATED, desc = true))
        assertEquals(3L, ids(SortKey.PURCHASE_DATE).first())
    }

    @Test fun naturalOrder() {
        assertTrue(NaturalOrder.compare("Taille 9", "Taille 10") < 0)
        assertTrue(NaturalOrder.compare("été", "Hiver") < 0)
        assertEquals(0, NaturalOrder.compare("Élan", "elan"))
    }

    @Test fun choiceFilter() {
        assertTrue(items[2].matchesChoices(mapOf("season" to "Été")))
        assertTrue(items[2].matchesChoices(mapOf("season" to "")))
        assertFalse(items[2].matchesChoices(mapOf("season" to "Hiver")))
        assertFalse(items[0].matchesChoices(mapOf("season" to "Été")))
    }

    @Test fun choiceOptionsAreReadFromTheServer() {
        val category = FamStockJson.decodeFromString(Category.serializer(),
            """{"key":"shoes","name":"Chaussures","fields":[{"key":"season","label":"Saison","type":"choice","options":["Été","Hiver"]}],"protected":false}""")
        assertEquals(listOf("Été", "Hiver"), category.fields.single().options)
    }
}
