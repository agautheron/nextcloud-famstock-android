package io.github.agautheron.famstock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalEditsTest {
    private val fields = ItemFields(category = "shoes", name = "Sneakers", size = "38")
    private val server = Item(id = 7, category = "shoes", name = "Boots", revision = 4)
    private val state = StoreState(items = listOf(server))

    @Test fun deletingALocalItemForgetsItsOperations() {
        val (s, item) = StoreState().createItem(fields, "/p.jpg", 0)
        assertEquals(2, s.pending.size)
        val after = s.deleteItem(item.id)
        assertTrue(after.items.isEmpty())
        assertTrue(after.pending.isEmpty())
    }

    @Test fun repeatedEditsKeepOneUpdateBasedOnTheServerRevision() {
        val s = state.updateItem(7, fields).updateItem(7, fields.copy(size = "39"))
        val op = s.pending.single() as PendingOp.Update
        assertEquals(4, op.baseRevision)
        assertEquals("39", op.fields.size)
        assertEquals("39", s.item(7)?.size)
        assertEquals("revision is not bumped locally", 4, s.item(7)?.revision)
    }

    @Test fun deleteReplacesOtherOperations() {
        val s = state.updateItem(7, fields).setPhoto(7, "/p.jpg").deleteItem(7)
        assertEquals(listOf<PendingOp>(PendingOp.Delete(7, 4)), s.pending)
    }

    @Test fun lastPhotoChangeWins() {
        val s = state.setPhoto(7, "/a.jpg").setPhoto(7, "/b.jpg").removePhoto(7)
        assertEquals(listOf<PendingOp>(PendingOp.RemovePhoto(7)), s.pending)
        assertEquals(false, s.item(7)?.hasPhoto)
    }

    @Test fun overlayAppliesQueuedChanges() {
        val shown = overlay(server, listOf(PendingOp.Update(7, fields, 4), PendingOp.SetPhoto(7, "/p.jpg")))
        assertEquals("Sneakers", shown?.name)
        assertEquals("/p.jpg", shown?.localPhoto)
        assertEquals(null, overlay(server, listOf(PendingOp.Delete(7, 4))))
    }
}
