package com.kosh.budget.ui.entries

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Entry
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.MonthSwitcher
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.components.dayLabel
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntriesScreen(vm: MainViewModel, onOpen: (Long) -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    var filter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }

    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val catMap = remember(categories) { categories.associateBy { it.id } }
    val stats = remember(month, entries, accMap, categories) { Stats.compute(month, entries, accMap, categories) }
    val q = query.trim().lowercase()
    val shown = remember(month, entries, filter, accMap, catMap, q) {
        val pool = if (q.isEmpty()) entries.filter { it.monthKey == month } else entries
        pool.filter { e ->
            when (filter) {
                "expense" -> e.type == EntryType.EXPENSE
                "income" -> e.type == EntryType.INCOME
                "transfer" -> e.type == EntryType.TRANSFER
                "cash" -> accMap[e.accountId]?.type == AccountType.CASH ||
                    e.toAccountId?.let { accMap[it] }?.type == AccountType.CASH
                else -> true
            }
        }.filter { e ->
            q.isEmpty() ||
                e.note.lowercase().contains(q) ||
                (e.categoryId?.let { catMap[it]?.name?.lowercase()?.contains(q) } ?: false) ||
                (accMap[e.accountId]?.name?.lowercase()?.contains(q) ?: false) ||
                Money.plain(e.amount).contains(q)
        }
    }
    
    // FIX: Sort day groups explicitly so headers stay ordered during cross-month search
    val byDay = remember(shown) {
        shown.groupBy { it.date }.toSortedMap(compareByDescending { it })
    }
    
    val today = LocalDate.now()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            ScreenHeader(title = "Entries", subtitle = "Income ${fmt(stats.income)} · spent ${fmt(stats.spent)}")
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search description, category, account or amount") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (q.isEmpty()) {
            item {
                MonthSwitcher(month, onPrev = { vm.shiftMonth(-1) }, onNext = { vm.shiftMonth(1) })
            }
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to "All",
                    "expense" to "Expenses",
                    "income" to "Income",
                    "transfer" to "Transfers",
                    "cash" to "Cash"
                ).forEach { (key, label) ->
                    Pill(label, filter == key, onClick = { filter = key })
                }
            }
        }
        if (byDay.isEmpty()) {
            item {
                Text(
                    if (entries.isEmpty()) "No entries yet. Tap + to add your first income or expense."
                    else if (q.isNotEmpty()) "Nothing matches your search."
                    else "Nothing here for this month.",
                    fontSize = 14.sp, color = p.muted,
                    modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
                )
            }
        }
        for ((day, list) in byDay) {
            item(key = "day-$day") {
                Text(
                    dayLabel(LocalDate.ofEpochDay(day), today),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }
            item(key = "list-$day") {
                KCard(padding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
                    list.forEachIndexed { i, e ->
                        EntryRow(
                            e = e,
                            categoryName = e.categoryId?.let { catMap[it]?.name },
                            accountName = accMap[e.accountId]?.name ?: "?",
                            toName = e.toAccountId?.let { accMap[it]?.name },
                            fmt = fmt,
                            onClick = { onOpen(e.id) }
                        )
                        if (i < list.lastIndex) HorizontalDivider(color = p.line)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    e: Entry,
    categoryName: String?,
    accountName: String,
    toName: String?,
    fmt: (Long) -> String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val title = when {
        e.note.isNotBlank() -> e.note
        e.type == EntryType.TRANSFER -> "Transfer"
        else -> categoryName ?: "Entry"
    }
    val sub = when (e.type) {
        EntryType.TRANSFER -> "$accountName → ${toName ?: "?"}"
        else -> listOfNotNull(if (e.note.isNotBlank()) categoryName else null, accountName).joinToString(" · ")
    }
    val amount = when (e.type) {
        EntryType.INCOME -> "+" + fmt(e.amount)
        EntryType.EXPENSE -> "−" + fmt(e.amount)
        else -> fmt(e.amount)
    }
    val color = when (e.type) {
        EntryType.INCOME -> p.income
        EntryType.EXPENSE -> p.spend
        else -> p.invest
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 12.sp, color = p.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Text(amount, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}
