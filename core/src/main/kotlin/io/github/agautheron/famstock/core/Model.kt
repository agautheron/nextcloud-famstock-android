package io.github.agautheron.famstock.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** JSON settings shared by the API client and the offline store. */
val FamStockJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

/** Item conditions, in the order the server and the UI use. */
val ITEM_STATES = listOf("new", "good", "used", "worn", "to_give")

@Serializable
data class Category(
    val id: Long = 0,
    val key: String,
    val name: String,
    val icon: String = "",
    val sizeLabel: String = "",
    val sizeHint: String = "",
    val sortOrder: Int = 0,
)

/** The fields a user edits; sent as-is to the server on create and update. */
@Serializable
data class ItemFields(
    val category: String,
    val name: String,
    val brand: String = "",
    val owner: String = "",
    val size: String = "",
    val quantity: Int = 1,
    val location: String = "",
    val state: String = "good",
    val purchaseDate: String? = null,
    val price: Double? = null,
    val notes: String = "",
)

@Serializable
data class Item(
    val id: Long,
    val category: String,
    val name: String,
    val brand: String = "",
    val owner: String = "",
    val size: String = "",
    val quantity: Int = 1,
    val location: String = "",
    val state: String = "good",
    val purchaseDate: String? = null,
    val price: Double? = null,
    val notes: String = "",
    val hasPhoto: Boolean = false,
    val createdBy: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val revision: Int = 0,
    /** Client only: picture taken on this device and not uploaded yet. */
    val localPhoto: String? = null,
) {
    /** Created on this device and not sent to the server yet. */
    val isLocal: Boolean get() = id < 0

    fun fields() = ItemFields(category, name, brand, owner, size, quantity, location, state, purchaseDate, price, notes)

    fun withFields(f: ItemFields) = copy(
        category = f.category, name = f.name, brand = f.brand, owner = f.owner, size = f.size,
        quantity = f.quantity, location = f.location, state = f.state, purchaseDate = f.purchaseDate,
        price = f.price, notes = f.notes,
    )
}

/** Answer of `GET items?since=`. */
@Serializable
data class Changes(
    val items: List<Item> = emptyList(),
    val deleted: List<Long> = emptyList(),
    val categories: List<Category> = emptyList(),
    val serverTime: Long,
    val full: Boolean,
)

/** `famstock` entry of the server capabilities. */
@Serializable
data class FamStockCapability(
    val version: String = "",
    val apiVersion: Int = 0,
    val access: Boolean = false,
)

/** Result of a successful Login Flow v2. */
@Serializable
data class Credentials(
    val server: String,
    val loginName: String,
    val appPassword: String,
)

/** A change made offline, waiting to be sent to the server. */
@Serializable
sealed class PendingOp {
    abstract val itemId: Long

    @Serializable @SerialName("create")
    data class Create(override val itemId: Long, val fields: ItemFields) : PendingOp()

    @Serializable @SerialName("update")
    data class Update(override val itemId: Long, val fields: ItemFields, val baseRevision: Int) : PendingOp()

    @Serializable @SerialName("delete")
    data class Delete(override val itemId: Long, val baseRevision: Int) : PendingOp()

    @Serializable @SerialName("setPhoto")
    data class SetPhoto(override val itemId: Long, val path: String) : PendingOp()

    @Serializable @SerialName("removePhoto")
    data class RemovePhoto(override val itemId: Long) : PendingOp()

    fun withItemId(id: Long): PendingOp = when (this) {
        is Create -> copy(itemId = id)
        is Update -> copy(itemId = id)
        is Delete -> copy(itemId = id)
        is SetPhoto -> copy(itemId = id)
        is RemovePhoto -> copy(itemId = id)
    }

    fun rebased(revision: Int): PendingOp = when (this) {
        is Update -> copy(baseRevision = revision)
        is Delete -> copy(baseRevision = revision)
        else -> this
    }
}

/**
 * Someone else changed the item while this device had unsent changes.
 * [mine] is null when this device deleted the item.
 */
@Serializable
data class Conflict(
    val itemId: Long,
    val mine: ItemFields?,
    val theirs: Item,
)

/** A change the server refused (validation error) or that could not apply (item deleted meanwhile). */
@Serializable
data class SyncProblem(
    val itemName: String,
    val message: String = "",
    val deletedOnServer: Boolean = false,
)

/** Everything stored on the device for one account. */
@Serializable
data class StoreState(
    val items: List<Item> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** `serverTime` of the last pull, sent back as `since`. */
    val lastServerTime: Long? = null,
    /** Device time (ms) of the last successful sync. */
    val lastSyncAt: Long? = null,
    val pending: List<PendingOp> = emptyList(),
    val conflicts: List<Conflict> = emptyList(),
    val problems: List<SyncProblem> = emptyList(),
    val nextLocalId: Long = -1,
    /** Local id -> server id, so screens opened on a local item keep working. */
    val idAliases: Map<Long, Long> = emptyMap(),
) {
    fun resolveId(id: Long): Long = idAliases[id] ?: id
    fun item(id: Long): Item? = resolveId(id).let { real -> items.firstOrNull { it.id == real } }
    fun category(key: String): Category? = categories.firstOrNull { it.key == key }
    fun hasPending(id: Long): Boolean = pending.any { it.itemId == id }
    fun conflictFor(id: Long): Conflict? = resolveId(id).let { real -> conflicts.firstOrNull { it.itemId == real } }
}
