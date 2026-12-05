package io.github.agautheron.famstock.core

/*
 * Changes made on the device. Each function returns the new state: the item
 * list shows the change at once and an operation is queued for the server.
 * Item revisions are never bumped locally: they stay the last server revision
 * the change was based on, so the server can detect concurrent edits.
 */

/** Applies queued operations on top of a server version of an item (null if deleted). */
fun overlay(server: Item, ops: List<PendingOp>): Item? {
    var item: Item = server
    for (op in ops) {
        item = when (op) {
            is PendingOp.Create -> item.withFields(op.fields)
            is PendingOp.Update -> item.withFields(op.fields)
            is PendingOp.SetPhoto -> item.copy(hasPhoto = true, localPhoto = op.path)
            is PendingOp.RemovePhoto -> item.copy(hasPhoto = false, localPhoto = null)
            is PendingOp.Delete -> return null
        }
    }
    return item
}

private fun StoreState.replaceItem(item: Item): StoreState =
    copy(items = items.map { if (it.id == item.id) item else it })

/** Creates an item on the device; [photo] is the path of a picture to upload. */
fun StoreState.createItem(fields: ItemFields, photo: String?, now: Long): Pair<StoreState, Item> {
    val id = nextLocalId
    val item = Item(
        id = id, category = fields.category, name = fields.name,
        createdAt = now / 1000, updatedAt = now / 1000, revision = 0,
    ).withFields(fields).copy(hasPhoto = photo != null, localPhoto = photo)
    val ops = buildList {
        add(PendingOp.Create(id, fields))
        if (photo != null) add(PendingOp.SetPhoto(id, photo))
    }
    return copy(items = items + item, pending = pending + ops, nextLocalId = id - 1) to item
}

fun StoreState.updateItem(id: Long, fields: ItemFields): StoreState {
    val item = item(id) ?: return this
    val updated = replaceItem(item.withFields(fields))
    if (item.isLocal) {
        return updated.copy(pending = pending.map {
            if (it is PendingOp.Create && it.itemId == item.id) it.copy(fields = fields) else it
        })
    }
    val existing = pending.indexOfFirst { it is PendingOp.Update && it.itemId == item.id }
    val newPending = if (existing >= 0) {
        pending.toMutableList().also { it[existing] = (it[existing] as PendingOp.Update).copy(fields = fields) }
    } else {
        pending + PendingOp.Update(item.id, fields, item.revision)
    }
    return updated.copy(pending = newPending)
}

fun StoreState.deleteItem(id: Long): StoreState {
    val item = item(id) ?: return this
    val others = pending.filter { it.itemId != item.id }
    return copy(
        items = items.filter { it.id != item.id },
        pending = if (item.isLocal) others else others + PendingOp.Delete(item.id, item.revision),
        conflicts = conflicts.filter { it.itemId != item.id },
    )
}

fun StoreState.setPhoto(id: Long, path: String): StoreState {
    val item = item(id) ?: return this
    val others = pending.filterNot { it.itemId == item.id && (it is PendingOp.SetPhoto || it is PendingOp.RemovePhoto) }
    return replaceItem(item.copy(hasPhoto = true, localPhoto = path))
        .copy(pending = others + PendingOp.SetPhoto(item.id, path))
}

fun StoreState.removePhoto(id: Long): StoreState {
    val item = item(id) ?: return this
    val others = pending.filterNot { it.itemId == item.id && (it is PendingOp.SetPhoto || it is PendingOp.RemovePhoto) }
    return replaceItem(item.copy(hasPhoto = false, localPhoto = null))
        .copy(pending = if (item.isLocal) others else others + PendingOp.RemovePhoto(item.id))
}

/** Re-applies this device's version on top of the server one. */
fun StoreState.keepMine(conflict: Conflict): StoreState {
    val base = copy(conflicts = conflicts - conflict)
    val current = base.item(conflict.itemId) ?: return base
    val mine = conflict.mine
    return if (mine == null) {
        base.copy(
            items = base.items.filter { it.id != current.id },
            pending = base.pending.filter { it.itemId != current.id } + PendingOp.Delete(current.id, current.revision),
        )
    } else {
        base.updateItem(current.id, mine)
    }
}

/** Accepts the server version (already shown). */
fun StoreState.keepTheirs(conflict: Conflict): StoreState = copy(conflicts = conflicts - conflict)

fun StoreState.dismissProblems(): StoreState = copy(problems = emptyList())

/** Local paths of pictures still waiting to be uploaded. */
fun StoreState.pendingPhotoPaths(): Set<String> =
    pending.filterIsInstance<PendingOp.SetPhoto>().map { it.path }.toSet()

/** A category just created on the server, added without waiting for the next sync. */
fun StoreState.addCategory(category: Category): StoreState =
    copy(categories = (categories.filter { it.key != category.key } + category).sortedWith(compareBy({ it.sortOrder }, { it.id })))
