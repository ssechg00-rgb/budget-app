package com.kosh.budget.ui.budget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Seed
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.theme.LocalPalette

/** Rounds up to the next ₹100. */
private fun roundUp(paise: Long): Long {
    val step = 10000L
    return ((paise + step - 1) / step) * step
}

/**
 * Budget for a month, set for each group as a whole (Daily Living, Home, ... and Investments & insurance), like
 * iSaveMoney. A group can instead be split into amounts for its categories.
 */
@Composable
fun BudgetScreen(vm: MainViewModel, monthKey: Int, onDone: () -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val categories by vm.categories.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val indian = settings.numberFormat == "indian"
    val fmt: (Long) -> String = { Money.format(it, indian) }

    val outside = remember(categories) { Stats.outsideIds(categories) }
    val expenseCats = categories.filter {
        it.kind == CategoryKind.EXPENSE && !it.archived && it.id !in outside && !Stats.isGroupBudget(it)
    }
    // Investments & insurance comes last, as iSaveMoney's "Financial savings".
    val groups = expenseCats.groupBy { it.groupName }.let { g ->
        val saving = g[Seed.SET_ASIDE_GROUP] ?: emptyList()
        g.filterKeys { it != Seed.SET_ASIDE_GROUP }.toList() + listOf(Seed.SET_ASIDE_GROUP to saving)
    }

    val groupText = remember { mutableStateMapOf<String, String>() }
    val catText = remember { mutableStateMapOf<Long, String>() }
    val split = remember { mutableStateMapOf<String, Boolean>() }
    var loaded by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    var previous by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }

    LaunchedEffect(monthKey, categories.size) {
        groupText.clear()
        catText.clear()
        split.clear()
        loaded = vm.budgetsFor(monthKey).associate { it.categoryId to it.amount }
        previous = vm.budgetsFor(Stats.shift(monthKey, -1)).associate { it.categoryId to it.amount }
    }

    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val last3 = remember(entries, accMap, monthKey, categories) {
        (1..3).map { Stats.compute(Stats.shift(monthKey, -it), entries, accMap, categories) }
    }
    val catAverage = remember(last3) {
        last3.flatMap { it.spentByCategory.keys }.toSet().associateWith { id -> last3.sumOf { it.spentByCategory[id] ?: 0L } / 3 }
    }
    fun groupAverage(group: String, cats: List<com.kosh.budget.data.Category>): Long =
        if (group == Seed.SET_ASIDE_GROUP) last3.sumOf { it.putAside } / 3
        else cats.sumOf { catAverage[it.id] ?: 0L }

    fun holderId(group: String): Long? = categories.firstOrNull { it.name == Seed.GROUP_BUDGET_PREFIX + group }?.id
    fun groupValue(group: String): String =
        groupText[group] ?: holderId(group)?.let { loaded[it] }?.let { Money.plain(it) } ?: ""
    fun catValue(id: Long): String = catText[id] ?: loaded[id]?.let { Money.plain(it) } ?: ""
    fun planOf(group: String, cats: List<com.kosh.budget.data.Category>): Long {
        val whole = Money.parse(groupValue(group)) ?: 0L
        return if (whole > 0L) whole else cats.sumOf { Money.parse(catValue(it.id)) ?: 0L }
    }
    val total = groups.sumOf { (g, cats) -> planOf(g, cats) }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenHeader(
                    "Budget for ${Stats.label(monthKey)}",
                    subtitle = "Set one amount for each group, as in iSaveMoney",
                    onBack = onDone
                )
            }
            item {
                KCard {
                    Text("Total budgeted", fontSize = 13.sp, color = p.muted)
                    Text(fmt(total), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = p.text)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                for ((g, cats) in groups) {
                                    val amt = Stats.groupPlanned(g, categories, previous)
                                    groupText[g] = if (amt > 0L) Money.plain(amt) else ""
                                    for (c in cats) catText[c.id] = previous[c.id]?.let { Money.plain(it) } ?: ""
                                }
                            },
                            enabled = previous.isNotEmpty()
                        ) { Text("Copy last month") }
                        OutlinedButton(onClick = {
                            for ((g, cats) in groups) {
                                val avg = groupAverage(g, cats)
                                groupText[g] = if (avg > 0L) Money.plain(roundUp(avg)) else ""
                            }
                        }) { Text("Use 3-month average") }
                    }
                }
            }
            for ((group, cats) in groups) {
                item(key = "group-$group") {
                    val open = split[group] == true
                    KCard(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    if (group == Seed.SET_ASIDE_GROUP) "Financial savings" else group,
                                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text
                                )
                                Text(
                                    if (group == Seed.SET_ASIDE_GROUP) "RD, FD, PPF, NPS, SIP and insurance"
                                    else groupAverage(group, cats).let { if (it > 0L) "3-month average ${fmt(it)}" else "Nothing spent in the last 3 months" },
                                    fontSize = 12.sp, color = p.faint
                                )
                            }
                            OutlinedTextField(
                                value = groupValue(group),
                                onValueChange = { v -> groupText[group] = v.filter { it.isDigit() || it == '.' } },
                                singleLine = true,
                                placeholder = { Text("0") },
                                prefix = { Text("₹") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(140.dp)
                            )
                        }
                        if (cats.isNotEmpty()) {
                            TextButton(onClick = { split[group] = !open }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (open) "Hide categories" else "Split by category (optional)", color = p.accent, fontSize = 13.sp)
                            }
                        }
                        if (open) {
                            Text(
                                "Used only when the group amount above is empty.",
                                fontSize = 12.sp, color = p.faint
                            )
                            cats.forEach { c ->
                                HorizontalDivider(Modifier.padding(top = 6.dp), color = p.line)
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(c.name, fontSize = 14.sp, color = p.text)
                                        val avg = catAverage[c.id]
                                        if (avg != null && avg > 0L) Text("3-month average ${fmt(avg)}", fontSize = 12.sp, color = p.faint)
                                    }
                                    OutlinedTextField(
                                        value = catValue(c.id),
                                        onValueChange = { v -> catText[c.id] = v.filter { it.isDigit() || it == '.' } },
                                        singleLine = true,
                                        placeholder = { Text("0") },
                                        prefix = { Text("₹") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.width(130.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            Button(
                onClick = {
                    val groupAmounts = groups.associate { (g, _) -> g to (Money.parse(groupValue(g)) ?: 0L) }
                    val catAmounts = groups.flatMap { it.second }
                        .mapNotNull { c -> Money.parse(catValue(c.id))?.let { c.id to it } }
                        .toMap()
                    vm.saveGroupBudgets(monthKey, groupAmounts, catAmounts, onDone)
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) {
                Text("Save budget", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
