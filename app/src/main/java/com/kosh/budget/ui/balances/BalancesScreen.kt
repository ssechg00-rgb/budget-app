package com.kosh.budget.ui.balances

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.DatePickerHost
import com.kosh.budget.ui.components.DayBars
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.SplitBar
import com.kosh.budget.ui.components.dayLabel
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

/** Bank balances and everything else you hold, kept apart from the monthly income view. */
@Composable
fun BalancesScreen(vm: MainViewModel) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val entries by vm.entries.collectAsState()
    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }
    val today = LocalDate.now()

    val balances = remember(accounts, entries) { Stats.balances(accounts, entries) }
    val trend = remember(accounts, entries) { Stats.bankTrend(accounts, entries, today) }
    val visible = accounts.filter { !it.archived }
    val banks = visible.filter { it.type == AccountType.BANK }
    val cash = visible.filter { it.type == AccountType.CASH || it.type == AccountType.WALLET }
    val cards = visible.filter { it.type == AccountType.CARD }
    val invest = visible.filter { it.type == AccountType.INVEST }
    val hidden = accounts.filter { it.archived }
    fun total(list: List<Account>): Long = list.sumOf { balances[it.id] ?: 0L }
    val bankTotal = total(banks)
    val usable = bankTotal + total(cash) + total(cards)
    val invested = total(invest)

    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Balances", subtitle = "As of ${dayLabel(today, today)}") }
        item {
            KCard {
                Text("Total in your bank accounts", fontSize = 13.sp, color = p.muted)
                Text(fmt(bankTotal), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = p.text)
                if (trend.size >= 2) {
                    Text("After the 1st: ${fmt(trend.first())}", fontSize = 12.sp, color = p.faint)
                    Spacer(Modifier.height(12.dp))
                    val min = trend.minOrNull() ?: 0L
                    val max = trend.maxOrNull() ?: 0L
                    val floor = if (max > min) min - (max - min) / 3 else 0L
                    DayBars(values = trend, color = p.invest, highlightIndex = trend.lastIndex, floor = floor, height = 80.dp)
                    Text(
                        "Bank balance at the end of each day this month",
                        fontSize = 11.sp, color = p.faint, modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                banks.forEach { a ->
                    HorizontalDivider(color = p.line)
                    AccountRow(a, balances[a.id] ?: 0L, fmt) { editing = a }
                }
            }
        }
        if (cash.isNotEmpty()) item {
            AccountSection("Cash & wallets", cash, balances, fmt) { editing = it }
        }
        if (cards.isNotEmpty()) item {
            AccountSection("Credit card dues", cards, balances, fmt) { editing = it }
        }
        if (invest.isNotEmpty()) item {
            AccountSection("Savings & investments", invest, balances, fmt) { editing = it }
        }
        item {
            KCard {
                Text("Net worth · everything together", fontSize = 13.sp, color = p.muted)
                Text(fmt(usable + invested), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(12.dp))
                SplitBar(
                    listOf(usable.coerceAtLeast(0L) to p.saved, invested.coerceAtLeast(0L) to p.invest),
                    height = 8.dp
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Money to use", fontSize = 12.sp, color = p.saved, fontWeight = FontWeight.SemiBold)
                        Text(fmt(usable), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Text("Banks + cash − card dues", fontSize = 11.sp, color = p.faint)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Saved & invested", fontSize = 12.sp, color = p.invest, fontWeight = FontWeight.SemiBold)
                        Text(fmt(invested), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    }
                }
            }
        }
        if (hidden.isNotEmpty()) item {
            AccountSection("Hidden accounts", hidden, balances, fmt) { editing = it }
        }
        item {
            Column {
                OutlinedButton(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Add an account", color = p.accent, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Tap any account to set its opening balance and date. A balance is the opening " +
                        "balance plus every entry from that date on.",
                    fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                )
                val msg = message
                if (msg != null) {
                    Text(msg, fontSize = 12.sp, color = p.warn, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                }
            }
        }
    }

    val target = editing
    if (adding || target != null) {
        AccountDialog(
            account = target,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { a ->
                vm.saveAccount(a)
                adding = false
                editing = null
            },
            onDelete = { a ->
                adding = false
                editing = null
                vm.deleteAccount(a.id) { ok ->
                    if (ok) {
                        message = "Deleted ${a.name}."
                    } else {
                        vm.saveAccount(a.copy(archived = true))
                        message = "${a.name} has entries, so it was hidden instead of deleted."
                    }
                }
            }
        )
    }
}

@Composable
private fun AccountRow(a: Account, balance: Long, fmt: (Long) -> String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val isCard = a.type == AccountType.CARD
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(a.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text)
            Text(
                when {
                    isCard && balance < 0L -> "Amount due"
                    isCard -> "Nothing due"
                    else -> AccountType.label(a.type)
                },
                fontSize = 12.sp, color = p.faint
            )
        }
        Text(
            fmt(balance), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (balance < 0L) p.spend else p.text
        )
    }
}

@Composable
private fun AccountSection(
    title: String,
    list: List<Account>,
    balances: Map<Long, Long>,
    fmt: (Long) -> String,
    onEdit: (Account) -> Unit
) {
    val p = LocalPalette.current
    val total = list.sumOf { balances[it.id] ?: 0L }
    KCard(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                modifier = Modifier.weight(1f)
            )
            Text(
                fmt(total), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (total < 0L) p.spend else p.text
            )
        }
        Spacer(Modifier.height(6.dp))
        list.forEach { a ->
            HorizontalDivider(color = p.line)
            AccountRow(a, balances[a.id] ?: 0L, fmt) { onEdit(a) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountDialog(
    account: Account?,
    onDismiss: () -> Unit,
    onSave: (Account) -> Unit,
    onDelete: (Account) -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(account?.name ?: "") }
    var type by remember { mutableStateOf(account?.type ?: AccountType.BANK) }
    val shownOpening = account?.let { if (it.type == AccountType.CARD) -it.openingBalance else it.openingBalance } ?: 0L
    var openingText by remember { mutableStateOf(if (shownOpening == 0L) "" else Money.plain(shownOpening)) }
    var openingDate by remember {
        mutableStateOf(account?.let { LocalDate.ofEpochDay(it.openingDate) } ?: LocalDate.now().withDayOfMonth(1))
    }
    var hiddenFlag by remember { mutableStateOf(account?.archived ?: false) }
    var showDate by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (account == null) "Add account" else "Edit account") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SectionLabel("Type")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AccountType.all.forEach { t -> Pill(AccountType.label(t), type == t, onClick = { type = t }) }
                }
                OutlinedTextField(
                    value = openingText,
                    onValueChange = { v -> openingText = v.filter { it.isDigit() || it == '.' || it == '-' } },
                    label = {
                        Text(if (type == AccountType.CARD) "Amount owed on the opening date" else "Balance on the opening date")
                    },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Opening date: ${dayLabel(openingDate)}")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hide this account", modifier = Modifier.weight(1f), color = p.text)
                    Switch(checked = hiddenFlag, onCheckedChange = { hiddenFlag = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = Money.parseSigned(openingText) ?: 0L
                onSave(
                    Account(
                        id = account?.id ?: 0L,
                        name = name.trim().ifBlank { "Account" },
                        type = type,
                        openingBalance = if (type == AccountType.CARD) -value else value,
                        openingDate = openingDate.toEpochDay(),
                        archived = hiddenFlag,
                        sortOrder = account?.sortOrder ?: 100
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (account != null) {
                    TextButton(onClick = { onDelete(account) }) { Text("Delete", color = p.spend) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showDate) {
        DatePickerHost(initial = openingDate, onDismiss = { showDate = false }, onPick = { openingDate = it })
    }
}
