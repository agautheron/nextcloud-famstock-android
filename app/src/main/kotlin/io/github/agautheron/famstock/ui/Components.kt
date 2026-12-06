package io.github.agautheron.famstock.ui

import io.github.agautheron.famstock.core.Item
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.agautheron.famstock.R

@StringRes
fun stateLabel(state: String): Int = when (state) {
    "new" -> R.string.state_new
    "good" -> R.string.state_good
    "used" -> R.string.state_used
    "worn" -> R.string.state_worn
    "to_give" -> R.string.state_to_give
    else -> R.string.state_good
}

/** Background colour of the condition badge (null: no badge for "good"). */
fun stateColor(state: String): Color? = when (state) {
    "new" -> Color(0xFF2E7D32)
    "used" -> Color(0xFF607D8B)
    "worn" -> Color(0xFFEF6C00)
    "to_give" -> Color(0xFFC62828)
    else -> null
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .background(color, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Read-only text field that opens a menu: simple and stable across Material versions. */
@Composable
fun <T> DropdownField(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

fun categoryTitle(icon: String, name: String): String = listOf(icon, name).filter { it.isNotBlank() }.joinToString(" ")

@Composable
fun stateText(state: String): String = stringResource(stateLabel(state))

/** Today as `YYYY-MM-DD`, the format of loan dates. */
fun todayIso(): String = LocalDate.now().toString()

/** `YYYY-MM-DD` shown in the user's locale ("20 nov. 2026"); left as is when unreadable. */
fun formatDate(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(iso)
}

@StringRes
fun fieldTypeLabel(type: String): Int = when (type) {
    "number" -> R.string.field_number
    "date" -> R.string.field_date
    "bool" -> R.string.field_bool
    "choice" -> R.string.field_choice
    else -> R.string.field_text
}

val OverdueColor = Color(0xFFC62828)
val LentColor = Color(0xFF1565C0)
val BorrowedColor = Color(0xFF6A1B9A)

/** One line describing the loan state of an item, or null when there is nothing to say. */
@Composable
fun loanSummary(item: Item, today: String): Pair<String, Color>? {
    val loan = item.activeLoan
    if (loan == null) {
        return if (item.isGivenBack) "↩ " + stringResource(R.string.loan_given_back_to, item.loans.last().person) to MaterialTheme.colorScheme.outline else null
    }
    val who = stringResource(if (loan.isLent) R.string.loan_lent_to else R.string.loan_borrowed_from, loan.person)
    return when {
        loan.isOverdue(today) -> "⚠ $who · " + stringResource(R.string.loan_overdue_since, formatDate(loan.due)) to OverdueColor
        loan.due != null -> (if (loan.isLent) "🤝 " else "📥 ") + "$who · " + stringResource(R.string.loan_until, formatDate(loan.due)) to (if (loan.isLent) LentColor else BorrowedColor)
        else -> (if (loan.isLent) "🤝 " else "📥 ") + who to (if (loan.isLent) LentColor else BorrowedColor)
    }
}
