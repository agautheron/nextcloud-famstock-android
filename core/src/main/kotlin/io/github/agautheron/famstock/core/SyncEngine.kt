package io.github.agautheron.famstock.core

import java.io.File

/** What a sync did. */
data class SyncReport(
    val sent: Int,
    val received: Int,
    val newConflicts: Int,
    val newProblems: Int,
)

/** The subset of [FamStockApi] the sync needs (replaced by a fake in tests). */
interface SyncApi {
    fun changes(since: Long?): Changes
    fun create(fields: ItemFields): Item
    fun update(id: Long, fields: ItemFields, baseRevision: Int?): Item
    fun delete(id: Long, baseRevision: Int?): Item
    fun uploadPhoto(id: Long, file: File): Item
    fun removePhoto(id: Long): Item
    fun photo(id: Long, thumb: Boolean): ByteArray?
}

fun FamStockApi.asSyncApi(): SyncApi = object : SyncApi {
    override fun changes(since: Long?) = this@asSyncApi.changes(since)
    override fun create(fields: ItemFields) = this@asSyncApi.create(fields)
    override fun update(id: Long, fields: ItemFields, baseRevision: Int?) = this@asSyncApi.update(id, fields, baseRevision)
    override fun delete(id: Long, baseRevision: Int?) = this@asSyncApi.delete(id, baseRevision)
    override fun uploadPhoto(id: Long, file: File) = this@asSyncApi.uploadPhoto(id, file)
    override fun removePhoto(id: Long) = this@asSyncApi.removePhoto(id)
    override fun photo(id: Long, thumb: Boolean) = this@asSyncApi.photo(id, thumb)
}

/**
 * Two-way sync of one account:
 *  1. push: queued operations are sent in order. A 409 becomes a [Conflict]
 *     (the server version is shown, the user's version is kept aside), a
 *     refused change becomes a [SyncProblem]. Network and auth errors stop
 *     the sync and are thrown; the remaining operations stay queued.
 *  2. pull: changes since the last sync (or everything) are merged; items
 *     with operations still queued keep their local edits on top.
 *  3. thumbnails of new or changed pictures are downloaded for offline use.
 */
class SyncEngine(
    private val api: SyncApi,
    private val store: OfflineStore,
    private val photos: PhotoCache,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun sync(): SyncReport {
        val before = store.current
        val sent = push()
        val received = pull()
        downloadThumbnails()
        val after = store.current
        return SyncReport(
            sent = sent,
            received = received,
            newConflicts = (after.conflicts - before.conflicts.toSet()).size,
            newProblems = (after.problems.size - before.problems.size).coerceAtLeast(0),
        )
    }

    private fun push(): Int {
        var sent = 0
        while (true) {
            val op = store.current.pending.firstOrNull() ?: return sent
            try {
                execute(op)
                sent++
            } catch (e: ConflictException) {
                store.update { it.onConflict(op, e.current) }
            } catch (e: AuthException) {
                throw e
            } catch (e: ApiException) {
                if (e.status == 404) {
                    store.update { it.onGone(op) }
                } else if (e.status in 400..499 && e.status != 403 && e.status != 408 && e.status != 429) {
                    store.update { it.onRefused(op, e) }
                } else {
                    throw e // server error, access denied: retry later
                }
            }
        }
    }

    private fun execute(op: PendingOp) {
        when (op) {
            is PendingOp.Create -> {
                val created = api.create(op.fields)
                store.update { it.onCreated(op, created) }
            }
            is PendingOp.Update -> {
                val updated = api.update(op.itemId, op.fields, op.baseRevision)
                store.update { it.onApplied(op, updated) }
            }
            is PendingOp.Delete -> {
                api.delete(op.itemId, op.baseRevision)
                store.update { s -> s.copy(pending = s.pending.removeFirst(op)) }
            }
            is PendingOp.SetPhoto -> {
                val file = File(op.path)
                if (!file.exists()) {
                    store.update { s -> s.copy(pending = s.pending.removeFirst(op)) }
                    return
                }
                val updated = api.uploadPhoto(op.itemId, file)
                // the uploaded picture becomes the offline thumbnail right away
                runCatching { photos.putFile(updated.id, updated.revision, file) }
                store.update { it.onApplied(op, updated) }
                if (op.path !in store.current.pendingPhotoPaths()) file.delete()
            }
            is PendingOp.RemovePhoto -> {
                val updated = api.removePhoto(op.itemId)
                store.update { it.onApplied(op, updated) }
            }
        }
    }

    private fun pull(): Int {
        val changes = api.changes(store.current.lastServerTime)
        store.update { it.merge(changes, clock()) }
        return changes.items.size + changes.deleted.size
    }

    private fun downloadThumbnails() {
        val items = store.current.items
        for (item in items) {
            if (item.isLocal || !item.hasPhoto || item.localPhoto != null || photos.has(item.id, item.revision)) continue
            val bytes = api.photo(item.id, thumb = true) ?: continue
            photos.put(item.id, item.revision, bytes)
        }
        photos.prune(items)
    }
}

private fun List<PendingOp>.removeFirst(op: PendingOp): List<PendingOp> {
    val i = indexOf(op)
    return if (i < 0) this else toMutableList().also { it.removeAt(i) }
}

private fun StoreState.withServerItem(server: Item): StoreState {
    val ops = pending.filter { it.itemId == server.id }
    val shown = overlay(server, ops)
    val others = items.filter { it.id != server.id }
    return copy(items = if (shown == null) others else others + shown)
}

/** An operation succeeded: later operations on the item are now based on [server]. */
internal fun StoreState.onApplied(op: PendingOp, server: Item): StoreState {
    val remaining = pending.removeFirst(op).map { if (it.itemId == server.id) it.rebased(server.revision) else it }
    return copy(pending = remaining).withServerItem(server)
}

internal fun StoreState.onCreated(op: PendingOp.Create, server: Item): StoreState {
    val localId = op.itemId
    val remaining = pending.mapNotNull { queued ->
        when {
            queued == op -> null
            // edited again while it was being sent: send that edit as an update
            queued is PendingOp.Create && queued.itemId == localId ->
                PendingOp.Update(server.id, queued.fields, server.revision)
            queued.itemId == localId -> queued.withItemId(server.id).rebased(server.revision)
            else -> queued
        }
    }
    return copy(
        pending = remaining,
        items = items.filter { it.id != localId },
        idAliases = idAliases + (localId to server.id),
    ).withServerItem(server)
}

/** 409: show the server version, keep the user's version in a [Conflict]. */
internal fun StoreState.onConflict(op: PendingOp, current: Item): StoreState {
    val id = op.itemId
    val mine: ItemFields? = when (op) {
        is PendingOp.Delete -> null
        else -> pending.lastOrNull { it.itemId == id && it is PendingOp.Update }?.let { (it as PendingOp.Update).fields }
            ?: (op as? PendingOp.Update)?.fields
    }
    val remaining = pending.filterNot { it.itemId == id && (it is PendingOp.Update || it is PendingOp.Delete) }
        .map { if (it.itemId == id) it.rebased(current.revision) else it }
    val conflict = Conflict(id, mine, current)
    return copy(
        pending = remaining,
        conflicts = conflicts.filter { it.itemId != id } + conflict,
    ).withServerItem(current)
}

/** 404: the item was deleted on the server; local changes to it are dropped. */
internal fun StoreState.onGone(op: PendingOp): StoreState {
    val id = op.itemId
    val item = items.firstOrNull { it.id == id }
    val problem = if (op is PendingOp.Delete || item == null) null
        else SyncProblem(item.name, deletedOnServer = true)
    return copy(
        pending = pending.filter { it.itemId != id },
        items = items.filter { it.id != id },
        conflicts = conflicts.filter { it.itemId != id },
        problems = if (problem != null) problems + problem else problems,
    )
}

/** 4xx: the server refused the change; it is dropped and reported. */
internal fun StoreState.onRefused(op: PendingOp, e: ApiException): StoreState {
    val item = items.firstOrNull { it.id == op.itemId }
    val details = e.errors.values.joinToString(" ").ifBlank { e.message ?: "HTTP ${e.status}" }
    val problem = SyncProblem(item?.name ?: "#${op.itemId}", details)
    return if (op is PendingOp.Create) {
        // nothing else can be sent for an item that does not exist on the server
        copy(
            pending = pending.filter { it.itemId != op.itemId },
            items = items.filter { it.id != op.itemId },
            problems = problems + problem,
        )
    } else {
        copy(pending = pending.removeFirst(op), problems = problems + problem)
    }
}

/** Merges what the server sent; items with queued operations keep their local edits. */
internal fun StoreState.merge(changes: Changes, now: Long): StoreState {
    val queued = pending.groupBy { it.itemId }
    val byId = LinkedHashMap<Long, Item>()
    if (!changes.full) {
        items.forEach { byId[it.id] = it }
    } else {
        // full sync: keep only local items and items with queued changes
        items.filter { it.isLocal || queued.containsKey(it.id) }.forEach { byId[it.id] = it }
    }
    for (server in changes.items) {
        val ops = queued[server.id].orEmpty()
        val shown = overlay(server, ops)
        if (shown == null) byId.remove(server.id) else byId[server.id] = shown
    }
    var newPending = pending
    var newProblems = problems
    for (id in changes.deleted) {
        val local = byId.remove(id)
        if (queued.containsKey(id)) {
            newPending = newPending.filter { it.itemId != id }
            val onlyDelete = queued[id].orEmpty().all { it is PendingOp.Delete }
            if (local != null && !onlyDelete) newProblems = newProblems + SyncProblem(local.name, deletedOnServer = true)
        }
    }
    val alive = byId.keys
    return copy(
        items = byId.values.toList(),
        categories = changes.categories.ifEmpty { categories }.sortedWith(compareBy({ it.sortOrder }, { it.id })),
        pending = newPending,
        conflicts = conflicts.filter { it.itemId in alive },
        problems = newProblems,
        features = changes.features,
        lastServerTime = changes.serverTime,
        lastSyncAt = now,
    )
}
