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
    val setAside = remember(categories) { Stats.setAsideIds(categories) }
    val expenseCats = categories.filter { it.kind == CategoryKind.EXPENSE && !it.archived && it.id !in outside && it.id !in setAside }
    val texts = remember { mutableStateMapOf<Long, String>() }
    var loaded by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    var previous by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    
    LaunchedEffect(monthKey) {
        // FIX: Clear typed drafts so they don't leak into a different month
        texts.clear()
        loaded = vm.budgetsFor(monthKey).associate { it.categoryId to it.amount }
        previous = vm.budgetsFor(Stats.shift(monthKey, -1)).associate { it.categoryId to it.amount }
    }
    
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val averages = remember(entries, accMap, monthKey, categories) {
        val months = (1..3).map { Stats.compute(Stats.shift(monthKey, -it), entries, accMap, categories) }
        val ids = months.flatMap { it.spentByCategory.keys }.toSet()
        ids.associateWith { id -> months.sumOf { it.spentByCategory[id] ?: 0L } / 3 }
    }

    fun textFor(id: Long): String = texts[id] ?: loaded[id]?.let { Money.plain(it) } ?: ""
    val total = expenseCats.sumOf { Money.parse(textFor(it.id)) ?: 0L }
    val groups = expenseCats.groupBy { it.groupName }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ScreenHeader(
                    "Budget for ${Stats.label(monthKey)}",
                    subtitle = "Set a spending limit for each category",
                    onBack = onDone
                )
            }
            item {
                KCard {
                    Text("Planned spending", fontSize = 13.sp, color = p.muted)
                    Text(fmt(total), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = p.text)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                expenseCats.forEach { c ->
                                    texts[c.id] = previous[c.id]?.let { Money.plain(it) } ?: ""
                                }
                            },
                            enabled = previous.isNotEmpty()
                        ) { Text("Copy last month") }
                        OutlinedButton(
                            onClick = {
                                expenseCats.forEach { c ->
                                    texts[c.id] = averages[c.id]?.let { Money.plain(roundUp(it)) } ?: ""
                                }
                            },
                            enabled = averages.isNotEmpty()
                        ) { Text("Use 3-month average") }
                    }
                }
            }
            for ((group, cats) in groups) {
                item(key = "group-$group") {
                    KCard(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                        val gTotal = cats.sumOf { Money.parse(textFor(it.id)) ?: 0L }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                group, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                                modifier = Modifier.weight(1f)
                            )
                            Text(fmt(gTotal), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        }
                        cats.forEach { c ->
                            HorizontalDivider(Modifier.padding(top = 8.dp), color = p.line)
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(c.name, fontSize = 14.sp, color = p.text)
                                    val avg = averages[c.id]
                                    Text(
                                        if (avg != null && avg > 0L) "3-month average ${fmt(avg)}"
                                        else "Nothing spent in the last 3 months",
                                        fontSize = 12.sp, color = p.faint
                                    )
                                }
                                OutlinedTextField(
                                    value = textFor(c.id),
                                    onValueChange = { v -> texts[c.id] = v.filter { it.isDigit() || it == '.' } },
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
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            Button(
                onClick = {
                    val amounts = expenseCats
                        .mapNotNull { c -> Money.parse(textFor(c.id))?.let { c.id to it } }
                        .toMap()
                    vm.saveBudgets(monthKey, amounts, onDone)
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
