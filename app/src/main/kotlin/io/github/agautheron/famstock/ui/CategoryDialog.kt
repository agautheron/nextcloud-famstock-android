package io.github.agautheron.famstock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.Category
import io.github.agautheron.famstock.core.CategoryField
import io.github.agautheron.famstock.core.FIELD_TYPES
import io.github.agautheron.famstock.core.Features
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.agautheron.famstock.core.NewCategory
import io.github.agautheron.famstock.core.parseOptions

/**
 * Creates a category on the server (needs a connection: the server assigns its key).
 * Only administrators can change it afterwards (see [CategoryFieldsDialog]).
 */
@Composable
fun CategoryDialog(vm: AppViewModel, onDismiss: () -> Unit, onCreated: (Category) -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var sizeLabel by remember { mutableStateOf("") }
    var sizeHint by remember { mutableStateOf("") }
    val fields = remember { FieldsState(emptyList()) }
    val state by vm.store.collectAsStateWithLifecycle()
    val types = FIELD_TYPES.filter { it != "choice" || state.supports(Features.CHOICE_FIELDS) }
    var working by remember { mutableStateOf(false) }
    var nameMissing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(stringResource(R.string.category_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = icon,
                        onValueChange = { icon = it.take(16) },
                        label = { Text(stringResource(R.string.category_icon)) },
                        singleLine = true,
                        modifier = Modifier.width(88.dp),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(100); nameMissing = false },
                        label = { Text(stringResource(R.string.category_name)) },
                        isError = nameMissing,
                        supportingText = { if (nameMissing) Text(stringResource(R.string.error_name_required)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = sizeLabel,
                    onValueChange = { sizeLabel = it.take(100) },
                    label = { Text(stringResource(R.string.category_size_label)) },
                    placeholder = { Text(stringResource(R.string.category_size_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sizeHint,
                    onValueChange = { sizeHint = it.take(100) },
                    label = { Text(stringResource(R.string.category_size_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.category_fields), style = MaterialTheme.typography.titleSmall)
                FieldsEditor(fields, types)
                Text(
                    stringResource(R.string.category_admin_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working,
                onClick = {
                    if (name.isBlank()) {
                        nameMissing = true
                        return@TextButton
                    }
                    val wanted = fields.validated() ?: return@TextButton
                    working = true
                    vm.createCategory(
                        NewCategory(
                            name = name.trim(),
                            icon = icon.trim(),
                            sizeLabel = sizeLabel.trim(),
                            sizeHint = sizeHint.trim(),
                            fields = wanted,
                        ),
                    ) { created ->
                        working = false
                        if (created != null) onCreated(created)
                    }
                },
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Extra fields being edited, with the options of each field as typed. */
private class FieldsState(initial: List<CategoryField>) {
    val fields = mutableStateListOf<CategoryField>().apply { addAll(initial) }
    val optionTexts = mutableStateListOf<String>().apply { addAll(initial.map { it.options.joinToString(", ") }) }
    var showErrors by mutableStateOf(false)

    fun add() {
        fields.add(CategoryField(label = ""))
        optionTexts.add("")
    }

    fun removeAt(i: Int) {
        fields.removeAt(i)
        optionTexts.removeAt(i)
    }

    fun labelMissing(i: Int) = showErrors && fields[i].key.isNotEmpty() && fields[i].label.isBlank()

    fun optionsMissing(i: Int) = showErrors && lacksOptions(i)

    private fun lacksOptions(i: Int) =
        fields[i].type == "choice" && fields[i].label.isNotBlank() && parseOptions(optionTexts[i]).isEmpty()

    /**
     * The fields to send, or null after showing what is missing. A new field without a
     * name is ignored; an existing one is only removed with its button.
     */
    fun validated(): List<CategoryField>? {
        showErrors = true
        if (fields.indices.any { labelMissing(it) || lacksOptions(it) }) return null
        return fields.mapIndexedNotNull { i, f ->
            if (f.label.isBlank()) null
            else f.copy(label = f.label.trim(), options = if (f.type == "choice") parseOptions(optionTexts[i]) else emptyList())
        }
    }
}

@Composable
private fun FieldsEditor(state: FieldsState, types: List<String>) {
    state.fields.forEachIndexed { i, field ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = field.label,
                    onValueChange = { state.fields[i] = field.copy(label = it.take(100)) },
                    label = { Text(stringResource(R.string.field_label)) },
                    isError = state.labelMissing(i),
                    singleLine = true,
                    modifier = Modifier.weight(1.4f),
                )
                DropdownField(
                    label = stringResource(R.string.field_type),
                    value = stringResource(fieldTypeLabel(field.type)),
                    options = types,
                    optionLabel = { stringResource(fieldTypeLabel(it)) },
                    onSelect = { state.fields[i] = field.copy(type = it) },
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { state.removeAt(i) }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
                }
            }
            if (field.type == "choice") {
                val missing = state.optionsMissing(i)
                OutlinedTextField(
                    value = state.optionTexts[i],
                    // 50 choices of 100 characters at most on the server
                    onValueChange = { state.optionTexts[i] = it.take(6000) },
                    label = { Text(stringResource(R.string.field_options)) },
                    placeholder = { Text("Sport, Ville, Plage") },
                    isError = missing,
                    supportingText = { if (missing) Text(stringResource(R.string.error_options)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    TextButton(onClick = state::add) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Text(stringResource(R.string.field_add))
    }
}

/** Changes the lists of choices and other extra fields of a category (administrators, online). */
@Composable
fun CategoryFieldsDialog(vm: AppViewModel, categoryKey: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var category by remember { mutableStateOf<Category?>(null) }
    var fields by remember { mutableStateOf<FieldsState?>(null) }
    var working by remember { mutableStateOf(false) }
    val state by vm.store.collectAsStateWithLifecycle()
    val types = FIELD_TYPES.filter { it != "choice" || state.supports(Features.CHOICE_FIELDS) }

    LaunchedEffect(categoryKey) {
        vm.loadCategory(categoryKey) { loaded ->
            if (loaded == null) {
                onDismiss()
            } else {
                category = loaded
                fields = FieldsState(loaded.fields)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text(stringResource(R.string.category_edit_title, state.category(categoryKey)?.name.orEmpty())) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val editing = fields
                if (editing == null) {
                    CircularProgressIndicator()
                } else {
                    FieldsEditor(editing, types)
                    Text(
                        stringResource(R.string.category_edit_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working && fields != null,
                onClick = {
                    val target = category ?: return@TextButton
                    val wanted = fields?.validated() ?: return@TextButton
                    working = true
                    vm.saveCategoryFields(target, wanted) { saved ->
                        working = false
                        if (saved != null) onSaved()
                    }
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
