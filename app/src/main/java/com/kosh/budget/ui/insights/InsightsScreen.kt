package com.kosh.budget.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.MonthStats
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.MonthSwitcher
import com.kosh.budget.ui.components.ProgressBar
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.theme.LocalPalette
import kotlin.math.roundToInt

@Composable
fun InsightsScreen(vm: MainViewModel) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val catMap = remember(categories) { categories.associateBy { it.id } }
    val notCounted = remember(categories) { Stats.notCountedIds(categories) }
    val six = remember(month, entries, accMap, categories) {
        (5 downTo 0).map { Stats.compute(Stats.shift(month, -it), entries, accMap, categories) }
    }
    val current = six.last()
    val spentRows = remember(current, catMap) {
        current.spentByCategory.entries
            .groupBy { catMap[it.key]?.groupName ?: "Other" }
            .map { (group, list) -> group to list.sumOf { it.value } }
            .sortedByDescending { it.second }
    }
    val incomeRows = remember(current, catMap, notCounted) {
        current.incomeByCategory
            .filter { it.key !in notCounted }
            .map { (id, amount) -> (catMap[id]?.name ?: "Other") to amount }
            .sortedByDescending { it.second }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Insights") }
        item { MonthSwitcher(month, onPrev = { vm.shiftMonth(-1) }, onNext = { vm.shiftMonth(1) }) }
        item { SavedCard(current, entries, accMap, categories, fmt) }
        item { KeptCard(six, settings.goalPercent) }
        item {
            BreakdownCard(
                title = "Where the money went",
                rows = spentRows,
                total = current.spent,
                color = p.spend,
                fmt = fmt,
                empty = "No spending entered for this month yet."
            )
        }
        item {
            BreakdownCard(
                title = "Income by source",
                rows = incomeRows,
                total = current.earned,
                color = p.income,
                fmt = fmt,
                empty = "No income entered for this month yet."
            )
        }
    }
}

@Composable
private fun KeptCard(months: List<MonthStats>, goal: Int) {
    val p = LocalPalette.current
    val maxTotal = (months.maxOfOrNull { maxOf(it.income, it.spent + it.putAside) } ?: 0L).coerceAtLeast(1L)
    KCard {
        Text("How much of your income you kept", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend("Spent", p.spend)
            Legend("Invested & insured", p.invest)
            Legend("Saved in bank", p.saved)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().height(160.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            months.forEach { m ->
                Column(
                    Modifier.fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    // The number on top is the share of income left in the bank (the green part).
                    val bankPct = if (m.income > 0L) ((m.saved * 100.0) / m.income).roundToInt() else null
                    Text(
                        if (bankPct != null) "$bankPct%" else "–",
                        fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = if (bankPct != null && bankPct >= 0) p.saved else p.danger
                    )
                    Spacer(Modifier.height(4.dp))
                    val total = maxOf(m.income, m.spent + m.putAside)
                    val frac = (total.toFloat() / maxTotal.toFloat()).coerceIn(0.03f, 1f)
                    Column(
                        Modifier
                            .width(26.dp)
                            .fillMaxHeight(frac * 0.65f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(p.line)
                    ) {
                        val saved = (m.income - m.spent - m.putAside).coerceAtLeast(0L)
                        val parts = listOf(saved to p.saved, m.putAside to p.invest, m.spent to p.spend)
                            .filter { it.first > 0L }
                        parts.forEach { (v, c) ->
                            Box(Modifier.fillMaxWidth().weight(v.toFloat()).background(c))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(Stats.shortLabel(m.monthKey), fontSize = 11.sp, color = p.faint)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val last = months.last()
        if (last.income > 0L) {
            fun pct(v: Long) = ((v * 100.0) / last.income).roundToInt()
            val kept = pct(last.putAside + last.saved)
            Text(
                "${Stats.label(last.monthKey)}: saved in bank ${pct(last.saved)}%, invested & insured ${pct(last.putAside)}%, " +
                    "spent ${pct(last.spent)}% of Net Disposable Income. Kept (bank + invested) $kept%, goal $goal%.",
                fontSize = 12.sp, color = if (kept >= goal) p.text else p.warn
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(
            "Each bar is that month's Net Disposable Income. The number on top is the part saved in the bank.",
            fontSize = 12.sp, color = p.muted
        )
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = LocalPalette.current.muted)
    }
}

@Composable
private fun BreakdownCard(
    title: String,
    rows: List<Pair<String, Long>>,
    total: Long,
    color: Color,
    fmt: (Long) -> String,
    empty: String
) {
    val p = LocalPalette.current
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.weight(1f))
            Text(fmt(total), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        }
        if (rows.isEmpty()) {
            Text(empty, fontSize = 13.sp, color = p.faint, modifier = Modifier.padding(top = 8.dp))
        }
        rows.forEach { (label, amount) ->
            val pct = if (total > 0L) ((amount * 100.0) / total).roundToInt() else 0
            Column(Modifier.padding(top = 12.dp)) {
                Row {
                    Text(label, fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
                    Text("${fmt(amount)} · $pct%", fontSize = 13.sp, color = p.muted)
                }
                Spacer(Modifier.height(6.dp))
                ProgressBar(if (total > 0L) amount.toFloat() / total.toFloat() else 0f, color)
            }
        }
    }
}

/** What is left in the bank this month: Net Disposable Income less spending, investments and insurance. */
@Composable
private fun SavedCard(
    m: MonthStats,
    entries: List<com.kosh.budget.data.Entry>,
    accMap: Map<Long, com.kosh.budget.data.Account>,
    categories: List<com.kosh.budget.data.Category>,
    fmt: (Long) -> String
) {
    val p = LocalPalette.current
    val investedBy = remember(entries, m.monthKey, accMap) {
        val out = LinkedHashMap<Long, Long>()
        for (e in entries) {
            if (e.monthKey != m.monthKey || e.type != com.kosh.budget.data.EntryType.TRANSFER) continue
            val to = e.toAccountId?.let { accMap[it] } ?: continue
            if (to.type == com.kosh.budget.data.AccountType.INVEST && accMap[e.accountId]?.type != com.kosh.budget.data.AccountType.INVEST) {
                out[to.id] = (out[to.id] ?: 0L) + e.amount
            }
        }
        out
    }
    val saved = m.saved
    KCard {
        Text("Saved in bank this month", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Text(fmt(saved), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (saved < 0L) p.danger else p.income)
        Spacer(Modifier.height(8.dp))
        @Composable
        fun row(label: String, value: String, color: Color = p.text, small: Boolean = false) {
            Row(Modifier.fillMaxWidth().padding(vertical = if (small) 2.dp else 5.dp)) {
                Text(label, fontSize = if (small) 13.sp else 14.sp, color = if (small) p.muted else p.text, modifier = Modifier.weight(1f))
                Text(value, fontSize = if (small) 13.sp else 14.sp, fontWeight = if (small) FontWeight.Normal else FontWeight.SemiBold, color = if (small) p.muted else color)
            }
        }
        row("Net Disposable Income", fmt(m.income))
        row("Spent", "-" + fmt(m.spent))
        row("Invested (mutual funds, demat, RD, PPF, NPS…)", "-" + fmt(m.invested), p.invest)
        for ((id, amt) in investedBy) row("• " + (accMap[id]?.name ?: "Investment"), fmt(amt), small = true)
        row("Insurance", "-" + fmt(m.insured), p.invest)
        for (c in categories.filter { (m.insuredByCategory[it.id] ?: 0L) > 0L }) {
            row("• " + c.name, fmt(m.insuredByCategory[c.id] ?: 0L), small = true)
        }
        Text(
            "What is left of Net Disposable Income after spending, investing and insurance.",
            fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(top = 6.dp)
        )
    }
}
