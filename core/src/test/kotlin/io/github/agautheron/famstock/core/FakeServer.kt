package io.github.agautheron.famstock.core

import java.io.File

/** In-memory FamStock server with the same revision rules as the real one. */
class FakeServer : SyncApi {
    val items = linkedMapOf<Long, Item>()
    val tombstones = mutableMapOf<Long, Long>()
    val categories = mutableListOf(Category(1, "shoes", "Shoes"), Category(2, "ski", "Skis"))
    var time = 1000L
    private var nextId = 1L
    var offline = false
    val photos = mutableMapOf<Long, ByteArray>()
    val calls = mutableListOf<String>()

    private fun net(name: String) {
        if (offline) throw java.io.IOException("offline")
        calls += name
    }

    private fun validate(f: ItemFields) {
        val errors = buildMap {
            if (categories.none { it.key == f.category }) put("category", "Unknown category.")
            if (f.name.isBlank()) put("name", "The name is required.")
        }
        if (errors.isNotEmpty()) throw ApiException(400, "Invalid data", errors)
    }

    private fun find(id: Long) = items[id] ?: throw ApiException(404, "Item not found.")

    private fun check(item: Item, base: Int?) {
        if (base != null && base != item.revision) throw ConflictException(item, "modified")
    }

    private fun save(item: Item): Item {
        time++
        val saved = item.copy(revision = item.revision + 1, updatedAt = time)
        items[saved.id] = saved
        return saved
    }

    /** Simulates another device editing an item. */
    fun editElsewhere(id: Long, change: (Item) -> Item): Item = save(change(items.getValue(id)))

    fun deleteElsewhere(id: Long) {
        time++
        items.remove(id)
        tombstones[id] = time
    }

    override fun changes(since: Long?): Changes {
        net("changes")
        val now = ++time
        return if (since == null) {
            Changes(items.values.toList(), emptyList(), categories.toList(), serverTime = now, full = true)
        } else {
            Changes(
                items.values.filter { it.updatedAt >= since },
                tombstones.filterValues { it >= since }.keys.toList(),
                categories.toList(), serverTime = now, full = false,
            )
        }
    }

    override fun create(fields: ItemFields): Item {
        net("create")
        validate(fields)
        time++
        val item = Item(id = nextId++, category = fields.category, name = fields.name, revision = 1, createdAt = time, updatedAt = time)
            .withFields(fields)
        items[item.id] = item
        return item
    }

    override fun update(id: Long, fields: ItemFields, baseRevision: Int?): Item {
        net("update")
        val item = find(id)
        check(item, baseRevision)
        validate(fields)
        return save(item.withFields(fields))
    }

    override fun delete(id: Long, baseRevision: Int?): Item {
        net("delete")
        val item = find(id)
        check(item, baseRevision)
        items.remove(id)
        tombstones[id] = ++time
        return item
    }

    override fun uploadPhoto(id: Long, file: File): Item {
        net("uploadPhoto")
        val item = find(id)
        photos[id] = file.readBytes()
        return save(item.copy(hasPhoto = true))
    }

    override fun removePhoto(id: Long): Item {
        net("removePhoto")
        val item = find(id)
        photos.remove(id)
        return save(item.copy(hasPhoto = false))
    }

    override fun photo(id: Long, thumb: Boolean): ByteArray? {
        net("photo")
        return photos[id]
    }
}
