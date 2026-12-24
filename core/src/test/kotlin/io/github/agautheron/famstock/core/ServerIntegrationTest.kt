package io.github.agautheron.famstock.core

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Runs the real sync engine against a Nextcloud server with Stock installed.
 * Skipped unless FAMSTOCK_TEST_SERVER, FAMSTOCK_TEST_USER and FAMSTOCK_TEST_PASSWORD are set.
 */
class ServerIntegrationTest {
    @get:Rule val tmp = TemporaryFolder()

    private val server = System.getenv("FAMSTOCK_TEST_SERVER")
    private val user = System.getenv("FAMSTOCK_TEST_USER")
    private val password = System.getenv("FAMSTOCK_TEST_PASSWORD")

    private fun jpeg(): File {
        // smallest valid JPEG (1x1 white pixel)
        val hex = "ffd8ffe000104a46494600010100000100010000ffdb004300080606070605080707070909080a0c140d0c0b0b0c1912130f141d1a1f1e1d1a1c1c20242e2720222c231c1c2837292c30313434341f27393d38323c2e333432ffc0000b080001000101011100ffc4001f0000010501010101010100000000000000000102030405060708090a0bffc400b5100002010303020403050504040000017d01020300041105122131410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a535455565758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9faffda0008010100003f00fbd3ffd9"
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return File(tmp.root, "photo.jpg").apply { writeBytes(bytes) }
    }

    @Test fun fullRoundTrip() {
        assumeTrue("FAMSTOCK_TEST_SERVER not set", server != null && user != null && password != null)
        val api = FamStockApi(ServerLogin(server!!, user!!, password!!), OkHttpClient())
        assertEquals(1, api.capability()?.apiVersion)

        val store = OfflineStore(File(tmp.root, "store.json"))
        val photos = PhotoCache(File(tmp.root, "thumbs"))
        val engine = SyncEngine(api.asSyncApi(), store, photos)
        engine.sync()
        val category = store.current.categories.first().key

        // offline creation with a picture, then edit, then sync
        val local = store.update { it.createItem(ItemFields(category = category, name = "Android test", owner = "Bot"), jpeg().path, 0).first }
            .items.first { it.isLocal }
        store.update { it.updateItem(local.id, it.item(local.id)!!.fields().copy(quantity = 4)) }
        engine.sync()
        val created = store.current.item(local.id)!!
        assertTrue(created.id > 0)
        assertEquals(4, api.item(created.id).quantity)
        assertTrue(api.item(created.id).hasPhoto)

        // concurrent change from "another device" -> conflict
        api.update(created.id, created.fields().copy(location = "Elsewhere"), null)
        store.update { it.updateItem(created.id, created.fields().copy(location = "Here")) }
        engine.sync()
        val conflict = store.current.conflicts.single { it.itemId == created.id }
        assertEquals("Elsewhere", conflict.theirs.location)
        store.update { it.keepMine(conflict) }
        engine.sync()
        assertEquals("Here", api.item(created.id).location)

        // deletion is propagated
        store.update { it.deleteItem(created.id) }
        engine.sync()
        assertTrue(store.current.items.none { it.id == created.id })
        assertTrue(runCatching { api.item(created.id) }.exceptionOrNull() is ApiException)
    }

    @Test fun categoriesFieldsAndLoans() {
        assumeTrue("FAMSTOCK_TEST_SERVER not set", server != null && user != null && password != null)
        val api = FamStockApi(ServerLogin(server!!, user!!, password!!), OkHttpClient())
        assertTrue(Features.LOANS in api.capability()!!.features)

        val store = OfflineStore(File(tmp.root, "store2.json"))
        val engine = SyncEngine(api.asSyncApi(), store, PhotoCache(File(tmp.root, "thumbs2")))
        engine.sync()
        assertTrue(store.current.supports(Features.CREATE_CATEGORIES))

        val category = api.createCategory(NewCategory("Android luges", "🛷", fields = listOf(
            CategoryField(label = "Length", type = "number"), CategoryField(label = "Brakes", type = "bool"))))
        store.update { it.addCategory(category) }
        assertEquals(listOf("length", "brakes"), store.current.category(category.key)!!.fields.map { it.key })

        // an administrator adds a list of choices, then a choice; the other fields stay
        assertTrue(store.current.supports(Features.EDIT_CATEGORIES))
        val withList = api.updateCategoryFields(category.id, category.fields + CategoryField(label = "Type", type = "choice", options = listOf("Wood")))
        assertEquals(listOf("length", "brakes", "type"), withList.fields.map { it.key })
        api.updateCategoryFields(category.id, withList.fields.map { if (it.key == "type") it.copy(options = it.options + "Plastic") else it })
        engine.sync()
        assertEquals(listOf("Wood", "Plastic"), store.current.category(category.key)!!.fields.last().options)

        // offline: an item with extra values, lent, then returned
        val loans = emptyList<Loan>().startLoan(Loan.LENT, "Paul", "2026-11-01", due = "2026-11-15", contact = "06")!!
        val local = store.update {
            it.createItem(ItemFields(category = category.key, name = "Luge", extra = mapOf("length" to "110", "brakes" to "1"), loans = loans), null, 0).first
        }.items.first { it.isLocal }
        engine.sync()
        val created = store.current.item(local.id)!!
        val onServer = api.item(created.id)
        assertEquals("110", onServer.extra["length"])
        assertEquals("Paul", onServer.activeLoan!!.person)
        assertEquals(user, onServer.activeLoan!!.by)

        store.update { it.updateItem(created.id, created.fields().copy(loans = created.loans.endLoan("2026-11-20"))) }
        engine.sync()
        assertEquals("2026-11-20", api.item(created.id).loans.single().returned)

        // two loans in progress are refused and reported, not lost silently
        val twoActive = created.loans + Loan("zz", person = "Léa", start = "2026-12-01") + Loan("yy", person = "Tom", start = "2026-12-02")
        store.update { it.updateItem(created.id, store.current.item(created.id)!!.fields().copy(loans = twoActive)) }
        engine.sync()
        assertTrue(store.current.problems.any { it.itemName == "Luge" })

        api.delete(created.id, null)
        assertTrue(runCatching { api.item(created.id) }.isFailure)
    }
}
