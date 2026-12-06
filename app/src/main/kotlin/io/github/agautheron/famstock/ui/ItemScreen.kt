@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.agautheron.famstock.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.print.PrintHelper
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.Conflict
import io.github.agautheron.famstock.core.ITEM_STATES
import io.github.agautheron.famstock.core.Features
import io.github.agautheron.famstock.core.Item
import io.github.agautheron.famstock.core.Loan
import io.github.agautheron.famstock.core.knownPeople
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import io.github.agautheron.famstock.core.ItemFields
import io.github.agautheron.famstock.data.labelBitmap
import io.github.agautheron.famstock.data.qrBitmap
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun priceText(price: Double?): String =
    price?.let { if (it % 1.0 == 0.0) it.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, it) }.orEmpty()

@Composable
fun ItemScreen(vm: AppViewModel, screen: Screen.Edit, snackbar: SnackbarHostState) {
    val state by vm.store.collectAsStateWithLifecycle()
    val access by vm.photoAccess.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val item: Item? = screen.itemId?.let { state.item(it) }
    val conflict: Conflict? = screen.itemId?.let { state.conflictFor(it) }

    if (screen.itemId != null && item == null) {
        // deleted meanwhile (sync, other device)
        Scaffold(topBar = { BackBar(vm, stringResource(R.string.item_gone)) }) { padding ->
            Text(stringResource(R.string.item_gone), Modifier.padding(padding).padding(24.dp))
        }
        return
    }

    val defaultCategory = screen.category ?: state.categories.firstOrNull()?.key.orEmpty()
    val initial = item?.fields() ?: ItemFields(category = defaultCategory, name = "")
    var category by rememberSaveable { mutableStateOf(initial.category) }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var brand by rememberSaveable { mutableStateOf(initial.brand) }
    var owner by rememberSaveable { mutableStateOf(initial.owner) }
    var size by rememberSaveable { mutableStateOf(initial.size) }
    var quantity by rememberSaveable { mutableStateOf(initial.quantity.toString()) }
    var location by rememberSaveable { mutableStateOf(initial.location) }
    var condition by rememberSaveable { mutableStateOf(initial.state) }
    var purchaseDate by rememberSaveable { mutableStateOf(initial.purchaseDate.orEmpty()) }
    var price by rememberSaveable { mutableStateOf(priceText(initial.price)) }
    var notes by rememberSaveable { mutableStateOf(initial.notes) }
    var extra by rememberJsonSaveable(MapSerializer(String.serializer(), String.serializer())) { initial.extra }
    var loans by rememberJsonSaveable(ListSerializer(Loan.serializer())) { initial.loans }
    var newPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var photoRemoved by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }

    // ---- validation (same rules as the server)
    val quantityValue = quantity.trim().toIntOrNull()?.takeIf { it in 0..9999 }
    val priceTrimmed = price.trim().replace(',', '.')
    val priceValue = priceTrimmed.toDoubleOrNull()?.takeIf { it in 0.0..1_000_000.0 }
    val dateValid = purchaseDate.isBlank() || runCatching { LocalDate.parse(purchaseDate.trim()) }.isSuccess
    val nameError = name.isBlank()
    val extraFields = state.category(category)?.fields.orEmpty()
    val extraValid = extraFields.all { extraError(it, extra[it.key].orEmpty()) == null }
    val valid = !nameError && quantityValue != null && (priceTrimmed.isEmpty() || priceValue != null) && dateValid && category.isNotBlank() && extraValid
    val today = remember { todayIso() }
    val people = remember(state.items) { knownPeople(state.items) }

    val cameraFile = remember { File(context.cacheDir, "camera/capture.jpg").also { it.parentFile?.mkdirs() } }
    val cameraUri = remember { FileProvider.getUriForFile(context, context.packageName + ".fileprovider", cameraFile) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) vm.importPicture(cameraUri) { newPhoto = it; photoRemoved = false }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) takePicture.launch(cameraUri)
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importPicture(uri) { newPhoto = it; photoRemoved = false }
    }

    fun save() {
        showErrors = true
        if (!valid) return
        val fields = ItemFields(
            category = category, name = name.trim(), brand = brand.trim(), owner = owner.trim(), size = size.trim(),
            quantity = quantityValue ?: 1, location = location.trim(), state = condition,
            purchaseDate = purchaseDate.trim().ifEmpty { null },
            price = if (priceTrimmed.isEmpty()) null else priceValue?.let { Math.round(it * 100) / 100.0 },
            notes = notes.trim(),
            // values of fields hidden by an administrator are kept as they are
            extra = extra.filterKeys { k -> extraFields.none { it.key == k } } + cleanExtra(extraFields, extra),
            loans = loans,
        )
        val photo = when {
            newPhoto != null -> PhotoChange.New(newPhoto!!)
            photoRemoved -> PhotoChange.Removed
            else -> PhotoChange.None
        }
        vm.saveItem(screen.itemId, fields, photo)
    }

    val cat = state.category(category)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (item == null) stringResource(R.string.new_item) else item.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (item != null) {
                        IconButton(onClick = { showQr = true }) {
                            Icon(Icons.Filled.QrCode2, contentDescription = stringResource(R.string.qr_label))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                    TextButton(onClick = ::save) { Text(stringResource(R.string.save)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (conflict != null && item != null) ConflictCard(conflict, item, vm)

            // ---- picture
            val previewItem = (item ?: Item(id = -1, category = category, name = name)).let {
                when {
                    newPhoto != null -> it.copy(hasPhoto = true, localPhoto = newPhoto)
                    photoRemoved -> it.copy(hasPhoto = false, localPhoto = null)
                    else -> it
                }
            }
            ItemPicture(
                item = previewItem,
                thumbFile = item?.let { vm.thumbFile(it.id, it.revision) },
                access = access,
                full = true,
                placeholder = cat?.icon.orEmpty(),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        takePicture.launch(cameraUri)
                    } else {
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                }) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    Text(" " + stringResource(R.string.take_photo))
                }
                OutlinedButton(onClick = { pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                    Text(" " + stringResource(R.string.choose_photo))
                }
                if (previewItem.hasPhoto) {
                    IconButton(onClick = { newPhoto = null; photoRemoved = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.remove_photo))
                    }
                }
            }

            // ---- fields
            DropdownField(
                label = stringResource(R.string.field_category),
                value = cat?.let { categoryTitle(it.icon, it.name) } ?: category,
                options = state.categories,
                optionLabel = { categoryTitle(it.icon, it.name) },
                onSelect = { category = it.key },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text(stringResource(R.string.field_name)) },
                isError = showErrors && nameError,
                supportingText = { if (showErrors && nameError) Text(stringResource(R.string.error_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            TextFieldWithSuggestions(stringResource(R.string.field_brand), brand, { brand = it }, state.items.map { it.brand })
            TextFieldWithSuggestions(stringResource(R.string.field_owner), owner, { owner = it }, state.items.map { it.owner })
            OutlinedTextField(
                value = size, onValueChange = { size = it },
                label = { Text(cat?.sizeLabel?.ifBlank { null } ?: stringResource(R.string.field_size)) },
                placeholder = { cat?.sizeHint?.takeIf { it.isNotBlank() }?.let { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { quantity = ((quantityValue ?: 1) - 1).coerceAtLeast(0).toString() }) {
                    Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.less))
                }
                OutlinedTextField(
                    value = quantity, onValueChange = { quantity = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.field_quantity)) },
                    isError = showErrors && quantityValue == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalIconButton(onClick = { quantity = ((quantityValue ?: 0) + 1).coerceAtMost(9999).toString() }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.more))
                }
            }
            TextFieldWithSuggestions(stringResource(R.string.field_location), location, { location = it }, state.items.map { it.location })
            DropdownField(
                label = stringResource(R.string.field_state),
                value = stateText(condition),
                options = ITEM_STATES,
                optionLabel = { stateText(it) },
                onSelect = { condition = it },
                modifier = Modifier.fillMaxWidth(),
            )
            ExtraFieldsEditor(extraFields, extra, { extra = it }, showErrors)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = purchaseDate, onValueChange = { purchaseDate = it },
                    label = { Text(stringResource(R.string.field_purchase_date)) },
                    placeholder = { Text("2025-11-30") },
                    isError = showErrors && !dateValid,
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showDate = true }) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = stringResource(R.string.pick_date))
                        }
                    },
                    modifier = Modifier.weight(1.4f),
                )
                OutlinedTextField(
                    value = price, onValueChange = { price = it },
                    label = { Text(stringResource(R.string.field_price)) },
                    isError = showErrors && priceTrimmed.isNotEmpty() && priceValue == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = notes, onValueChange = { notes = it },
                label = { Text(stringResource(R.string.field_notes)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.supports(Features.LOANS) || loans.isNotEmpty()) {
                LoansSection(
                    loans = loans,
                    onChange = { loans = it },
                    people = people,
                    today = today,
                    // a borrowed item is not ours: lending it on is allowed, but an item we lent is not "borrowed"
                    allowBorrow = loans.all { it.direction == Loan.BORROWED },
                )
            }
            Button(onClick = ::save, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
            if (item != null && (item.createdBy != null || item.isLocal)) {
                Text(
                    if (item.isLocal) stringResource(R.string.not_synced) else stringResource(R.string.created_by, item.createdBy.orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showDate) {
        val initialMillis = runCatching { LocalDate.parse(purchaseDate.trim()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let {
                        purchaseDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    showDate = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (confirmDelete && item != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_text, item.name)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteItem(item.id) }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showQr && item != null) QrDialog(vm, item, cat?.let { categoryTitle(it.icon, it.name) }.orEmpty()) { showQr = false }
}

@Composable
private fun BackBar(vm: AppViewModel, title: String) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = { vm.back() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
    )
}

/** Free text with chips of values already used elsewhere in the inventory. */
@Composable
private fun TextFieldWithSuggestions(label: String, value: String, onChange: (String) -> Unit, known: List<String>) {
    val suggestions = remember(value, known) {
        val v = value.trim().lowercase()
        known.filter { it.isNotBlank() }.distinct()
            .filter { it.lowercase() != v && (v.isEmpty() || it.lowercase().contains(v)) }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .take(6)
    }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value, onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestions.forEach { s -> SuggestionChip(onClick = { onChange(s) }, label = { Text(s) }) }
            }
        }
    }
}

@Composable
private fun ConflictCard(conflict: Conflict, current: Item, vm: AppViewModel) {
    val mine = conflict.mine
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.conflict_title), fontWeight = FontWeight.SemiBold)
            if (mine == null) {
                Text(stringResource(R.string.conflict_deleted))
            } else {
                Text(stringResource(R.string.conflict_text))
                val theirs = current.fields()
                val rows = listOf(
                    R.string.field_name to (mine.name to theirs.name),
                    R.string.field_brand to (mine.brand to theirs.brand),
                    R.string.field_owner to (mine.owner to theirs.owner),
                    R.string.field_size to (mine.size to theirs.size),
                    R.string.field_quantity to (mine.quantity.toString() to theirs.quantity.toString()),
                    R.string.field_location to (mine.location to theirs.location),
                    R.string.field_state to (stateText(mine.state) to stateText(theirs.state)),
                    R.string.field_purchase_date to (mine.purchaseDate.orEmpty() to theirs.purchaseDate.orEmpty()),
                    R.string.field_price to (priceText(mine.price) to priceText(theirs.price)),
                    R.string.field_notes to (mine.notes to theirs.notes),
                    R.string.field_category to (mine.category to theirs.category),
                ).filter { (_, v) -> v.first != v.second }
                rows.forEach { (label, v) ->
                    Text(stringResource(R.string.conflict_row, stringResource(label), v.first.ifEmpty { "—" }, v.second.ifEmpty { "—" }),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.keepMine(conflict) }) {
                    Text(stringResource(if (mine == null) R.string.conflict_delete_anyway else R.string.conflict_keep_mine))
                }
                OutlinedButton(onClick = { vm.keepTheirs(conflict) }) { Text(stringResource(R.string.conflict_keep_theirs)) }
            }
        }
    }
}

@Composable
private fun QrDialog(vm: AppViewModel, item: Item, categoryName: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val link = if (item.isLocal) null else vm.itemLink(item.id)
    val subtitle = listOf(item.owner, item.size, categoryName).filter { it.isNotBlank() }.joinToString(" · ")
    val qr = remember(link) { link?.let { qrBitmap(it, 480) } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.name) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (qr == null) {
                    Text(stringResource(R.string.qr_after_sync))
                } else {
                    Image(qr.asImageBitmap(), contentDescription = link, modifier = Modifier.size(220.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (link != null) {
                TextButton(onClick = {
                    PrintHelper(context).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }
                        .printBitmap("Nextcloud Stock - ${item.name}", labelBitmap(link, item.name, subtitle))
                }) { Text(stringResource(R.string.print)) }
            }
        },
        dismissButton = {
            Row {
                if (link != null) {
                    TextButton(onClick = {
                        val dir = File(context.cacheDir, "labels").apply { mkdirs() }
                        val file = File(dir, "famstock-${item.id}.png")
                        file.outputStream().use { labelBitmap(link, item.name, subtitle).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                        val send = Intent(Intent.ACTION_SEND).setType("image/png")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Text(stringResource(R.string.share)) }
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
            }
        },
    )
}
