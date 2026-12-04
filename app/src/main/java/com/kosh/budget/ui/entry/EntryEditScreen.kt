package com.kosh.budget.ui.entry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Calc
import com.kosh.budget.domain.DateFmt
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.balances.AccountDialog
import com.kosh.budget.ui.components.Choice
import com.kosh.budget.ui.components.DatePickerHost
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.PickSheet
import com.kosh.budget.ui.components.PickerField
import com.kosh.budget.ui.components.PlusBox
import com.kosh.budget.ui.components.Segmented
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.components.dayLabel
import com.kosh.budget.ui.settings.CategoryDialog
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

private fun defaultAccount(type: String, accounts: List<Account>, entries: List<Entry>): Long? {
    val usable = accounts.filter { !it.archived }
    val last = entries.firstOrNull { it.type == type }?.accountId?.takeIf { id -> usable.any { it.id == id } }
    if (last != null) return last
    val byType = when (type) {
        EntryType.EXPENSE -> usable.firstOrNull { it.type == AccountType.CASH }
        else -> usable.firstOrNull { it.type == AccountType.BANK }
    }
    return byType?.id ?: usable.firstOrNull()?.id
}

/** Add or edit one entry: an expense, an income (any source, any date) or a transfer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditScreen(vm: MainViewModel, entryId: Long, initialType: String, initialCategory: Long, onDone: () -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val entries by vm.entries.collectAsState()
    val context = LocalContext.current

    // FIX: Respect the number format setting for the live preview
    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }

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
    var more by remember { mutableStateOf(true) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var addCategory by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf<Category?>(null) }
    var addAccount by remember { mutableStateOf(false) }
    var selectNewCategory by remember { mutableStateOf<String?>(null) }
    var selectNewAccount by remember { mutableStateOf<String?>(null) }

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
    LaunchedEffect(active.size, entries.isEmpty()) {
        if (entryId == 0L && accountId == null && active.isNotEmpty()) {
            accountId = defaultAccount(type, active, entries)
        }
    }
    LaunchedEffect(initialCategory, categories.size) {
        if (entryId == 0L && initialCategory != 0L && categoryId == null) {
            val c = categories.firstOrNull { it.id == initialCategory }
            if (c != null) {
                categoryId = c.id
                type = if (c.kind == CategoryKind.INCOME) EntryType.INCOME else EntryType.EXPENSE
            }
        }
    }
    LaunchedEffect(categories.size, selectNewCategory) {
        val n = selectNewCategory
        if (n != null) {
            val c = categories.firstOrNull { it.name == n }
            if (c != null) {
                categoryId = c.id
                selectNewCategory = null
            }
        }
    }
    LaunchedEffect(accounts.size, selectNewAccount) {
        val n = selectNewAccount
        if (n != null) {
            val a = accounts.firstOrNull { it.name == n }
            if (a != null) {
                if (sheet == "to") toAccountId = a.id else accountId = a.id
                sheet = null
                selectNewAccount = null
            }
        }
    }

    val kind = if (type == EntryType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
    val cats = categories.filter { it.kind == kind && (!it.archived || it.id == categoryId) }
    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    val autoMonth = Stats.defaultMonthKey(type, selectedCategory?.name, date, settings.salaryNextMonth)
    val effectiveMonth = manualMonth ?: autoMonth
    val evaluated = remember(amountText) { Calc.evalPaise(amountText) }

    val suggestions = remember(note, entries, type, settings.showSuggestions) {
        if (!settings.showSuggestions) {
            emptyList()
        } else {
            val q = note.trim().lowercase()
            entries.asSequence()
                .filter { it.type == type && it.note.isNotBlank() }
                .map { it.note.trim() }
                .distinct()
                .filter { q.isEmpty() || (it.lowercase().contains(q) && it.lowercase() != q) }
                .take(6).toList()
        }
    }

    val save: () -> Unit = save@{
        val amount = Calc.evalPaise(amountText)
        if (amount == null) {
            error = "Enter an amount. You can type a sum such as 120+45."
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

    val title = (if (entryId == 0L) "Add " else "Edit ") + when (type) {
        EntryType.INCOME -> "Income"
        EntryType.TRANSFER -> "Transfer"
        else -> "Expense"
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = { TopBarBack(onDone) },
            title = { TopBarTitle(title) },
            actions = {
                if (entryId != 0L) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete entry", tint = p.onAccent)
                    }
                }
                TextButton(onClick = save) {
                    Text("SAVE", color = p.onAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        )
        Column(
            Modifier.weight(1f).imePadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                        accountId = defaultAccount(t, active, entries)
                    }
                }
            )

            if (type != EntryType.TRANSFER) {
                PickerField(
                    label = if (type == EntryType.INCOME) "Income source" else "Category",
                    value = selectedCategory?.name,
                    placeholder = if (type == EntryType.INCOME) "Pick an income source" else "Pick a category",
                    onClick = { sheet = "category" },
                    trailing = { PlusBox(onClick = { addCategory = true }) }
                )
            }

            Column {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Description") },
                    singleLine = true,
                    trailingIcon = {
                        if (note.isNotEmpty()) {
                            IconButton(onClick = { note = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = p.muted)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (s in suggestions) {
                            Pill(s, false, onClick = {
                                note = s
                                if (categoryId == null && type != EntryType.TRANSFER) {
                                    categoryId = entries.firstOrNull { it.type == type && it.note.trim() == s }?.categoryId
                                }
                            })
                        }
                    }
                }
            }

            Column {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v ->
                        amountText = v.filter { it.isDigit() || it in ".+-*/()×÷−" }
                        error = null
                    },
                    label = { Text("Amount") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.text),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (op in listOf("+", "−", "×", "÷")) {
                        TextButton(onClick = { amountText += op }) {
                            Text(op, fontSize = 20.sp, color = p.accent, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (Calc.isExpression(amountText) && evaluated != null) {
                        // FIX: Using the formatted variable instead of Money.fmt
                        Text("= " + fmt(evaluated), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.income)
                    }
                }
            }

            Column(Modifier.fillMaxWidth()) {
                Text("Date", fontSize = 12.sp, color = p.muted)
                Row(
                    Modifier.fillMaxWidth().clickable { showDate = true }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        DateFmt.format(date, settings.dateFormat), fontSize = 17.sp, color = p.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text(dayLabel(date), fontSize = 13.sp, color = p.faint)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Filled.DateRange, contentDescription = "Change date", tint = p.muted)
                }
                HorizontalDivider(color = p.line)
            }

            if (type == EntryType.TRANSFER) {
                PickerField(
                    label = "From", value = accounts.firstOrNull { it.id == accountId }?.name,
                    placeholder = "Pick an account", onClick = { sheet = "from" }
                )
                PickerField(
                    label = "To", value = accounts.firstOrNull { it.id == toAccountId }?.name,
                    placeholder = "Pick an account", onClick = { sheet = "to" },
                    trailing = { PlusBox(onClick = { sheet = "to"; addAccount = true }) }
                )
                Text(
                    "Moving money between your own accounts is not spending. Moving it into an investment " +
                        "account (PPF, RD, FD, demat, NPS) counts as invested.",
                    fontSize = 12.sp, color = p.faint
                )
            } else {
                TextButton(onClick = { more = !more }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (more) "Less options" else "More options", color = p.accent, fontWeight = FontWeight.SemiBold)
                    Icon(
                        if (more) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null, tint = p.accent
                    )
                }
                if (more) {
                    PickerField(
                        label = if (type == EntryType.INCOME) "Received in" else "Paid from",
                        value = accounts.firstOrNull { it.id == accountId }?.name,
                        placeholder = "Pick an account",
                        onClick = { sheet = "from" },
                        trailing = { PlusBox(onClick = { sheet = "from"; addAccount = true }) }
                    )
                    if (type == EntryType.INCOME) {
                        SectionLabel("Counts towards")
                        val dateMonth = Stats.monthKey(date)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(Stats.shift(dateMonth, -1), dateMonth, Stats.shift(dateMonth, 1)).forEach { m ->
                                Pill(Stats.label(m), effectiveMonth == m, onClick = { manualMonth = m })
                            }
                        }
                        if (manualMonth == null && autoMonth != dateMonth) {
                            Text(
                                "Salary received in the last week of a month counts for the next month. You can turn this off in Settings.",
                                fontSize = 12.sp, color = p.faint
                            )
                        }
                    }
                }
            }

            val err = error
            if (err != null) Text(err, color = p.danger, fontSize = 13.sp)
            Spacer(Modifier.height(24.dp))
        }
    }

    when (sheet) {
        "category" -> PickSheet(
            title = if (type == EntryType.INCOME) "Income source" else "Category",
            choices = cats.map { Choice(it.id, it.name, group = it.groupName) },
            selected = categoryId,
            onPick = { categoryId = it; error = null; sheet = null },
            onDismiss = { sheet = null },
            onAdd = { sheet = null; addCategory = true },
            onEdit = { id -> editCategory = categories.firstOrNull { it.id == id }; sheet = null }
        )
        "from" -> PickSheet(
            title = when {
                type == EntryType.TRANSFER -> "From account"
                type == EntryType.INCOME -> "Received in"
                else -> "Paid from"
            },
            choices = active.map { Choice(it.id, it.name, sub = AccountType.label(it.type)) },
            selected = accountId,
            onPick = { accountId = it; error = null; sheet = null },
            onDismiss = { sheet = null },
            onAdd = if (addAccount) null else ({ addAccount = true })
        )
        "to" -> PickSheet(
            title = "To account",
            choices = active.filter { it.id != accountId }.map { Choice(it.id, it.name, sub = AccountType.label(it.type)) },
            selected = toAccountId,
            onPick = { toAccountId = it; error = null; sheet = null },
            onDismiss = { sheet = null },
            onAdd = if (addAccount) null else ({ addAccount = true })
        )
    }

    if (addCategory) {
        CategoryDialog(
            category = null,
            kind = kind,
            groups = categories.filter { it.kind == kind }.map { it.groupName }.distinct(),
            onDismiss = { addCategory = false },
            onSave = { c ->
                vm.saveCategory(c)
                selectNewCategory = c.name
                addCategory = false
            },
            onDelete = { addCategory = false }
        )
    }
    val editingCategory = editCategory
    if (editingCategory != null) {
        CategoryDialog(
            category = editingCategory,
            kind = editingCategory.kind,
            groups = categories.filter { it.kind == editingCategory.kind }.map { it.groupName }.distinct(),
            onDismiss = { editCategory = null },
            onSave = { c ->
                vm.saveCategory(c)
                editCategory = null
            },
            onDelete = { c ->
                editCategory = null
                vm.deleteCategory(c.id) { ok ->
                    if (!ok) {
                        vm.saveCategory(c.copy(archived = true))
                        Toast.makeText(context, c.name + " is used by entries, so it was hidden instead of deleted.", Toast.LENGTH_LONG).show()
                    }
                    if (categoryId == c.id) categoryId = null
                }
            }
        )
    }
    if (addAccount) {
        AccountDialog(
            account = null,
            onDismiss = { addAccount = false },
            onSave = { a ->
                vm.saveAccount(a)
                selectNewAccount = a.name
                addAccount = false
            },
            onDelete = { addAccount = false }
        )
    }
    if (showDate) {
        DatePickerHost(initial = date, onDismiss = { showDate = false }, onPick = { date = it })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = { Text("You can undo it right after.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteEntry(entryId, onDone)
                }) { Text("Delete", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
