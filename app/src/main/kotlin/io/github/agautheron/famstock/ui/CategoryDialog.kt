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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import io.github.agautheron.famstock.core.NewCategory

/**
 * Creates a category on the server (needs a connection: the server assigns its key).
 * Only administrators can change it afterwards, from the Nextcloud administration.
 */
@Composable
fun CategoryDialog(vm: AppViewModel, onDismiss: () -> Unit, onCreated: (Category) -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var sizeLabel by remember { mutableStateOf("") }
    var sizeHint by remember { mutableStateOf("") }
    val fields = remember { mutableStateListOf<CategoryField>() }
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
                fields.forEachIndexed { i, field ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = field.label,
                            onValueChange = { fields[i] = field.copy(label = it.take(100)) },
                            label = { Text(stringResource(R.string.field_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f),
                        )
                        DropdownField(
                            label = stringResource(R.string.field_type),
                            value = stringResource(fieldTypeLabel(field.type)),
                            options = FIELD_TYPES,
                            optionLabel = { stringResource(fieldTypeLabel(it)) },
                            onSelect = { fields[i] = field.copy(type = it) },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { fields.removeAt(i) }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
                        }
                    }
                }
                TextButton(onClick = { fields.add(CategoryField(label = "")) }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(stringResource(R.string.field_add))
                }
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
                    working = true
                    vm.createCategory(
                        NewCategory(
                            name = name.trim(),
                            icon = icon.trim(),
                            sizeLabel = sizeLabel.trim(),
                            sizeHint = sizeHint.trim(),
                            fields = fields.filter { it.label.isNotBlank() }.map { it.copy(label = it.label.trim()) },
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
