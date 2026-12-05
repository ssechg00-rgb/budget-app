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
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.components.SectionLabel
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
    val month by vm.month.collectAsState()
    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }
    val today = LocalDate.now()

    val balances = remember(accounts, entries) { Stats.balances(accounts, entries) }
    // Accounts that were never used and hold nothing are tucked away until asked for.
    val used = remember(entries) {
        val ids = mutableSetOf<Long>()
        for (e in entries) {
            ids.add(e.accountId)
            val to = e.toAccountId
            if (to != null) ids.add(to)
        }
        ids
    }
    var showEmpty by remember { mutableStateOf(false) }
    val visible = accounts.filter { !it.archived }
    fun isEmpty(a: Account): Boolean = a.type != AccountType.BANK && (balances[a.id] ?: 0L) == 0L && a.id !in used
    fun shown(a: Account): Boolean = showEmpty || !isEmpty(a)
    val emptyCount = visible.count { isEmpty(it) }
    val banks = visible.filter { it.type == AccountType.BANK }
    val cash = visible.filter { (it.type == AccountType.CASH || it.type == AccountType.WALLET) && shown(it) }
    val cards = visible.filter { it.type == AccountType.CARD && shown(it) }
    val invest = visible.filter { it.type == AccountType.INVEST && shown(it) }
    val hidden = accounts.filter { it.archived }
    fun total(list: List<Account>): Long = list.sumOf { balances[it.id] ?: 0L }
    
    // FIX: Net worth should include positive card balances (paid ahead), not just negative dues
    val cardNet = visible.filter { it.type == AccountType.CARD }.sumOf { balances[it.id] ?: 0L }
    // A bank account with no balance set yet would only add a made-up figure.
    val bankTotal = total(banks.filter { it.openingBalance != 0L })
    val cashTotal = total(visible.filter { it.type == AccountType.CASH || it.type == AccountType.WALLET })
    val usable = bankTotal + cashTotal + cardNet
    val invested = total(visible.filter { it.type == AccountType.INVEST })

    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Balances", subtitle = "As of ${dayLabel(today, today)}") }
        // Balance on the 1st of the month chosen on Home (bank, cash, UPI Lite), and how it changed since.
        item {
            val ym = Stats.monthOf(month)
            val first = ym.atDay(1).toEpochDay()
            val last = minOf(today, ym.atEndOfMonth()).toEpochDay()
            val pool = visible.filter { Stats.isPool(it) }
            val rows = pool.map { a -> Triple(a, Stats.balanceAt(a, entries, first - 1), Stats.balanceAt(a, entries, last)) }
                .filter { (a, b, _) -> a.type == AccountType.BANK || b != 0L }
            val known = rows.filter { it.first.type != AccountType.BANK || it.first.openingBalance != 0L }
            val onFirst = known.sumOf { it.second }
            val atLast = known.sumOf { it.third }
            KCard {
                Text("Balance on 1 ${Stats.shortLabel(month)} ${ym.year}", fontSize = 13.sp, color = p.muted)
                Text(fmt(onFirst), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(4.dp))
                rows.forEach { (a, b, _) ->
                    val unset = a.type == AccountType.BANK && a.openingBalance == 0L
                    HorizontalDivider(color = p.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { editing = a }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text)
                            if (unset) Text("Balance not set. Tap to set it.", fontSize = 12.sp, color = p.warn)
                        }
                        Text(if (unset) "—" else fmt(b), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (b < 0L && !unset) p.spend else p.text)
                    }
                }
                HorizontalDivider(color = p.line)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(if (last >= today.toEpochDay()) "Balance now" else "Balance at month end", fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
                    Text(fmt(atLast), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                }
                val change = atLast - onFirst
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("Change this month", fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
                    Text((if (change > 0L) "+" else "") + fmt(change), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (change < 0L) p.danger else p.income)
                }
                Text(
                    "Bank, cash and UPI Lite at the start of ${Stats.label(month)}. Not part of Net Disposable Income. Tap an account to set its balance.",
                    fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        item {
            KCard {
                Text("Total in your bank accounts", fontSize = 13.sp, color = p.muted)
                Text(
                    fmt(bankTotal), fontSize = 32.sp, fontWeight = FontWeight.Bold,
                    color = if (bankTotal < 0L) p.spend else p.text
                )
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
            AccountSection("Credit cards", cards, balances, fmt, dues = true) { editing = it }
        }
        if (invest.isNotEmpty()) item {
            AccountSection("Savings & investments", invest, balances, fmt) { editing = it }
        }
        item {
            KCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Net worth, everything together", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        color = p.text, modifier = Modifier.weight(1f)
                    )
                    Text(fmt(usable + invested), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
                }
                Text(
                    "Banks and cash, including card balances " + fmt(usable) + ". Savings and investments " + fmt(invested) + ".",
                    fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        if (hidden.isNotEmpty()) item {
            AccountSection("Hidden accounts", hidden, balances, fmt) { editing = it }
        }
        item {
            Column {
                if (emptyCount > 0) {
                    TextButton(onClick = { showEmpty = !showEmpty }) {
                        Text(
                            if (showEmpty) "Hide empty accounts" else "Show $emptyCount empty accounts",
                            color = p.accent
                        )
                    }
                }
                OutlinedButton(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Add an account", color = p.accent, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Tap an account to change its name or starting balance.",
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
        val todayDay = today.toEpochDay()
        AccountDialog(
            account = target,
            currentBalance = target?.let { if (it.type == AccountType.BANK && it.openingBalance == 0L) null else balances[it.id] },
            flowsFrom = { from -> if (target == null) 0L else Stats.flowSince(entries, target.id, from, todayDay) },
            onInvestValue = { a, value -> vm.setInvestmentValue(a, value) },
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
    val caption = when {
        isCard && balance < 0L -> "Amount due"
        isCard && balance > 0L -> "Paid ahead"
        isCard -> "Nothing due"
        a.type == AccountType.BANK && a.openingBalance == 0L -> "Balance not set yet. Tap and type today's balance."
        else -> null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(a.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text)
            if (caption != null) {
                Text(caption, fontSize = 12.sp, color = if (isCard) p.faint else p.warn)
            }
        }
        val unset = a.type == AccountType.BANK && a.openingBalance == 0L
        Text(
            if (unset) "—" else fmt(balance), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (balance < 0L && !unset) p.spend else p.text
        )
    }
}

@Composable
private fun AccountSection(
    title: String,
    list: List<Account>,
    balances: Map<Long, Long>,
    fmt: (Long) -> String,
    dues: Boolean = false,
    onEdit: (Account) -> Unit
) {
    val p = LocalPalette.current
    // FIX: Show true net balance for cards (including paid-ahead balances)
    val total = list.sumOf { balances[it.id] ?: 0L }
    KCard(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (dues && total == 0L) "Nothing due" else fmt(total), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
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
fun AccountDialog(
    account: Account?,
    onDismiss: () -> Unit,
    onSave: (Account) -> Unit,
    onDelete: (Account) -> Unit,
    currentBalance: Long? = null,
    flowsFrom: ((Long) -> Long)? = null,
    onInvestValue: ((Account, Long) -> Unit)? = null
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
    // "today": type the balance your bank app shows now; "date": the balance on a chosen day.
    var mode by remember { mutableStateOf("today") }
    val shownNow = currentBalance?.let { if (account?.type == AccountType.CARD) -it else it } ?: shownOpening
    var todayText by remember { mutableStateOf(if (shownNow == 0L) "" else Money.plain(shownNow)) }
    // For an investment that already has a value, the change is growth (returns), not money you put in.
    var asReturns by remember { mutableStateOf(account?.type == AccountType.INVEST && (currentBalance ?: 0L) != 0L) }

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
                    AccountType.all.forEach { t -> 
                        Pill(AccountType.label(t), type == t, onClick = { 
                            type = t
                            // FIX: Strip stray minus if switching to CARD
                            if (t == AccountType.CARD && openingText.startsWith("-")) {
                                openingText = openingText.removePrefix("-")
                            }
                        }) 
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Balance today", mode == "today", onClick = { mode = "today" })
                    Pill("Balance on a date", mode == "date", onClick = { mode = "date" })
                }
                if (mode == "today") {
                    OutlinedTextField(
                        value = todayText,
                        onValueChange = { v ->
                            todayText = v.filter { it.isDigit() || it == '.' || (it == '-' && type != AccountType.CARD) }
                        },
                        label = {
                            Text(
                                when (type) {
                                    AccountType.CARD -> "Amount owed today"
                                    AccountType.INVEST -> "Value today (from your statement or app)"
                                    else -> "Balance today (as in your bank app)"
                                }
                            )
                        },
                        prefix = { Text("₹ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (type == AccountType.INVEST && account != null && onInvestValue != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Count the change as returns", color = p.text, fontSize = 14.sp)
                                Text(
                                    if (asReturns) "The difference from the last value is shown as growth in Reports."
                                    else "The value is set without counting any growth.",
                                    fontSize = 12.sp, color = p.faint
                                )
                            }
                            Switch(checked = asReturns, onCheckedChange = { asReturns = it })
                        }
                    } else {
                        Text(
                            "Kosh works out the earlier balances from your entries, so Balance on the 1st and every month stay right.",
                            fontSize = 12.sp, color = p.faint
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = openingText,
                        onValueChange = { v ->
                            // FIX: Prevent minus sign for CARD opening balance
                            openingText = v.filter { it.isDigit() || it == '.' || (it == '-' && type != AccountType.CARD) }
                        },
                        label = {
                            Text(if (type == AccountType.CARD) "Amount owed at the start of this date" else "Balance at the start of this date")
                        },
                        prefix = { Text("₹ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Date: ${dayLabel(openingDate)}")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hide this account", modifier = Modifier.weight(1f), color = p.text)
                    Switch(checked = hiddenFlag, onCheckedChange = { hiddenFlag = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (mode == "today" && asReturns && account != null && type == AccountType.INVEST && onInvestValue != null) {
                    // Keep the balance history; book the change as returns inside the investment account.
                    val saved = account.copy(name = name.trim().ifBlank { "Account" }, type = type, archived = hiddenFlag)
                    onSave(saved)
                    onInvestValue(saved, Money.parseSigned(todayText) ?: 0L)
                    return@TextButton
                }
                val opening = if (mode == "today") {
                    val typed = Money.parseSigned(todayText) ?: 0L
                    val now = if (type == AccountType.CARD) -typed else typed
                    // Balance at the start of the opening date = today's balance minus everything since then.
                    now - (flowsFrom?.invoke(openingDate.toEpochDay()) ?: 0L)
                } else {
                    val value = Money.parseSigned(openingText) ?: 0L
                    if (type == AccountType.CARD) -value else value
                }
                onSave(
                    Account(
                        id = account?.id ?: 0L,
                        name = name.trim().ifBlank { "Account" },
                        type = type,
                        openingBalance = opening,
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
