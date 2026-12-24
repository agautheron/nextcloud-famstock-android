@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.agautheron.famstock.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.Features
import io.github.agautheron.famstock.core.CategoryField
import io.github.agautheron.famstock.core.Item
import io.github.agautheron.famstock.core.LoanFilter
import io.github.agautheron.famstock.core.SortKey
import io.github.agautheron.famstock.core.matches
import io.github.agautheron.famstock.core.matchesChoices
import io.github.agautheron.famstock.core.sortedFor
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import io.github.agautheron.famstock.core.StoreState
import io.github.agautheron.famstock.data.Account
import io.github.agautheron.famstock.data.SyncStatus

@Composable
fun InventoryScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val state by vm.store.collectAsStateWithLifecycle()
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val access by vm.photoAccess.collectAsStateWithLifecycle()

    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var owner by rememberSaveable { mutableStateOf<String?>(null) }
    var loanFilter by rememberSaveable { mutableStateOf(LoanFilter.ALL) }
    var choices by rememberJsonSaveable(MapSerializer(String.serializer(), String.serializer())) { emptyMap() }
    val prefs = ViewPrefs.rememberPrefs()
    var listView by remember { mutableStateOf(prefs.listView) }
    var sortKey by remember { mutableStateOf(prefs.sort) }
    var sortDesc by remember { mutableStateOf(prefs.descending) }
    val savePrefs = { prefs.save(listView, sortKey, sortDesc) }
    var confirmLogout by remember { mutableStateOf<Account?>(null) }
    var newCategory by remember { mutableStateOf(false) }
    var editFields by remember { mutableStateOf<String?>(null) } // key of the category
    val today = remember { todayIso() }

    val scanPrompt = stringResource(R.string.scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result -> vm.openScanned(result.contents) }

    val running = status == SyncStatus.Running
    val owners = remember(state.items) { state.items.map { it.owner }.filter { it.isNotBlank() }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER) }
    val showLoans = state.supports(Features.LOANS) || state.items.any { it.loans.isNotEmpty() }
    val overdue = remember(state.items) { state.items.count { LoanFilter.OVERDUE.matches(it, today) } }
    val choiceFields = state.categories.firstOrNull { it.key == category }?.fields.orEmpty().filter { it.type == "choice" }
    val shown = remember(state.items, state.categories, category, query, owner, loanFilter, choices, sortKey, sortDesc) {
        val q = query.trim().lowercase()
        state.items
            .filter { category == null || it.category == category }
            .filter { owner == null || it.owner == owner }
            .filter { loanFilter.matches(it, today) }
            .filter { i ->
                q.isEmpty() || (listOf(i.name, i.brand, i.owner, i.size, i.location, i.notes) + i.extra.values + i.loans.map { it.person })
                    .any { f -> f.lowercase().contains(q) }
            }
            .filter { it.matchesChoices(choices) }
            .sortedFor(sortKey, sortDesc, state.categories.map { it.key })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AccountSwitcher(
                        current = account,
                        all = accounts.accounts,
                        onSelect = vm::selectAccount,
                        onAdd = { vm.navigate(Screen.AddAccount) },
                        onLogout = { confirmLogout = it },
                    )
                },
                actions = {
                    IconButton(onClick = {
                        scanner.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt(scanPrompt)
                                .setBeepEnabled(false)
                                .setOrientationLocked(false),
                        )
                    }) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = stringResource(R.string.scan_label))
                    }
                    if (running) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = vm::refresh) {
                            Icon(Icons.Filled.Sync, contentDescription = stringResource(R.string.sync_now))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { vm.navigate(Screen.Edit(null, category)) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_item))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(isRefreshing = running, onRefresh = vm::refresh, modifier = Modifier.padding(padding).fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 88.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    StatusPanel(state, status, onOpen = { vm.navigate(Screen.Edit(it)) }, onRelogin = { vm.navigate(Screen.AddAccount) }, onDismissProblems = vm::dismissProblems)
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = category == null,
                                onClick = { category = null; choices = emptyMap() },
                                label = { Text("📦 " + stringResource(R.string.all) + " · " + state.items.size) },
                            )
                        }
                        items(state.categories, key = { it.key }) { c ->
                            FilterChip(
                                selected = category == c.key,
                                onClick = { category = c.key; choices = emptyMap() },
                                label = { Text(categoryTitle(c.icon, c.name) + " · " + state.items.count { it.category == c.key }) },
                            )
                        }
                        if (state.supports(Features.CREATE_CATEGORIES)) {
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { newCategory = true },
                                    label = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.category_new), modifier = Modifier.size(18.dp)) },
                                )
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            placeholder = { Text(stringResource(R.string.search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            OwnerFilter(owners, owner) { owner = it }
                            if (showLoans) LoanFilterChip(loanFilter, overdue) { loanFilter = it }
                            choiceFields.forEach { field ->
                                ChoiceFilter(field, choices[field.key]) { choices = if (it == null) choices - field.key else choices + (field.key to it) }
                            }
                            category?.takeIf { state.supports(Features.EDIT_CATEGORIES) }?.let { key ->
                                IconButton(onClick = { editFields = key }) {
                                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.category_edit))
                                }
                            }
                            SortChip(sortKey) { sortKey = it; savePrefs() }
                            IconButton(onClick = { sortDesc = !sortDesc; savePrefs() }) {
                                Icon(
                                    if (sortDesc) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                                    contentDescription = stringResource(if (sortDesc) R.string.sort_descending else R.string.sort_ascending),
                                )
                            }
                            IconButton(onClick = { listView = !listView; savePrefs() }) {
                                Icon(
                                    if (listView) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList,
                                    contentDescription = stringResource(if (listView) R.string.view_cards else R.string.view_list),
                                )
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(if (state.items.isEmpty()) R.string.empty_inventory else R.string.no_match),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp),
                        )
                    }
                }
                if (listView) {
                    items(shown, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { item ->
                        ItemRow(
                            item = item,
                            icon = state.category(item.category)?.icon.orEmpty(),
                            choiceFields = choiceFields,
                            sortKey = sortKey,
                            categoryName = state.category(item.category)?.name.orEmpty(),
                            pending = state.hasPending(item.id) || state.conflictFor(item.id) != null,
                            thumb = vm.thumbFile(item.id, item.revision),
                            access = access,
                            today = today,
                            onClick = { vm.navigate(Screen.Edit(item.id)) },
                        )
                    }
                } else items(shown, key = { it.id }) { item ->
                    ItemCard(
                        item = item,
                        icon = state.category(item.category)?.icon.orEmpty(),
                        pending = state.hasPending(item.id),
                        conflict = state.conflictFor(item.id) != null,
                        thumb = vm.thumbFile(item.id, item.revision),
                        access = access,
                        today = today,
                        onClick = { vm.navigate(Screen.Edit(item.id)) },
                    )
                }
            }
        }
    }

    if (newCategory) {
        CategoryDialog(vm, onDismiss = { newCategory = false }) { created ->
            newCategory = false
            category = created.key
        }
    }

    editFields?.let { key ->
        CategoryFieldsDialog(vm, key, onDismiss = { editFields = null }, onSaved = {
            editFields = null
            choices = emptyMap() // the chosen filter may no longer exist
        })
    }

    confirmLogout?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmLogout = null },
            title = { Text(stringResource(R.string.logout_title)) },
            text = { Text(stringResource(R.string.logout_text, target.displayName, target.host)) },
            confirmButton = {
                TextButton(onClick = { confirmLogout = null; vm.removeAccount(target) }) { Text(stringResource(R.string.logout)) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AccountSwitcher(
    current: Account?,
    all: List<Account>,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    onLogout: (Account) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { open = true }) {
            Column {
                Text(stringResource(R.string.inventory_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current != null) {
                    Text(
                        "${current.displayName} · ${current.host}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.accounts))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            all.forEach { a ->
                DropdownMenuItem(
                    text = { Text("${a.displayName}\n${a.host}") },
                    leadingIcon = { if (a.id == current?.id) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { open = false; onSelect(a.id) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_account)) },
                leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                onClick = { open = false; onAdd() },
            )
            if (current != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.logout)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                    onClick = { open = false; onLogout(current) },
                )
            }
        }
    }
}

@Composable
private fun OwnerFilter(owners: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    if (owners.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(selected ?: stringResource(R.string.everyone), maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.everyone)) }, onClick = { open = false; onSelect(null) })
            owners.forEach { o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(o) })
            }
        }
    }
}

@Composable
private fun loanFilterLabel(filter: LoanFilter, overdue: Int): String = when (filter) {
    LoanFilter.ALL -> stringResource(R.string.loans_all)
    LoanFilter.LENT -> stringResource(R.string.loans_lent)
    LoanFilter.BORROWED -> stringResource(R.string.loans_borrowed)
    LoanFilter.OVERDUE -> if (overdue > 0) stringResource(R.string.loans_overdue_count, overdue) else stringResource(R.string.loans_overdue)
    LoanFilter.GIVEN_BACK -> stringResource(R.string.loans_given_back)
}

@Composable
private fun LoanFilterChip(selected: LoanFilter, overdue: Int, onSelect: (LoanFilter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != LoanFilter.ALL,
            onClick = { open = true },
            label = { Text(loanFilterLabel(selected, overdue), maxLines = 1, color = if (selected == LoanFilter.ALL && overdue > 0) OverdueColor else Color.Unspecified) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LoanFilter.entries.forEach { f ->
                DropdownMenuItem(text = { Text(loanFilterLabel(f, overdue)) }, onClick = { open = false; onSelect(f) })
            }
        }
    }
}

@Composable
private fun StatusPanel(
    state: StoreState,
    status: SyncStatus,
    onOpen: (Long) -> Unit,
    onRelogin: () -> Unit,
    onDismissProblems: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        if (status is SyncStatus.Failed) {
            val text = when (status.reason) {
                SyncStatus.Reason.OFFLINE -> stringResource(R.string.status_offline)
                SyncStatus.Reason.AUTH -> stringResource(R.string.status_auth)
                SyncStatus.Reason.ACCESS -> stringResource(R.string.status_access)
                SyncStatus.Reason.SERVER -> stringResource(R.string.status_server, status.detail.orEmpty())
            }
            Banner(text, MaterialTheme.colorScheme.errorContainer) {
                if (status.reason == SyncStatus.Reason.AUTH) TextButton(onClick = onRelogin) { Text(stringResource(R.string.login_again)) }
            }
        }
        if (state.pending.isNotEmpty() && status != SyncStatus.Running) {
            val count = state.pending.size
            Banner(pluralStringResource(R.plurals.pending_changes, count, count), MaterialTheme.colorScheme.secondaryContainer)
        }
        if (state.conflicts.isNotEmpty()) {
            val count = state.conflicts.size
            Banner(pluralStringResource(R.plurals.conflicts, count, count), MaterialTheme.colorScheme.tertiaryContainer) {
                TextButton(onClick = { onOpen(state.conflicts.first().itemId) }) { Text(stringResource(R.string.review)) }
            }
        }
        if (state.problems.isNotEmpty()) {
            val lines = state.problems.map { p ->
                if (p.deletedOnServer) stringResource(R.string.problem_deleted, p.itemName)
                else stringResource(R.string.problem_refused, p.itemName, p.message)
            }
            Banner(lines.joinToString("\n"), MaterialTheme.colorScheme.errorContainer) {
                TextButton(onClick = onDismissProblems) { Text(stringResource(R.string.dismiss)) }
            }
        }
        state.lastSyncAt?.let {
            Text(
                stringResource(R.string.last_sync, DateUtils.getRelativeTimeSpanString(it).toString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Banner(text: String, color: Color, action: @Composable () -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(color, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
private fun ItemCard(
    item: Item,
    icon: String,
    pending: Boolean,
    conflict: Boolean,
    thumb: java.io.File?,
    access: PhotoAccess?,
    today: String,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            ItemPicture(item, thumb, access, full = false, placeholder = icon, modifier = Modifier.fillMaxSize())
            if (item.quantity != 1) {
                Badge("×${item.quantity}", MaterialTheme.colorScheme.primary, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            if (pending || conflict) {
                Icon(
                    Icons.Filled.CloudUpload,
                    contentDescription = stringResource(if (conflict) R.string.conflict_short else R.string.not_synced),
                    tint = if (conflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(20.dp),
                )
            }
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.brand.isNotBlank()) {
                Text(item.brand, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.owner.isNotBlank()) Tag(item.owner)
                if (item.size.isNotBlank()) Tag(item.size)
                stateColor(item.state)?.let { Badge(stateText(item.state), it) }
            }
            if (item.location.isNotBlank()) {
                Text("📍 " + item.location, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            loanSummary(item, today)?.let { (text, color) ->
                Text(text, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Cards or list, and the sort order: remembered on the device. */
class ViewPrefs(private val prefs: android.content.SharedPreferences) {
    val listView: Boolean get() = prefs.getBoolean("list", false)
    val sort: SortKey get() = runCatching { SortKey.valueOf(prefs.getString("sort", null) ?: "NAME") }.getOrDefault(SortKey.NAME)
    val descending: Boolean get() = prefs.getBoolean("desc", false)

    fun save(list: Boolean, sort: SortKey, descending: Boolean) {
        prefs.edit().putBoolean("list", list).putString("sort", sort.name).putBoolean("desc", descending).apply()
    }

    companion object {
        @Composable
        fun rememberPrefs(): ViewPrefs {
            val context = LocalContext.current
            return remember { ViewPrefs(context.getSharedPreferences("view", android.content.Context.MODE_PRIVATE)) }
        }
    }
}

@Composable
private fun sortLabel(key: SortKey): String = stringResource(
    when (key) {
        SortKey.NAME -> R.string.sort_name
        SortKey.OWNER -> R.string.field_owner
        SortKey.SIZE -> R.string.field_size
        SortKey.CATEGORY -> R.string.field_category
        SortKey.LOCATION -> R.string.field_location
        SortKey.STATE -> R.string.field_state
        SortKey.PURCHASE_DATE -> R.string.field_purchase_date
        SortKey.PRICE -> R.string.field_price
        SortKey.UPDATED -> R.string.sort_updated
    },
)

@Composable
private fun SortChip(selected: SortKey, onSelect: (SortKey) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = false,
            onClick = { open = true },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp)) },
            label = { Text(stringResource(R.string.sort_by, sortLabel(selected)), maxLines = 1) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortKey.entries.forEach { key ->
                DropdownMenuItem(
                    text = { Text(sortLabel(key)) },
                    leadingIcon = { if (key == selected) Icon(Icons.Filled.Check, contentDescription = null) },
                    onClick = { open = false; onSelect(key) },
                )
            }
        }
    }
}

@Composable
private fun ChoiceFilter(field: CategoryField, selected: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != null,
            onClick = { open = true },
            label = { Text(selected ?: stringResource(R.string.choice_all, field.label), maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.choice_all, field.label)) }, onClick = { open = false; onSelect(null) })
            field.options.forEach { o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(o) })
            }
        }
    }
}

/** Compact line of the list view. */
@Composable
private fun ItemRow(
    item: Item,
    icon: String,
    choiceFields: List<CategoryField>,
    sortKey: SortKey,
    categoryName: String,
    pending: Boolean,
    thumb: java.io.File?,
    access: PhotoAccess?,
    today: String,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
            ) {
                ItemPicture(item, thumb, access, full = false, placeholder = icon, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    listOfNotNull(item.name, item.brand.takeIf { it.isNotBlank() }).joinToString(" · ") + if (item.quantity != 1) "  ×${item.quantity}" else "",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val details = listOf(item.owner, item.size) + choiceFields.map { item.extra[it.key].orEmpty() } + item.location
                Text(
                    details.filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                loanSummary(item, today)?.let { (text, color) ->
                    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val value = when (sortKey) {
                    SortKey.PRICE -> item.price?.let { "%.2f".format(it) }
                    SortKey.PURCHASE_DATE -> item.purchaseDate?.let { formatDate(it) }
                    SortKey.CATEGORY -> categoryName
                    SortKey.UPDATED -> item.updatedAt.takeIf { it > 0 }?.let { DateUtils.getRelativeTimeSpanString(it * 1000).toString() }
                    else -> null
                }
                if (!value.isNullOrBlank()) Text(value, style = MaterialTheme.typography.bodySmall)
                stateColor(item.state)?.let { Badge(stateText(item.state), it) }
                if (pending) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = stringResource(R.string.not_synced), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
        HorizontalDivider()
    }
}
