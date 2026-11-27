package com.kosh.budget.ui.entry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.DatePickerHost
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.Segmented
import com.kosh.budget.ui.components.dayLabel
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

private fun defaultAccount(type: String, accounts: List<Account>): Long? = when (type) {
    EntryType.EXPENSE -> accounts.firstOrNull { it.type == AccountType.CASH }?.id
    else -> accounts.firstOrNull { it.type == AccountType.BANK }?.id
} ?: accounts.firstOrNull()?.id

/** Add or edit one entry: an expense, an income (any source, any date) or a transfer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditScreen(vm: MainViewModel, entryId: Long, initialType: String, onDone: () -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()

    var type by remember { mutableStateOf(initialType) }
    var amountText by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var toAccountId by remember { mutableStateOf<Long?>(null) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var manualMonth by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf("") }
    var createdAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(entryId) {
        if (entryId != 0L) {
            val e = vm.getEntry(entryId)
            if (e != null) {
                type = e.type
                amountText = Money.plain(e.amount)
                categoryId = e.categoryId
                accountId = e.accountId
                toAccountId = e.toAccountId
                date = LocalDate.ofEpochDay(e.date)
                manualMonth = e.monthKey
                note = e.note
                createdAt = e.createdAt
            }
        }
    }

    val active = accounts.filter { !it.archived || it.id == accountId || it.id == toAccountId }
    LaunchedEffect(active.size) {
        if (entryId == 0L && accountId == null && active.isNotEmpty()) {
            accountId = defaultAccount(type, active)
        }
    }

    val kind = if (type == EntryType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
    val cats = categories.filter { it.kind == kind && (!it.archived || it.id == categoryId) }
    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    val autoMonth = Stats.defaultMonthKey(type, selectedCategory?.name, date, settings.salaryNextMonth)
    val effectiveMonth = manualMonth ?: autoMonth

    val save: () -> Unit = save@{
        val amount = Money.parse(amountText)
        if (amount == null || amount <= 0L) {
            error = "Enter an amount"
            return@save
        }
        val from = accountId
        if (from == null) {
            error = "Choose an account"
            return@save
        }
        val to = toAccountId
        val cat = categoryId
        if (type == EntryType.TRANSFER) {
            if (to == null || to == from) {
                error = "Choose a different account to move the money to"
                return@save
            }
        } else if (cat == null) {
            error = if (type == EntryType.INCOME) "Choose an income source" else "Choose a category"
            return@save
        }
        val entry = Entry(
            id = entryId,
            type = type,
            amount = amount,
            date = date.toEpochDay(),
            monthKey = if (type == EntryType.TRANSFER) Stats.monthKey(date) else effectiveMonth,
            accountId = from,
            toAccountId = if (type == EntryType.TRANSFER) to else null,
            categoryId = if (type == EntryType.TRANSFER) null else cat,
            note = note.trim(),
            createdAt = createdAt
        )
        vm.saveEntry(entry, onDone)
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = p.text)
            }
            Text(
                if (entryId == 0L) "New entry" else "Edit entry",
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                modifier = Modifier.weight(1f)
            )
            if (entryId != 0L) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete entry", tint = p.spend)
                }
            }
        }

        val types = listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER)
        Segmented(
            options = listOf("Expense", "Income", "Transfer"),
            selected = types.indexOf(type).coerceAtLeast(0),
            onSelect = { i ->
                val t = types[i]
                if (t != type) {
                    type = t
                    categoryId = null
                    manualMonth = null
                    toAccountId = null
                    error = null
                    accountId = defaultAccount(t, active)
                }
            }
        )

        OutlinedTextField(
            value = amountText,
            onValueChange = { v ->
                amountText = v.filter { it.isDigit() || it == '.' }
                error = null
            },
            label = { Text("Amount") },
            prefix = { Text("₹ ") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.text),
            modifier = Modifier.fillMaxWidth()
        )

        if (type != EntryType.TRANSFER) {
            SectionLabel(if (type == EntryType.INCOME) "Income source" else "Category")
            val grouped = cats.groupBy { it.groupName }
            for ((group, list) in grouped) {
                if (grouped.size > 1) Text(group, fontSize = 12.sp, color = p.faint)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    list.forEach { c ->
                        Pill(c.name, categoryId == c.id, onClick = {
                            categoryId = c.id
                            error = null
                        })
                    }
                }
            }
            SectionLabel(if (type == EntryType.INCOME) "Received in" else "Paid from")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                active.forEach { a -> Pill(a.name, accountId == a.id, onClick = { accountId = a.id }) }
            }
        } else {
            SectionLabel("From")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                active.forEach { a -> Pill(a.name, accountId == a.id, onClick = { accountId = a.id }) }
            }
            SectionLabel("To")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                active.filter { it.id != accountId }.forEach { a ->
                    Pill(a.name, toAccountId == a.id, onClick = { toAccountId = a.id })
                }
            }
            Text(
                "Moving money between your own accounts is not spending. Moving it into an investment " +
                    "account (PPF, RD, FD, demat, NPS) counts as invested.",
                fontSize = 12.sp, color = p.faint
            )
        }

        Surface(
            onClick = { showDate = true },
            shape = RoundedCornerShape(14.dp),
            color = p.surface,
            contentColor = p.text,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.DateRange, contentDescription = null, tint = p.muted)
                Spacer(Modifier.width(12.dp))
                Text(dayLabel(date), fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("Change date", fontSize = 13.sp, color = p.faint)
            }
        }

        if (type == EntryType.INCOME) {
            SectionLabel("Counts towards")
            val dateMonth = Stats.monthKey(date)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(Stats.shift(dateMonth, -1), dateMonth, Stats.shift(dateMonth, 1)).forEach { m ->
                    Pill(Stats.label(m), effectiveMonth == m, onClick = { manualMonth = m })
                }
            }
            if (manualMonth == null && autoMonth != dateMonth) {
                Text(
                    "Salary received in the last days of a month counts for the next month. " +
                        "You can turn this off in Settings.",
                    fontSize = 12.sp, color = p.faint
                )
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Note (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        val err = error
        if (err != null) Text(err, color = p.spend, fontSize = 13.sp)

        Button(
            onClick = save,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
        ) {
            Text(if (entryId == 0L) "Save entry" else "Save changes", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showDate) {
        DatePickerHost(initial = date, onDismiss = { showDate = false }, onPick = { date = it })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteEntry(entryId, onDone)
                }) { Text("Delete", color = p.spend) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
