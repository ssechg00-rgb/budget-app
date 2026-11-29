package com.kosh.budget.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.Avatar
import com.kosh.budget.ui.components.BudgetBar
import com.kosh.budget.ui.components.DonutRing
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.PlainPlus
import com.kosh.budget.ui.components.PlusBox
import com.kosh.budget.ui.components.StatTile
import com.kosh.budget.ui.components.TopBarMenu
import com.kosh.budget.ui.theme.LocalMoneyFormat
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Home: this month measured against this month's income. Bank balances live on the Accounts screen. */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    onAdd: (type: String, categoryId: Long) -> Unit,
    onOpenDetail: (kind: String, key: String) -> Unit,
    onOpenAccounts: () -> Unit = {}
) {
    val p = LocalPalette.current
    @Suppress("UNUSED_VARIABLE") val fmtCode = LocalMoneyFormat.current
    val settings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val budgets by vm.budgets.collectAsState()

    var accFilter by rememberSaveable { mutableStateOf(-1L) }
    var sortBySpent by rememberSaveable { mutableStateOf(false) }
    var compact by rememberSaveable { mutableStateOf(false) }
    var incomeOpen by rememberSaveable { mutableStateOf(true) }
    var balanceOpen by rememberSaveable { mutableStateOf(true) }
    var spendOpen by rememberSaveable { mutableStateOf(true) }
    var monthMenu by remember { mutableStateOf(false) }
    var accMenu by remember { mutableStateOf(false) }

    val fmt: (Long) -> String = { Money.fmt(it) }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val scoped = remember(entries, accFilter) {
        if (accFilter < 0L) entries else entries.filter { it.accountId == accFilter || it.toAccountId == accFilter }
    }
    val stats = remember(month, scoped, accMap) { Stats.compute(month, scoped, accMap) }
    val planned = remember(month, budgets) { budgets.filter { it.monthKey == month }.associate { it.categoryId to it.amount } }
    val expenseCats = remember(categories) { categories.filter { it.kind == CategoryKind.EXPENSE && !it.archived } }
    val totalBudget = remember(planned, expenseCats) { expenseCats.sumOf { planned[it.id] ?: 0L } }
    val incomeCats = remember(categories) { categories.filter { it.kind == CategoryKind.INCOME } }

    // Choosing one account (say SBI) counts what other own accounts moved into it, e.g. Canara -> SBI.
    val ownList = remember(month, entries, accMap, accFilter) {
        if (accFilter >= 0L) Stats.ownTransfersIn(month, entries, accMap, accFilter) else emptyList()
    }
    val ownIn = ownList.sumOf { it.amount }
    val income = stats.income + ownIn
    val spent = stats.spent
    val saved = income - spent - stats.invested
    val kept = income - spent
    val remaining = if (totalBudget > 0L) totalBudget - spent else income - spent
    val keptPct = if (income > 0L) ((kept * 100.0) / income).roundToInt() else null
    val goal = settings.goalPercent

    val ringBase = if (totalBudget > 0L) totalBudget else income
    val spentPct = when {
        ringBase > 0L -> spent * 100.0 / ringBase
        spent > 0L -> 100.0
        else -> 0.0
    }
    val spentColor = when {
        spentPct > 100.0 -> p.danger
        spentPct >= 80.0 -> p.warn
        else -> p.income
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = { TopBarMenu(onMenu) },
            title = {
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable { monthMenu = true }.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(Stats.titleLabel(month), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = p.onAccent)
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose month", tint = p.onAccent)
                    }
                    DropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                        val now = Stats.monthKey(LocalDate.now())
                        for (i in 2 downTo -23) {
                            val key = Stats.shift(now, i)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        Stats.titleLabel(key),
                                        color = if (key == month) p.accent else p.text,
                                        fontWeight = if (key == month) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    vm.setMonth(key)
                                    monthMenu = false
                                }
                            )
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = onSearch) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = p.onAccent)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    DonutRing(
                        fraction = if (income > 0L) (saved.toFloat() / income.toFloat()) else 0f,
                        color = p.income, diameter = 158.dp, thickness = 14.dp
                    ) {
                        Text("Saving", fontSize = 13.sp, color = p.muted)
                        Text(fmt(saved), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = if (saved < 0L) p.danger else p.text, textAlign = TextAlign.Center)
                        Text(
                            if (income > 0L) "${((saved * 100.0) / income).roundToInt()}% of income" else "no income yet",
                            fontSize = 11.sp, color = p.faint
                        )
                    }
                    DonutRing(fraction = (spentPct / 100.0).toFloat(), color = spentColor, diameter = 158.dp, thickness = 14.dp) {
                        Text(if (spentPct > 100.0) "Overspent" else "Spent", fontSize = 13.sp, color = p.muted)
                        Text(String.format(Locale.ENGLISH, "%.0f%%", spentPct), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = spentColor)
                        Text(fmt(spent), fontSize = 12.sp, color = p.faint)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TileRow(
                        "Income spent", if (income > 0L) String.format(Locale.ENGLISH, "%.2f %%", spent * 100.0 / income) else "—",
                        "Remaining to spend", fmt(remaining), rightColor = if (remaining < 0L) p.danger else Color.Unspecified
                    )
                    TileRow("Net Disposable Income", fmt(income), "Provisional balance", fmt(kept), rightColor = if (kept < 0L) p.danger else Color.Unspecified)
                    TileRow("Total Expenditure", fmt(spent), "Total budgeted", fmt(totalBudget))
                    TileRow(
                        "Invested", fmt(stats.invested),
                        "Saved + invested", if (keptPct != null) "$keptPct% · goal $goal%" else "—",
                        rightColor = if (keptPct == null) Color.Unspecified else if (keptPct >= goal) p.income else p.warn
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { sortBySpent = !sortBySpent }) {
                        Text(if (sortBySpent) "Sort: most spent" else "Sort: default", color = p.accent, fontSize = 13.sp)
                    }
                    TextButton(onClick = { compact = !compact }) {
                        Text(if (compact) "Compact" else "Detailed", color = p.accent, fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { accMenu = true }) {
                            Text(
                                accounts.firstOrNull { it.id == accFilter }?.name ?: "All accounts",
                                color = p.accent, fontSize = 13.sp, maxLines = 1
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = p.accent)
                        }
                        DropdownMenu(expanded = accMenu, onDismissRequest = { accMenu = false }) {
                            DropdownMenuItem(text = { Text("All accounts", color = p.text) }, onClick = { accFilter = -1L; accMenu = false })
                            for (a in accounts.filter { !it.archived }) {
                                DropdownMenuItem(text = { Text(a.name, color = p.text) }, onClick = { accFilter = a.id; accMenu = false })
                            }
                        }
                    }
                }
            }

            // Balance on the 1st of the month (not part of income)
            item {
                val firstDay = remember(month) { Stats.monthOf(month).atDay(1).toEpochDay() }
                val onFirst = remember(accounts, entries, accFilter, firstDay) {
                    accounts.filter { !it.archived && Stats.isPool(it) && (accFilter < 0L || it.id == accFilter) }
                        .map { it to Stats.balanceAt(it, entries, firstDay - 1) }
                        .filter { (a, bal) -> bal != 0L || a.type == AccountType.BANK }
                }
                if (onFirst.isNotEmpty()) {
                    SectionCard(
                        title = "Balance on 1 ${Stats.shortLabel(month)}", amount = fmt(onFirst.sumOf { it.second }),
                        amountColor = p.text, open = balanceOpen, onToggle = { balanceOpen = !balanceOpen }, onAdd = null
                    ) {
                        for ((a, bal) in onFirst) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(a.name, size = 36.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(a.name, fontSize = 15.sp, color = p.text, modifier = Modifier.weight(1f))
                                Text(fmt(bal), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (bal < 0L) p.danger else p.text)
                            }
                        }
                        Text(
                            "Money in your accounts at the start of the month. It is not part of Net Disposable Income.",
                            fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                        TextButton(onClick = onOpenAccounts, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text("Balance not right? Set it on the Accounts screen", fontSize = 13.sp, color = p.accent)
                        }
                    }
                }
            }

            // Money received: salary of the last week of last month, then everything from other sources
            item {
                SectionCard(
                    title = "Net Disposable Income", amount = fmt(income), amountColor = p.income, open = incomeOpen,
                    onToggle = { incomeOpen = !incomeOpen }, onAdd = { onAdd(EntryType.INCOME, 0L) }
                ) {
                    val rows = incomeCats.filter { (stats.incomeByCategory[it.id] ?: 0L) > 0L }
                        .sortedByDescending { stats.incomeByCategory[it.id] ?: 0L }
                    val payNames = setOf("arrears", "allowances & claims")
                    val pay = rows.filter { it.name.contains("salary", ignoreCase = true) || it.name.lowercase() in payNames }
                    val other = rows.filterNot { it in pay }
                    if (rows.isEmpty() && ownIn == 0L) {
                        Text(
                            "No income received in this month yet. Tap + to add salary or any other money received.",
                            fontSize = 13.sp, color = p.faint, modifier = Modifier.padding(14.dp)
                        )
                    }
                    if (pay.isNotEmpty()) {
                        IncomeHeader("Salary & pay", fmt(pay.sumOf { stats.incomeByCategory[it.id] ?: 0L }))
                        for (c in pay) IncomeRow(c.name, fmt(stats.incomeByCategory[c.id] ?: 0L)) { onOpenDetail("income", c.id.toString()) }
                    }
                    if (other.isNotEmpty() || ownIn > 0L) {
                        IncomeHeader("Other sources", fmt(other.sumOf { stats.incomeByCategory[it.id] ?: 0L } + ownIn))
                        for (c in other) IncomeRow(c.name, fmt(stats.incomeByCategory[c.id] ?: 0L)) { onOpenDetail("income", c.id.toString()) }
                        if (ownIn > 0L) IncomeRow("From my own accounts", fmt(ownIn)) { onOpenDetail("own", accFilter.toString()) }
                    }
                }
            }

            // Spending
            item {
                SectionCard(
                    title = "Total Expenditure", amount = fmt(spent), amountColor = p.text, open = spendOpen,
                    onToggle = { spendOpen = !spendOpen }, onAdd = { onAdd(EntryType.EXPENSE, 0L) },
                    belowHeader = { BudgetBar(spent, totalBudget, Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) }
                ) {
                    val groups = expenseCats.groupBy { it.groupName }.entries.toList().let { list ->
                        if (sortBySpent) list.sortedByDescending { e -> e.value.sumOf { stats.spentByCategory[it.id] ?: 0L } } else list
                    }
                    for ((name, cats) in groups) {
                        val gSpent = cats.sumOf { stats.spentByCategory[it.id] ?: 0L }
                        val gPlanned = cats.sumOf { planned[it.id] ?: 0L }
                        GroupBlock(
                            name = name, spent = gSpent, planned = gPlanned, fmt = fmt,
                            onOpen = { onOpenDetail("group", name) },
                            onAdd = { onAdd(EntryType.EXPENSE, cats.firstOrNull()?.id ?: 0L) }
                        ) {
                            if (!compact) {
                                for (c in cats) {
                                    val cs = stats.spentByCategory[c.id] ?: 0L
                                    val cp = planned[c.id] ?: 0L
                                    if (cs > 0L || cp > 0L) {
                                        Row(
                                            Modifier.fillMaxWidth().clickable { onOpenDetail("cat", c.id.toString()) }.padding(horizontal = 14.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(c.name, fontSize = 13.sp, color = p.muted, modifier = Modifier.weight(1f))
                                            Text(
                                                if (cp > 0L) "${fmt(cs)} / ${fmt(cp)}" else fmt(cs),
                                                fontSize = 13.sp, color = if (cp > 0L && cs > cp) p.danger else p.text
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Saved and invested
            item {
                val investedBy = remember(scoped, month, accMap) {
                    val m = LinkedHashMap<Long, Long>()
                    for (e in scoped) {
                        if (e.monthKey != month || e.type != EntryType.TRANSFER) continue
                        val to = e.toAccountId?.let { accMap[it] } ?: continue
                        if (to.type == AccountType.INVEST && accMap[e.accountId]?.type != AccountType.INVEST) {
                            m[to.id] = (m[to.id] ?: 0L) + e.amount
                        }
                    }
                    m
                }
                SectionCard(
                    title = "Savings & investments", amount = fmt(kept), amountColor = p.text, open = true,
                    onToggle = null, onAdd = null
                ) {
                    InfoRow("Saved in bank", fmt(saved), if (saved < 0L) p.danger else p.income)
                    InfoRow("Invested", fmt(stats.invested), p.invest)
                    for ((id, amt) in investedBy) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                            Text("• " + (accMap[id]?.name ?: "Investment"), fontSize = 13.sp, color = p.muted, modifier = Modifier.weight(1f))
                            Text(fmt(amt), fontSize = 13.sp, color = p.muted)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun TileRow(l1: String, v1: String, l2: String, v2: String, rightColor: Color = Color.Unspecified, leftColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile(l1, v1, Modifier.weight(1f), leftColor)
        StatTile(l2, v2, Modifier.weight(1f), rightColor)
    }
}

@Composable
private fun IncomeHeader(label: String, amount: String) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted, modifier = Modifier.weight(1f))
        Text(amount, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
    }
}

@Composable
private fun IncomeRow(name: String, amount: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Text(name, fontSize = 15.sp, color = p.text, modifier = Modifier.weight(1f))
        Text(amount, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.income)
    }
}

@Composable
private fun InfoRow(label: String, value: String, color: Color) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, color = p.text, modifier = Modifier.weight(1f))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** A rounded block with a header (title, amount, arrow, +) and a body that folds away. */
@Composable
private fun SectionCard(
    title: String,
    amount: String,
    amountColor: Color,
    open: Boolean,
    onToggle: (() -> Unit)?,
    onAdd: (() -> Unit)?,
    belowHeader: @Composable () -> Unit = {},
    body: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.surface)) {
        Row(
            Modifier.fillMaxWidth().let { if (onToggle != null) it.clickable(onClick = onToggle) else it }
                .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                Text(amount, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = amountColor)
            }
            if (onToggle != null) {
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (open) "Collapse" else "Expand", tint = p.muted
                )
                Spacer(Modifier.width(8.dp))
            }
            if (onAdd != null) PlusBox(onClick = onAdd)
        }
        belowHeader()
        if (open) {
            Spacer(Modifier.height(4.dp))
            body()
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun GroupBlock(
    name: String,
    spent: Long,
    planned: Long,
    fmt: (Long) -> String,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
    detail: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        HorizontalDivider(color = p.line)
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 14.dp, end = 4.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.weight(1f))
                PlainPlus(onClick = onAdd)
            }
            Row(Modifier.fillMaxWidth().padding(end = 10.dp)) {
                Mini("Spent", fmt(spent), Modifier.weight(1f))
                Mini("Planned", fmt(planned), Modifier.weight(1f))
                Mini("Remaining", fmt(planned - spent), Modifier.weight(1f), if (planned > 0L && spent > planned) p.danger else Color.Unspecified)
            }
            Spacer(Modifier.height(8.dp))
            BudgetBar(spent, planned, Modifier.padding(end = 10.dp))
            Spacer(Modifier.height(6.dp))
        }
        detail()
    }
}

@Composable
private fun Mini(label: String, value: String, modifier: Modifier, color: Color = Color.Unspecified) {
    val p = LocalPalette.current
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = p.faint)
        Text(value, fontSize = 14.sp, color = if (color == Color.Unspecified) p.text else color, maxLines = 1)
    }
}
