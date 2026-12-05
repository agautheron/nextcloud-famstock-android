package io.github.agautheron.famstock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SyncEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: FakeServer
    private lateinit var store: OfflineStore
    private lateinit var photos: PhotoCache
    private lateinit var engine: SyncEngine

    private fun boots(name: String = "Ski boots Léa") =
        ItemFields(category = "ski", name = name, owner = "Léa", size = "24.5", quantity = 2)

    @Before fun setUp() {
        server = FakeServer()
        store = OfflineStore(File(tmp.root, "store.json"))
        photos = PhotoCache(File(tmp.root, "thumbs"))
        engine = SyncEngine(server, store, photos) { 42L }
    }

    private fun photoFile(): String = File(tmp.root, "p${System.nanoTime()}.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }.path

    @Test fun firstSyncDownloadsEverything() {
        server.create(boots())
        val report = engine.sync()
        assertEquals(1, report.received)
        assertEquals(listOf("shoes", "ski"), store.current.categories.map { it.key })
        assertEquals("Ski boots Léa", store.current.items.single().name)
        assertEquals(42L, store.current.lastSyncAt)
        assertNotNull(store.current.lastServerTime)
    }

    @Test fun offlineCreationWithPhotoIsSentAndRemapped() {
        engine.sync()
        server.offline = true
        val path = photoFile()
        val localId = store.update { it.createItem(boots(), path, 0).first }.items.single().id
        assertTrue(localId < 0)
        store.update { it.updateItem(localId, boots().copy(quantity = 3)) }
        assertEquals(2, store.current.pending.size) // create (edited in place) + photo

        runCatching { engine.sync() }.also { assertTrue(it.exceptionOrNull() is IOException) }
        assertEquals("still queued after a network error", 2, store.current.pending.size)

        server.offline = false
        engine.sync()
        val state = store.current
        assertTrue(state.pending.isEmpty())
        val item = state.items.single()
        assertTrue(item.id > 0)
        assertEquals(3, item.quantity)
        assertTrue(item.hasPhoto)
        assertNull(item.localPhoto)
        assertEquals(item.id, state.resolveId(localId))
        assertEquals(item, state.item(localId))
        assertEquals(3, server.items.getValue(item.id).quantity)
        assertTrue(server.photos.containsKey(item.id))
        assertTrue("uploaded picture reused as thumbnail", photos.has(item.id, item.revision))
        assertFalse("pending picture file removed", File(path).exists())
        assertEquals("photo upload bumped the revision", 2, item.revision)
    }

    @Test fun successiveOfflineEditsDoNotConflictWithThemselves() {
        val created = server.create(boots())
        engine.sync()
        store.update { it.updateItem(created.id, boots().copy(location = "Garage")) }
        store.update { it.setPhoto(created.id, photoFile()) }
        store.update { it.updateItem(created.id, boots().copy(location = "Cave")) }
        assertEquals(2, store.current.pending.size)
        engine.sync()
        assertTrue(store.current.conflicts.isEmpty())
        assertEquals("Cave", server.items.getValue(created.id).location)
        assertTrue(server.items.getValue(created.id).hasPhoto)
        assertEquals(server.items.getValue(created.id), store.current.items.single().copy(localPhoto = null))
    }

    @Test fun concurrentEditBecomesAConflict() {
        val created = server.create(boots())
        engine.sync()
        server.editElsewhere(created.id) { it.copy(location = "Chalet") }
        store.update { it.updateItem(created.id, boots().copy(location = "Garage")) }

        val report = engine.sync()
        assertEquals(1, report.newConflicts)
        val conflict = store.current.conflicts.single()
        assertEquals("Garage", conflict.mine?.location)
        assertEquals("Chalet", conflict.theirs.location)
        assertEquals("server version shown", "Chalet", store.current.items.single().location)
        assertTrue(store.current.pending.isEmpty())

        store.update { it.keepMine(conflict) }
        engine.sync()
        assertTrue(store.current.conflicts.isEmpty())
        assertEquals("Garage", server.items.getValue(created.id).location)
    }

    @Test fun keepTheirsDropsLocalVersion() {
        val created = server.create(boots())
        engine.sync()
        server.editElsewhere(created.id) { it.copy(size = "25") }
        store.update { it.updateItem(created.id, boots().copy(size = "26")) }
        engine.sync()
        store.update { it.keepTheirs(it.conflicts.single()) }
        engine.sync()
        assertEquals("25", server.items.getValue(created.id).size)
        assertEquals("25", store.current.items.single().size)
        assertTrue(store.current.conflicts.isEmpty())
    }

    @Test fun deletingAnItemChangedElsewhereIsAConflict() {
        val created = server.create(boots())
        engine.sync()
        server.editElsewhere(created.id) { it.copy(notes = "new bindings") }
        store.update { it.deleteItem(created.id) }
        assertTrue(store.current.items.isEmpty())
        engine.sync()
        val conflict = store.current.conflicts.single()
        assertNull(conflict.mine)
        assertEquals("item is back", 1, store.current.items.size)
        store.update { it.keepMine(conflict) }
        engine.sync()
        assertTrue(server.items.isEmpty())
        assertTrue(store.current.items.isEmpty())
    }

    @Test fun incrementalSyncAppliesRemoteChangesAndDeletions() {
        val a = server.create(boots("A"))
        val b = server.create(boots("B"))
        engine.sync()
        server.editElsewhere(a.id) { it.copy(owner = "Tom") }
        server.deleteElsewhere(b.id)
        val c = server.create(boots("C"))
        engine.sync()
        val items = store.current.items.associateBy { it.id }
        assertEquals("Tom", items.getValue(a.id).owner)
        assertFalse(items.containsKey(b.id))
        assertTrue(items.containsKey(c.id))
    }

    @Test fun editOfAnItemDeletedElsewhereIsReported() {
        val a = server.create(boots("A"))
        engine.sync()
        server.deleteElsewhere(a.id)
        store.update { it.updateItem(a.id, boots("A").copy(quantity = 5)) }
        engine.sync()
        assertTrue(store.current.items.isEmpty())
        assertTrue(store.current.pending.isEmpty())
        assertTrue(store.current.problems.single().deletedOnServer)
    }

    @Test fun refusedCreationIsReportedAndDropped() {
        engine.sync()
        store.update { it.createItem(boots().copy(category = "boat"), null, 0).first }
        engine.sync()
        assertTrue(store.current.items.isEmpty())
        assertTrue(store.current.pending.isEmpty())
        assertEquals("Unknown category.", store.current.problems.single().message)
    }

    @Test fun remotePictureThumbnailsAreCachedAndPruned() {
        val a = server.create(boots())
        server.uploadPhoto(a.id, File(photoFile()))
        engine.sync()
        val item = store.current.items.single()
        assertTrue(photos.has(item.id, item.revision))
        server.removePhoto(a.id)
        engine.sync()
        assertFalse(photos.has(item.id, item.revision))
    }

    @Test fun storeSurvivesRestart() {
        engine.sync()
        server.offline = true
        store.update { it.createItem(boots(), null, 0).first }
        val reopened = OfflineStore(File(tmp.root, "store.json"))
        assertEquals(store.current, reopened.current)
        assertTrue(reopened.current.pending.single() is PendingOp.Create)
    }
}
