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
    /** Extra information recorded for the items of this category. */
    val fields: List<CategoryField> = emptyList(),
)

/** Types of the extra fields of a category. */
val FIELD_TYPES = listOf("text", "number", "date", "bool", "choice")

@Serializable
data class CategoryField(
    /** Stable identifier, assigned by the server (empty for a new field). */
    val key: String = "",
    val label: String,
    val type: String = "text",
    /** The allowed values of a "choice" field (list of choices). */
    val options: List<String> = emptyList(),
)

/**
 * Choices as typed in one text field, separated by commas or line breaks. Like the
 * server, drops the ones that only differ by letter case.
 */
fun parseOptions(text: String): List<String> =
    text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

/** Sent to change the extra fields of a category; a field left out is removed. */
@Serializable
data class CategoryFieldsUpdate(val fields: List<CategoryField>)

/** Sent to create a category (the server assigns the key). */
@Serializable
data class NewCategory(
    val name: String,
    val icon: String = "",
    val sizeLabel: String = "",
    val sizeHint: String = "",
    val fields: List<CategoryField> = emptyList(),
)

/**
 * An item lent to someone ([LENT]) or borrowed from someone ([BORROWED]).
 * Dates are `YYYY-MM-DD`; [returned] is null while the loan is in progress.
 */
@Serializable
data class Loan(
    val id: String,
    val direction: String = LENT,
    val person: String,
    val contact: String = "",
    val start: String,
    val due: String? = null,
    val returned: String? = null,
    val notes: String = "",
    /** Who recorded the loan (set by the server, receives the reminders). */
    val by: String? = null,
) {
    val isActive: Boolean get() = returned == null
    val isLent: Boolean get() = direction == LENT

    /** In progress and its return date is before [today] (`YYYY-MM-DD`). */
    fun isOverdue(today: String): Boolean = returned == null && due != null && due < today

    companion object {
        const val LENT = "lent"
        const val BORROWED = "borrowed"
    }
}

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
    /** Values of the category's extra fields, by field key ("1" for yes). */
    val extra: Map<String, String> = emptyMap(),
    /** Whole loan history, oldest first; at most one in progress. */
    val loans: List<Loan> = emptyList(),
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
    val extra: Map<String, String> = emptyMap(),
    val loans: List<Loan> = emptyList(),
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

    fun fields() = ItemFields(category, name, brand, owner, size, quantity, location, state, purchaseDate, price, notes, extra, loans)

    fun withFields(f: ItemFields) = copy(
        category = f.category, name = f.name, brand = f.brand, owner = f.owner, size = f.size,
        quantity = f.quantity, location = f.location, state = f.state, purchaseDate = f.purchaseDate,
        price = f.price, notes = f.notes, extra = f.extra, loans = f.loans,
    )

    /** The loan in progress, if any. */
    val activeLoan: Loan? get() = loans.lastOrNull { it.isActive }

    /** Borrowed from someone and already given back: no longer in the household. */
    val isGivenBack: Boolean
        get() = activeLoan == null && loans.lastOrNull()?.let { it.direction == Loan.BORROWED } == true
}

/** Loan filters of the inventory list. */
enum class LoanFilter { ALL, LENT, BORROWED, OVERDUE, GIVEN_BACK }

/** Whether [item] is shown with [filter]; given-back items only appear in their own filter. */
fun LoanFilter.matches(item: Item, today: String): Boolean {
    val loan = item.activeLoan
    return when (this) {
        LoanFilter.ALL -> !item.isGivenBack
        LoanFilter.LENT -> loan?.isLent == true
        LoanFilter.BORROWED -> loan != null && !loan.isLent
        LoanFilter.OVERDUE -> loan?.isOverdue(today) == true
        LoanFilter.GIVEN_BACK -> item.isGivenBack
    }
}

/** People already entered in loans, most recent first, with their last contact. */
fun knownPeople(items: List<Item>): List<Pair<String, String>> =
    items.flatMap { it.loans }
        .sortedByDescending { it.start }
        .distinctBy { it.person.lowercase() }
        .map { it.person to it.contact }

/** Answer of `GET items?since=`. */
@Serializable
data class Changes(
    val items: List<Item> = emptyList(),
    val deleted: List<Long> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** Optional API parts the server supports (empty before Stock 1.2). */
    val features: List<String> = emptyList(),
    val serverTime: Long,
    val full: Boolean,
)

/** Values of the server's `features`. */
object Features {
    const val CREATE_CATEGORIES = "create-categories"
    const val FIELDS = "fields"
    const val LOANS = "loans"
    const val CHOICE_FIELDS = "choice-fields"

    /** Only announced to administrators (Stock 1.4). */
    const val EDIT_CATEGORIES = "edit-categories"
}

/** Columns the inventory can be sorted on. */
enum class SortKey { NAME, OWNER, SIZE, CATEGORY, LOCATION, STATE, PURCHASE_DATE, PRICE, UPDATED }

private val STATE_ORDER = listOf("new", "good", "used", "worn", "to_give")

/**
 * "10" after "9", "M" after "L" only by letters, accents and case ignored: the order
 * people expect for names and sizes.
 */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("""\d+|\D+""")
    private fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

    override fun compare(a: String, b: String): Int {
        val ca = chunk.findAll(fold(a)).map { it.value }.toList()
        val cb = chunk.findAll(fold(b)).map { it.value }.toList()
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val nx = x.toBigIntegerOrNull()
            val ny = y.toBigIntegerOrNull()
            val r = if (nx != null && ny != null) nx.compareTo(ny) else x.compareTo(y)
            if (r != 0) return r
        }
        return ca.size.compareTo(cb.size)
    }
}

/**
 * Items sorted on [key]; empty values always come last, ties are ordered by name.
 * [categoryOrder] is the order of the category tabs.
 */
fun List<Item>.sortedFor(key: SortKey, descending: Boolean, categoryOrder: List<String> = emptyList()): List<Item> {
    fun text(item: Item): String? = when (key) {
        SortKey.NAME -> item.name
        SortKey.OWNER -> item.owner
        SortKey.SIZE -> item.size
        SortKey.LOCATION -> item.location
        SortKey.PURCHASE_DATE -> item.purchaseDate
        else -> null
    }?.takeIf { it.isNotBlank() }

    fun number(item: Item): Double? = when (key) {
        SortKey.CATEGORY -> categoryOrder.indexOf(item.category).let { if (it < 0) categoryOrder.size else it }.toDouble()
        SortKey.STATE -> STATE_ORDER.indexOf(item.state).toDouble()
        SortKey.PRICE -> item.price
        SortKey.UPDATED -> item.updatedAt.toDouble()
        else -> null
    }

    val numeric = key in setOf(SortKey.CATEGORY, SortKey.STATE, SortKey.PRICE, SortKey.UPDATED)
    val byValue = Comparator<Item> { a, b ->
        if (numeric) {
            val x = number(a)
            val y = number(b)
            when {
                x == null && y == null -> 0
                x == null -> 1
                y == null -> -1
                else -> (if (descending) y.compareTo(x) else x.compareTo(y))
            }
        } else {
            val x = text(a)
            val y = text(b)
            when {
                x == null && y == null -> 0
                x == null -> 1
                y == null -> -1
                else -> if (descending) NaturalOrder.compare(y, x) else NaturalOrder.compare(x, y)
            }
        }
    }
    return sortedWith(byValue.thenComparing({ it.name }, NaturalOrder).thenComparing { it: Item -> it.id })
}

/** True when the item has every wanted value of the category's choice fields (key -> option). */
fun Item.matchesChoices(choices: Map<String, String>): Boolean =
    choices.all { (key, wanted) -> wanted.isEmpty() || extra[key] == wanted }

/** `famstock` entry of the server capabilities. */
@Serializable
data class FamStockCapability(
    val version: String = "",
    val apiVersion: Int = 0,
    val features: List<String> = emptyList(),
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
    /** What the server supports, from the last pull (see [Features]). */
    val features: List<String> = emptyList(),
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
    fun supports(feature: String): Boolean = feature in features
    fun resolveId(id: Long): Long = idAliases[id] ?: id
    fun item(id: Long): Item? = resolveId(id).let { real -> items.firstOrNull { it.id == real } }
    fun category(key: String): Category? = categories.firstOrNull { it.key == key }
    fun hasPending(id: Long): Boolean = pending.any { it.itemId == id }
    fun conflictFor(id: Long): Conflict? = resolveId(id).let { real -> conflicts.firstOrNull { it.itemId == real } }
}

/** Starts a loan; refused (returns null) while another one is in progress or without a name. */
fun List<Loan>.startLoan(
    direction: String,
    person: String,
    start: String,
    due: String? = null,
    contact: String = "",
    notes: String = "",
    id: String = newLoanId(),
): List<Loan>? {
    if (any { it.isActive } || person.isBlank()) return null
    if (due != null && due < start) return null
    return this + Loan(id, direction, person.trim(), contact.trim(), start, due, null, notes.trim())
}

/** Marks the loan in progress as returned on [date]. */
fun List<Loan>.endLoan(date: String): List<Loan> =
    map { if (it.isActive) it.copy(returned = maxOf(date, it.start)) else it }

/** Changes the expected return date of the loan in progress (null removes it). */
fun List<Loan>.changeDue(due: String?): List<Loan> =
    map { if (it.isActive && (due == null || due >= it.start)) it.copy(due = due) else it }

private val loanIdChars = ('a'..'z') + ('0'..'9')

fun newLoanId(): String = (1..16).map { loanIdChars.random() }.joinToString("")

/** A loan whose return date has passed, to remind the person who recorded it. */
data class Reminder(val item: Item, val loan: Loan) {
    /** Changes when the loan is extended, so a new reminder is sent if it is late again. */
    val key: String get() = "${item.id}/${loan.id}@${loan.due}"
}

/** Overdue loans recorded by [user] (or not yet sent to the server, so recorded here). */
fun StoreState.overdueReminders(user: String, today: String): List<Reminder> =
    items.mapNotNull { item ->
        item.activeLoan
            ?.takeIf { it.isOverdue(today) && (it.by == null || it.by.equals(user, ignoreCase = true)) }
            ?.let { Reminder(item, it) }
    }
