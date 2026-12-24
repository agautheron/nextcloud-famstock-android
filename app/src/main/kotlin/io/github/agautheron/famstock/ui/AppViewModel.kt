package io.github.agautheron.famstock.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.ApiException
import io.github.agautheron.famstock.core.Category
import io.github.agautheron.famstock.core.CategoryField
import io.github.agautheron.famstock.core.Conflict
import io.github.agautheron.famstock.core.Credentials
import io.github.agautheron.famstock.core.FamStockApi
import io.github.agautheron.famstock.core.ItemFields
import io.github.agautheron.famstock.core.ItemLinks
import io.github.agautheron.famstock.core.LoginFlow
import io.github.agautheron.famstock.core.NewCategory
import io.github.agautheron.famstock.core.ServerLogin
import io.github.agautheron.famstock.core.StoreState
import io.github.agautheron.famstock.core.addCategory
import io.github.agautheron.famstock.core.createItem
import io.github.agautheron.famstock.core.deleteItem
import io.github.agautheron.famstock.core.dismissProblems
import io.github.agautheron.famstock.core.keepMine
import io.github.agautheron.famstock.core.keepTheirs
import io.github.agautheron.famstock.core.normalizeServerUrl
import io.github.agautheron.famstock.core.removePhoto
import io.github.agautheron.famstock.core.setPhoto
import io.github.agautheron.famstock.core.updateItem
import io.github.agautheron.famstock.data.Account
import io.github.agautheron.famstock.data.AccountList
import io.github.agautheron.famstock.data.LoanReminders
import io.github.agautheron.famstock.data.SyncStatus
import io.github.agautheron.famstock.data.SyncWorker
import io.github.agautheron.famstock.data.importPhoto
import io.github.agautheron.famstock.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Inventory : Screen
    data class Edit(val itemId: Long?, val category: String? = null) : Screen
    data object AddAccount : Screen
}

sealed interface LoginState {
    data object Idle : LoginState
    data object Working : LoginState
    data class Waiting(val loginUrl: String) : LoginState
    data class Failed(@StringRes val message: Int) : LoginState
}

sealed interface PhotoChange {
    data object None : PhotoChange
    data class New(val path: String) : PhotoChange
    data object Removed : PhotoChange
}

data class UiMessage(@StringRes val text: Int, val arg: String? = null)

/** What the UI needs to load server pictures of the current account. */
data class PhotoAccess(val headers: Map<String, String>, private val api: FamStockApi) {
    fun url(itemId: Long, revision: Int, thumb: Boolean): String =
        api.photoUrl(itemId, thumb) + (if (thumb) "&" else "?") + "rev=$revision"
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph

    val accounts: StateFlow<AccountList> = graph.accounts.state

    val account: StateFlow<Account?> = accounts.map { it.current }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, accounts.value.current)

    val store: StateFlow<StoreState> = account.flatMapLatest { a -> if (a == null) flowOf(StoreState()) else graph.store(a.id).state }
        .stateIn(viewModelScope, SharingStarted.Eagerly, accounts.value.current?.let { graph.store(it.id).current } ?: StoreState())

    val syncStatus: StateFlow<SyncStatus> = combine(account, graph.sync.status) { a, all -> a?.let { all[it.id] } ?: SyncStatus.Idle }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SyncStatus.Idle)

    val photoAccess: StateFlow<PhotoAccess?> = account.map { a ->
        a?.let { runCatching { graph.api(it) }.getOrNull() }?.let { PhotoAccess(it.headers, it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages

    /** Emitted when a loan with a return date is saved: time to ask for the notification permission. */
    private val _askNotifications = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val askNotifications: SharedFlow<Unit> = _askNotifications

    var screen by mutableStateOf<Screen>(if (accounts.value.current == null) Screen.AddAccount else Screen.Inventory)
        private set
    private val backStack = ArrayDeque<Screen>()
    val canGoBack: Boolean get() = backStack.isNotEmpty()

    var login by mutableStateOf<LoginState>(LoginState.Idle)
        private set
    private var loginJob: Job? = null

    init {
        refresh()
    }

    fun thumbFile(itemId: Long, revision: Int): File? =
        account.value?.let { graph.photoCache(it.id).file(itemId, revision) }?.takeIf { it.exists() }

    // ------------------------------------------------------------ navigation

    fun navigate(to: Screen) {
        backStack.addLast(screen)
        screen = to
    }

    fun back(): Boolean {
        if (screen == Screen.AddAccount) cancelLogin()
        screen = backStack.removeLastOrNull() ?: return false
        return true
    }

    private fun message(@StringRes text: Int, arg: String? = null) {
        _messages.tryEmit(UiMessage(text, arg))
    }

    // ------------------------------------------------------------ accounts and sync

    fun refresh() {
        val a = account.value ?: return
        graph.scope.launch { graph.sync.sync(a) }
    }

    private fun syncAfterEdit() {
        SyncWorker.syncSoon(getApplication())
        refresh()
    }

    fun selectAccount(id: String) {
        graph.accounts.select(id)
        backStack.clear()
        screen = Screen.Inventory
        refresh()
    }

    fun removeAccount(target: Account) {
        graph.scope.launch {
            runCatching { graph.api(target).revokeAppPassword() }
            graph.accounts.remove(target.id)
            graph.deleteAccountData(target.id)
            LoanReminders.forget(getApplication(), target.id)
        }.invokeOnCompletion {
            viewModelScope.launch {
                if (graph.accounts.state.value.accounts.isEmpty()) {
                    backStack.clear()
                    screen = Screen.AddAccount
                } else {
                    refresh()
                }
            }
        }
    }

    fun startLogin(serverInput: String) {
        if (serverInput.isBlank()) return
        loginJob?.cancel()
        loginJob = viewModelScope.launch {
            login = LoginState.Working
            val flow = LoginFlow(graph.http)
            val start = withContext(Dispatchers.IO) { runCatching { flow.start(normalizeServerUrl(serverInput)) } }
                .getOrElse {
                    login = LoginState.Failed(if (it is ApiException) R.string.login_not_nextcloud else R.string.login_unreachable)
                    return@launch
                }
            login = LoginState.Waiting(start.login)
            val deadline = System.currentTimeMillis() + 20 * 60_000
            var credentials: Credentials? = null
            while (credentials == null) {
                delay(2_000)
                if (System.currentTimeMillis() > deadline) {
                    login = LoginState.Failed(R.string.login_timeout)
                    return@launch
                }
                credentials = withContext(Dispatchers.IO) { runCatching { flow.poll(start) }.getOrNull() }
            }
            login = LoginState.Working
            finishLogin(credentials)
        }
    }

    private suspend fun finishLogin(credentials: Credentials) {
        val api = FamStockApi(ServerLogin(credentials.server, credentials.loginName, credentials.appPassword), graph.http)
        val capability = withContext(Dispatchers.IO) { runCatching { api.capability() } }
        val failure = when {
            capability.isFailure -> R.string.login_unreachable
            capability.getOrNull() == null -> R.string.login_app_missing
            capability.getOrNull()?.access != true -> R.string.login_no_access
            else -> null
        }
        if (failure != null) {
            withContext(Dispatchers.IO) { runCatching { api.revokeAppPassword() } }
            login = LoginState.Failed(failure)
            return
        }
        val name = withContext(Dispatchers.IO) { runCatching { api.displayName() }.getOrNull() }
        val added = graph.accounts.add(credentials, name?.takeIf { it.isNotBlank() } ?: credentials.loginName)
        login = LoginState.Idle
        backStack.clear()
        screen = Screen.Inventory
        graph.scope.launch { graph.sync.sync(added) }
    }

    fun cancelLogin() {
        loginJob?.cancel()
        login = LoginState.Idle
    }

    // ------------------------------------------------------------ categories

    /** Creating a category needs the server (it assigns the key); [onDone] gets it, or null on failure. */
    fun createCategory(category: NewCategory, onDone: (Category?) -> Unit) {
        val a = account.value ?: return onDone(null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { graph.api(a).createCategory(category) } }
            result.onSuccess { created ->
                graph.store(a.id).update { it.addCategory(created) }
                message(R.string.category_created, created.name)
            }.onFailure { e ->
                if (e is ApiException && e.status in 400..499) {
                    message(R.string.category_refused, e.errors.values.firstOrNull() ?: e.message)
                } else {
                    message(R.string.category_offline)
                }
            }
            onDone(result.getOrNull())
        }
    }

    /**
     * Current version of a category, read from the server: its fields are saved as a whole,
     * so editing an old copy could undo someone else's change. [onDone] gets null on failure.
     */
    fun loadCategory(key: String, onDone: (Category?) -> Unit) = categoryCall(onDone) { api ->
        api.categories().firstOrNull { it.key == key } ?: throw ApiException(404, key)
    }

    /** Saves the extra fields of a category (administrators); [onDone] gets it, or null on failure. */
    fun saveCategoryFields(category: Category, fields: List<CategoryField>, onDone: (Category?) -> Unit) =
        categoryCall(
            { saved ->
                if (saved != null) message(R.string.category_saved, saved.name)
                onDone(saved)
            },
        ) { it.updateCategoryFields(category.id, fields) }

    private fun categoryCall(onDone: (Category?) -> Unit, call: (FamStockApi) -> Category) {
        val a = account.value ?: return onDone(null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { call(graph.api(a)) } }
            result.onSuccess { category -> graph.store(a.id).update { it.addCategory(category) } }
                .onFailure { e ->
                    if (e is ApiException && e.status in 400..499) {
                        message(R.string.category_not_changed, e.errors.values.firstOrNull() ?: e.message)
                    } else {
                        message(R.string.category_edit_offline)
                    }
                }
            onDone(result.getOrNull())
        }
    }

    // ------------------------------------------------------------ items

    private fun edit(transform: (StoreState) -> StoreState) {
        val a = account.value ?: return
        graph.store(a.id).update(transform)
        syncAfterEdit()
    }

    fun saveItem(id: Long?, fields: ItemFields, photo: PhotoChange) {
        if (fields.loans.any { it.isActive && it.due != null }) _askNotifications.tryEmit(Unit)
        if (id == null) {
            edit { it.createItem(fields, (photo as? PhotoChange.New)?.path, System.currentTimeMillis()).first }
        } else {
            edit { state ->
                var next = if (state.item(id)?.fields() != fields) state.updateItem(id, fields) else state
                next = when (photo) {
                    is PhotoChange.New -> next.setPhoto(id, photo.path)
                    PhotoChange.Removed -> next.removePhoto(id)
                    PhotoChange.None -> next
                }
                next
            }
        }
        back()
    }

    fun deleteItem(id: Long) {
        edit { it.deleteItem(id) }
        back()
    }

    fun keepMine(conflict: Conflict) {
        edit { it.keepMine(conflict) }
        back()
    }

    fun keepTheirs(conflict: Conflict) {
        edit { it.keepTheirs(conflict) }
        back()
    }

    fun dismissProblems() {
        val a = account.value ?: return
        graph.store(a.id).update { it.dismissProblems() }
    }

    /** Imports a picture into the account folder; [onReady] gets its path. */
    fun importPicture(uri: Uri, onReady: (String) -> Unit) {
        val a = account.value ?: return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { importPhoto(getApplication(), uri, graph.pendingPhotoDir(a.id)) }
            if (file == null) message(R.string.photo_unreadable) else onReady(file.path)
        }
    }

    // ------------------------------------------------------------ QR codes

    fun itemLink(itemId: Long): String? = account.value?.let { ItemLinks.build(it.server, itemId) }

    fun openScanned(text: String?) {
        if (text.isNullOrBlank()) return
        val link = ItemLinks.parse(text) ?: return message(R.string.qr_not_famstock)
        val list = accounts.value
        val target = list.current?.takeIf { ItemLinks.sameServer(it.server, link.server) }
            ?: list.accounts.firstOrNull { ItemLinks.sameServer(it.server, link.server) }
            ?: return message(R.string.qr_unknown_server, link.server.substringAfter("://"))
        if (target.id != list.current?.id) selectAccount(target.id)
        if (graph.store(target.id).current.item(link.itemId) == null) {
            message(R.string.qr_item_not_found)
            refresh()
            return
        }
        navigate(Screen.Edit(link.itemId))
    }
}
