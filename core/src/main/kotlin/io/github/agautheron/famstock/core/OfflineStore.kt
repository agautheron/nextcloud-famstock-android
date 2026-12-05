package io.github.agautheron.famstock.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * The device copy of one account's inventory, kept in a JSON file.
 * Every change goes through [update], which writes the file atomically.
 */
class OfflineStore(private val file: File) {
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<StoreState> = _state.asStateFlow()

    val current: StoreState get() = _state.value

    private fun load(): StoreState = runCatching {
        if (file.exists()) FamStockJson.decodeFromString<StoreState>(file.readText()) else StoreState()
    }.getOrElse { StoreState() }

    /** Applies [transform] and saves the result; returns the new state. */
    fun update(transform: (StoreState) -> StoreState): StoreState = synchronized(lock) {
        val next = transform(_state.value)
        if (next != _state.value) {
            save(next)
            _state.value = next
        }
        next
    }

    private fun save(state: StoreState) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(FamStockJson.encodeToString(StoreState.serializer(), state))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

/** Thumbnails of server pictures, one file per item revision. */
class PhotoCache(private val dir: File) {
    fun file(itemId: Long, revision: Int) = File(dir, "$itemId-$revision.jpg")

    fun has(itemId: Long, revision: Int) = file(itemId, revision).exists()

    fun put(itemId: Long, revision: Int, bytes: ByteArray) {
        dir.mkdirs()
        removeOthers(itemId, keep = revision)
        file(itemId, revision).writeBytes(bytes)
    }

    fun putFile(itemId: Long, revision: Int, source: File) {
        dir.mkdirs()
        removeOthers(itemId, keep = revision)
        source.copyTo(file(itemId, revision), overwrite = true)
    }

    private fun removeOthers(itemId: Long, keep: Int) {
        dir.listFiles { f -> f.name.startsWith("$itemId-") && f.name != "$itemId-$keep.jpg" }?.forEach { it.delete() }
    }

    /** Deletes the thumbnails of items that are gone or have no picture any more. */
    fun prune(items: List<Item>) {
        val wanted = items.filter { it.hasPhoto && !it.isLocal }.map { "${it.id}-${it.revision}.jpg" }.toSet()
        dir.listFiles()?.forEach { if (it.name !in wanted) it.delete() }
    }
}
