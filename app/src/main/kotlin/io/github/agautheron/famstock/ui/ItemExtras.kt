@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package io.github.agautheron.famstock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.CategoryField
import io.github.agautheron.famstock.core.FamStockJson
import io.github.agautheron.famstock.core.Loan
import io.github.agautheron.famstock.core.changeDue
import io.github.agautheron.famstock.core.endLoan
import io.github.agautheron.famstock.core.startLoan
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** rememberSaveable for any serializable value (kept across rotation as JSON). */
@Composable
fun <T> rememberJsonSaveable(serializer: KSerializer<T>, init: () -> T): MutableState<T> =
    rememberSaveable(
        saver = Saver<MutableState<T>, String>(
            save = { FamStockJson.encodeToString(serializer, it.value) },
            restore = { mutableStateOf(FamStockJson.decodeFromString(serializer, it)) },
        ),
    ) { mutableStateOf(init()) }

fun isValidDate(value: String): Boolean = runCatching { LocalDate.parse(value.trim()) }.isSuccess

/** Text field for a `YYYY-MM-DD` date, with a calendar picker. */
@Composable
fun DateField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    clearable: Boolean = false,
) {
    var picking by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text("2026-11-30") },
        isError = isError,
        singleLine = true,
        trailingIcon = {
            Row {
                if (clearable && value.isNotEmpty()) {
                    IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear)) }
                }
                IconButton(onClick = { picking = true }) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = stringResource(R.string.pick_date))
                }
            }
        },
        modifier = modifier,
    )
    if (picking) {
        val initialMillis = runCatching { LocalDate.parse(value.trim()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    picking = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state = state)
        }
    }
}

/** Error of an extra value, with the server's rules; null when valid. */
fun extraError(field: CategoryField, value: String): Int? {
    val v = value.trim()
    if (v.isEmpty()) return null
    return when (field.type) {
        "number" -> if (v.replace(',', '.').toDoubleOrNull() == null) R.string.error_number else null
        "date" -> if (!isValidDate(v)) R.string.error_date else null
        "bool", "choice" -> null
        else -> if (v.length > 500) R.string.error_too_long else null
    }
}

/** Values sent to the server: trimmed, numbers with a dot, empty values left out. */
fun cleanExtra(fields: List<CategoryField>, values: Map<String, String>): Map<String, String> {
    val types = fields.associate { it.key to it.type }
    return values.mapValues { (key, value) ->
        val v = value.trim()
        if (types[key] == "number") v.replace(',', '.') else v
    }.filterValues { it.isNotEmpty() }
}

/** Inputs for the extra fields of the item's category. */
@Composable
fun ExtraFieldsEditor(
    fields: List<CategoryField>,
    values: Map<String, String>,
    onChange: (Map<String, String>) -> Unit,
    showErrors: Boolean,
) {
    fields.forEach { field ->
        val value = values[field.key].orEmpty()
        val set = { v: String -> onChange(values + (field.key to v)) }
        val error = if (showErrors) extraError(field, value) else null
        when (field.type) {
            "bool" -> Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = value == "1", onCheckedChange = { set(if (it) "1" else "") })
                Text(field.label)
            }
            "date" -> DateField(field.label, value, set, Modifier.fillMaxWidth(), isError = error != null, clearable = true)
            "choice" -> {
                // a value whose option was removed since stays selectable
                val options = listOf("") + field.options + listOfNotNull(value.takeIf { it.isNotEmpty() && it !in field.options })
                DropdownField(
                    label = field.label,
                    value = value.ifEmpty { "—" },
                    options = options,
                    optionLabel = { it.ifEmpty { "—" } },
                    onSelect = set,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> OutlinedTextField(
                value = value,
                onValueChange = set,
                label = { Text(field.label) },
                isError = error != null,
                supportingText = { if (error != null) Text(stringResource(error)) },
                singleLine = field.type == "number",
                keyboardOptions = if (field.type == "number") KeyboardOptions(keyboardType = KeyboardType.Decimal)
                else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Loans of an item: the one in progress (return it, change its date), a form to lend or
 * borrow, and the history. Changes are saved with the item.
 */
@Composable
fun LoansSection(
    loans: List<Loan>,
    onChange: (List<Loan>) -> Unit,
    people: List<Pair<String, String>>,
    today: String,
    allowBorrow: Boolean,
) {
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    val active = loans.lastOrNull { it.isActive }
    val past = loans.filter { it !== active }.reversed()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider()
        Text(stringResource(R.string.loans), style = MaterialTheme.typography.titleMedium)
        when {
            active != null -> ActiveLoan(active, today, onReturn = { onChange(loans.endLoan(today)) }, onDue = { onChange(loans.changeDue(it)) })
            form != null -> LoanForm(form!!, people, today, onCancel = { form = null }) { person, contact, start, due, notes ->
                loans.startLoan(form!!, person, start, due, contact, notes)?.let { onChange(it); form = null }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { form = Loan.LENT }) { Text("🤝 " + stringResource(R.string.loan_lend)) }
                if (allowBorrow) OutlinedButton(onClick = { form = Loan.BORROWED }) { Text("📥 " + stringResource(R.string.loan_borrow)) }
            }
        }
        if (past.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { open = !open }) {
                Text((if (open) "▾ " else "▸ ") + stringResource(R.string.loan_history, past.size))
            }
            if (open) {
                past.forEach { l ->
                    val who = stringResource(if (l.isLent) R.string.loan_lent_to else R.string.loan_borrowed_from, l.person)
                    Text(
                        "$who · ${formatDate(l.start)} → ${l.returned?.let { formatDate(it) } ?: "…"}" + (if (l.notes.isNotBlank()) " · ${l.notes}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveLoan(loan: Loan, today: String, onReturn: () -> Unit, onDue: (String?) -> Unit) {
    val overdue = loan.isOverdue(today)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .then(if (overdue) Modifier.border(2.dp, OverdueColor, RoundedCornerShape(12.dp)) else Modifier)
            .padding(12.dp),
    ) {
        Text(
            stringResource(if (loan.isLent) R.string.loan_lent_to else R.string.loan_borrowed_from, loan.person),
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.loan_since, formatDate(loan.start)) + when {
                loan.due == null -> ""
                overdue -> " · " + stringResource(R.string.loan_overdue_since, formatDate(loan.due))
                else -> " · " + stringResource(R.string.loan_until, formatDate(loan.due))
            },
            color = if (overdue) OverdueColor else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (overdue) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (loan.contact.isNotBlank()) Text("☎ " + loan.contact)
        if (loan.notes.isNotBlank()) Text(loan.notes, style = MaterialTheme.typography.bodySmall)
        Button(onClick = onReturn) { Text(stringResource(if (loan.isLent) R.string.loan_came_back else R.string.loan_gave_back)) }
        DateField(
            stringResource(R.string.loan_new_due),
            loan.due.orEmpty(),
            { v -> if (v.isEmpty()) onDue(null) else if (isValidDate(v) && v >= loan.start) onDue(v) },
            Modifier.fillMaxWidth(),
            clearable = true,
        )
    }
}

@Composable
private fun LoanForm(
    direction: String,
    people: List<Pair<String, String>>,
    today: String,
    onCancel: () -> Unit,
    onConfirm: (person: String, contact: String, start: String, due: String?, notes: String) -> Unit,
) {
    var person by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(today) }
    var due by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }

    val startOk = isValidDate(start)
    val dueOk = due.isBlank() || (isValidDate(due) && (!startOk || due.trim() >= start.trim()))
    val suggestions = remember(person, people) {
        val p = person.trim().lowercase()
        people.filter { (name, _) -> name.lowercase() != p && (p.isEmpty() || name.lowercase().contains(p)) }.take(6)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = person,
            onValueChange = { person = it.take(100) },
            label = { Text(stringResource(if (direction == Loan.LENT) R.string.loan_to else R.string.loan_from)) },
            isError = tried && person.isBlank(),
            supportingText = { if (tried && person.isBlank()) Text(stringResource(R.string.error_name_required)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestions.forEach { (name, known) ->
                    SuggestionChip(onClick = { person = name; if (contact.isBlank()) contact = known }, label = { Text(name) })
                }
            }
        }
        OutlinedTextField(
            value = contact,
            onValueChange = { contact = it.take(200) },
            label = { Text(stringResource(R.string.loan_contact)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField(stringResource(R.string.loan_start), start, { start = it }, Modifier.weight(1f), isError = tried && !startOk)
            DateField(stringResource(R.string.loan_due), due, { due = it }, Modifier.weight(1f), isError = tried && !dueOk, clearable = true)
        }
        if (tried && !dueOk) Text(stringResource(R.string.error_due_before_start), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it.take(1000) },
            label = { Text(stringResource(R.string.field_notes)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                tried = true
                if (person.isNotBlank() && startOk && dueOk) onConfirm(person, contact, start.trim(), due.trim().ifEmpty { null }, notes)
            }) { Text(stringResource(R.string.ok)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}
