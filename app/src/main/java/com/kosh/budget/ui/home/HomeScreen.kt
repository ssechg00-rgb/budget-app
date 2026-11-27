package com.kosh.budget.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.Budget
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.MonthStats
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.DayBars
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.MonthSwitcher
import com.kosh.budget.ui.components.ProgressBar
import com.kosh.budget.ui.components.SplitBar
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/** Home: this month measured against this month's income. No bank balances here. */
@Composable
fun HomeScreen(vm: MainViewModel, onSettings: () -> Unit, onPlan: (Int) -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val budgets by vm.budgets.collectAsState()

    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val stats = remember(month, entries, accMap) { Stats.compute(month, entries, accMap) }
    val prev1 = remember(month, entries, accMap) { Stats.compute(Stats.shift(month, -1), entries, accMap) }
    val prev2 = remember(month, entries, accMap) { Stats.compute(Stats.shift(month, -2), entries, accMap) }
    val today = LocalDate.now()
    val ym = Stats.monthOf(month)
    val isCurrent = YearMonth.from(today) == ym

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Kosh", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.text)
                    Text("Personal budget", fontSize = 12.sp, color = p.faint)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings and themes", tint = p.text)
                }
            }
        }
        item {
            val left = ym.lengthOfMonth() - today.dayOfMonth + 1
            MonthSwitcher(
                monthKey = month,
                onPrev = { vm.shiftMonth(-1) },
                onNext = { vm.shiftMonth(1) },
                subtitle = if (isCurrent) (if (left == 1) "Last day of the month" else "$left days left") else null
            )
        }
        item { IncomeCard(stats, prev1, prev2, settings.goalPercent, fmt) }
        item { DailyCard(stats, ym, today, isCurrent, fmt) }
        item { BudgetCard(month, stats, categories, budgets, fmt, onPlan = { onPlan(month) }) }
    }
}

@Composable
private fun IncomeCard(s: MonthStats, prev1: MonthStats, prev2: MonthStats, goal: Int, fmt: (Long) -> String) {
    val p = LocalPalette.current
    KCard {
        Text("Income received this month", fontSize = 13.sp, color = p.muted)
        Text(fmt(s.income), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = p.text)
        if (s.income == 0L) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Add your salary and other money received with the + button, then choose Income at the top.",
                fontSize = 13.sp, color = p.faint
            )
            if (s.spent > 0L) {
                Spacer(Modifier.height(8.dp))
                Text("Spent so far: ${fmt(s.spent)}", fontSize = 14.sp, color = p.spend)
            }
        } else {
            Spacer(Modifier.height(14.dp))
            SplitBar(listOf(s.spent to p.spend, s.invested to p.invest, s.saved.coerceAtLeast(0L) to p.saved))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SplitStat("Spent", s.spent, s.income, p.spend, fmt, Modifier.weight(1f))
                SplitStat("Invested", s.invested, s.income, p.invest, fmt, Modifier.weight(1f))
                SplitStat("Saved in bank", s.saved, s.income, p.saved, fmt, Modifier.weight(1f))
            }
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = p.line)
            val pct = s.keptPercent ?: 0
            val onTrack = pct >= goal
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Saved + invested", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text)
                    val history = listOfNotNull(
                        prev1.keptPercent?.let { "${Stats.shortLabel(prev1.monthKey)} $it%" },
                        prev2.keptPercent?.let { "${Stats.shortLabel(prev2.monthKey)} $it%" }
                    ).joinToString(" · ")
                    if (history.isNotEmpty()) Text(history, fontSize = 12.sp, color = p.faint)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${fmt(s.kept)} · $pct%",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (onTrack) p.income else p.warn
                    )
                    Text(
                        if (onTrack) "Goal $goal% · on track" else "Goal $goal% · below goal",
                        fontSize = 11.sp, color = if (onTrack) p.income else p.warn
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitStat(label: String, value: Long, total: Long, color: Color, fmt: (Long) -> String, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, color = p.muted, maxLines = 1)
        }
        Text(fmt(value), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (value < 0L) p.spend else p.text)
        val pct = if (total > 0L) ((value * 100.0) / total).roundToInt() else 0
        Text("$pct% of income", fontSize = 11.sp, color = p.faint)
    }
}

@Composable
private fun DailyCard(s: MonthStats, ym: YearMonth, today: LocalDate, isCurrent: Boolean, fmt: (Long) -> String) {
    val p = LocalPalette.current
    val daysCounted = if (isCurrent) today.dayOfMonth else ym.lengthOfMonth()
    val average = if (daysCounted > 0) s.spent / daysCounted else 0L
    val mon = Stats.shortLabel(ym.year * 100 + ym.monthValue)
    KCard {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "Daily spending", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                modifier = Modifier.weight(1f)
            )
            Text("average ${fmt(average)} a day", fontSize = 12.sp, color = p.faint)
        }
        Spacer(Modifier.height(12.dp))
        DayBars(
            values = s.dailySpend,
            color = p.spend,
            highlightIndex = if (isCurrent) today.dayOfMonth - 1 else -1,
            futureFrom = if (isCurrent) today.dayOfMonth else Int.MAX_VALUE
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text("1 $mon", fontSize = 11.sp, color = p.faint, modifier = Modifier.weight(1f))
            Text("${ym.lengthOfMonth()} $mon", fontSize = 11.sp, color = p.faint)
        }
        if (isCurrent && s.spent > 0L && s.income > 0L) {
            val projected = s.spent + average * (ym.lengthOfMonth() - today.dayOfMonth)
            val left = s.income - projected - s.invested
            Spacer(Modifier.height(10.dp))
            Text(
                "At this pace: about ${fmt(projected)} spent by ${ym.lengthOfMonth()} $mon, " +
                    "leaving ${fmt(left)} saved in bank.",
                fontSize = 12.sp, color = p.muted
            )
        }
    }
}

@Composable
private fun BudgetCard(
    month: Int,
    stats: MonthStats,
    categories: List<Category>,
    budgets: List<Budget>,
    fmt: (Long) -> String,
    onPlan: () -> Unit
) {
    val p = LocalPalette.current
    val planned = budgets.filter { it.monthKey == month }.associate { it.categoryId to it.amount }
    val groups = categories.filter { it.kind == CategoryKind.EXPENSE }.groupBy { it.groupName }
    val totalPlanned = planned.values.sum()
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Budget", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onPlan) {
                Text("Plan budget", color = p.accent, fontWeight = FontWeight.SemiBold)
            }
        }
        if (totalPlanned == 0L) {
            Text(
                "No budget planned for this month yet. Tap Plan budget to set a limit for each category.",
                fontSize = 13.sp, color = p.faint
            )
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmt(stats.spent), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.width(6.dp))
                Text(
                    "spent of ${fmt(totalPlanned)}", fontSize = 13.sp, color = p.muted,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            ProgressBar(stats.spent.toFloat() / totalPlanned.toFloat(), barColor(stats.spent, totalPlanned), height = 8.dp)
            Spacer(Modifier.height(6.dp))
            Text(
                if (totalPlanned >= stats.spent) "${fmt(totalPlanned - stats.spent)} left"
                else "Over by ${fmt(stats.spent - totalPlanned)}",
                fontSize = 12.sp,
                color = if (totalPlanned >= stats.spent) p.muted else p.spend
            )
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = p.line)
            for ((name, cats) in groups) {
                val gPlanned = cats.sumOf { planned[it.id] ?: 0L }
                val gSpent = cats.sumOf { stats.spentByCategory[it.id] ?: 0L }
                if (gPlanned > 0L || gSpent > 0L) {
                    GroupRow(name, gSpent, gPlanned, fmt)
                }
            }
        }
    }
}

@Composable
private fun barColor(spent: Long, planned: Long): Color {
    val p = LocalPalette.current
    return when {
        planned <= 0L -> p.spend
        spent > planned -> p.spend
        spent * 10 >= planned * 9 -> p.warn
        else -> p.accent
    }
}

@Composable
private fun GroupRow(name: String, spent: Long, planned: Long, fmt: (Long) -> String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.text,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (planned > 0L) "${fmt(spent)} / ${fmt(planned)}" else fmt(spent),
                fontSize = 13.sp, color = p.muted
            )
        }
        Spacer(Modifier.height(6.dp))
        ProgressBar(if (planned > 0L) spent.toFloat() / planned.toFloat() else 1f, barColor(spent, planned))
        Spacer(Modifier.height(4.dp))
        val status = when {
            planned <= 0L -> "No budget set"
            spent > planned -> "Over by ${fmt(spent - planned)}"
            spent * 10 >= planned * 9 -> "${fmt(planned - spent)} left · close to limit"
            else -> "${fmt(planned - spent)} left"
        }
        val statusColor = when {
            planned <= 0L || spent > planned -> p.spend
            spent * 10 >= planned * 9 -> p.warn
            else -> p.faint
        }
        Text(status, fontSize = 12.sp, color = statusColor)
    }
}
