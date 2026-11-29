package com.kosh.budget.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.DateFmt
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.Avatar
import com.kosh.budget.ui.components.DonutRing
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.settings.CategoryDialog
import com.kosh.budget.ui.theme.LocalMoneyFormat
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate
import java.util.Locale

/**
 * One category, one income source, or a whole group (such as Daily Living) for the chosen month:
 * the totals against the budget, then every entry. Tap an entry to change it.
 */
@Composable
fun DetailScreen(
    vm: MainViewModel,
    kind: String,
    key: String,
    onBack: () -> Unit,
    onAdd: (categoryId: Long) -> Unit,
    onOpenEntry: (Long) -> Unit
) {
    val p = LocalPalette.current
    @Suppress("UNUSED_VARIABLE") val fmtCode = LocalMoneyFormat.current
    val settings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val categories by vm.categories.collectAsState()
    val entries by vm.entries.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val accounts by vm.accounts.collectAsState()
    var addSub by remember { mutableStateOf(false) }

    val isGroup = kind == "group"
    val isOwn = kind == "own"
    val members = remember(categories, kind, key) {
        if (isOwn) emptyList()
        else if (isGroup) categories.filter { it.kind == CategoryKind.EXPENSE && it.groupName == key }
        else categories.filter { it.id.toString() == key }
    }
    val ids = remember(members) { members.map { it.id }.toSet() }
    val isIncome = isOwn || members.firstOrNull()?.kind == CategoryKind.INCOME
    val title = if (isOwn) "From my own accounts" else if (isGroup) key else members.firstOrNull()?.name ?: "Category"
    val catNames = remember(categories) { categories.associate { it.id to it.name } }
    val accNames = remember(accounts) { accounts.associate { it.id to it.name } }

    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val list = remember(entries, month, ids, isOwn, key, accMap) {
        if (isOwn) Stats.ownTransfersIn(month, entries, accMap, key.toLongOrNull() ?: -1L)
        else entries.filter { it.monthKey == month && it.categoryId in ids && it.type != EntryType.TRANSFER }
    }
    val total = list.sumOf { it.amount }
    val lastMonth = remember(entries, month, ids) {
        val prev = Stats.shift(month, -1)
        entries.filter { it.monthKey == prev && it.categoryId in ids && it.type != EntryType.TRANSFER }.sumOf { it.amount }
    }
    val planned = remember(budgets, month, ids) { budgets.filter { it.monthKey == month && it.categoryId in ids }.sumOf { it.amount } }
    val pct = when {
        planned > 0L -> total * 100.0 / planned
        total > 0L -> 100.0
        else -> 0.0
    }
    val ringColor = when {
        isIncome -> p.income
        pct > 100.0 -> p.danger
        pct >= 80.0 -> p.warn
        else -> p.income
    }
    val fmt: (Long) -> String = { Money.fmt(it) }
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = { TopBarBack(onBack) },
            title = { TopBarTitle(title) },
            actions = {
                if (isGroup) {
                    TextButton(onClick = { addSub = true }) {
                        Text("+ Subcategory", color = p.onAccent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        )
        LazyColumn(
            Modifier.weight(1f).navigationBarsPadding(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.surface).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(Stats.titleLabel(month), fontSize = 13.sp, color = p.faint)
                        if (!isIncome) Figure("Budgeted", fmt(planned))
                        Figure(if (isIncome) "Total received" else "Total spent", fmt(total))
                        if (!isIncome) {
                            Figure(
                                "Remaining", fmt(planned - total),
                                if (planned > 0L && total > planned) p.danger else Color.Unspecified
                            )
                        }
                        if (!isOwn) Figure("Last month", fmt(lastMonth))
                    }
                    DonutRing(fraction = (pct / 100.0).toFloat(), color = ringColor, diameter = 120.dp, thickness = 12.dp) {
                        Text(
                            if (isIncome) fmt(total) else String.format(Locale.ENGLISH, "%.0f%%", pct),
                            fontSize = if (isIncome) 15.sp else 22.sp, fontWeight = FontWeight.Bold, color = ringColor
                        )
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${list.size} ${if (list.size == 1) "entry" else "entries"}",
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted, modifier = Modifier.weight(1f)
                    )
                    if (!isOwn) {
                        TextButton(onClick = { onAdd(members.firstOrNull()?.id ?: 0L) }) {
                            Text(if (isIncome) "+ Add income" else "+ Add expense", color = p.income, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (list.isEmpty()) {
                item {
                    Text(
                        "Nothing here for ${Stats.titleLabel(month)} yet.",
                        fontSize = 14.sp, color = p.muted, modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp)
                    )
                }
            }
            items(list, key = { it.id }) { e ->
                val d = LocalDate.ofEpochDay(e.date)
                val name = e.note.ifBlank { catNames[e.categoryId] ?: "Entry" }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.surface)
                        .clickable { onOpenEntry(e.id) }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(name, size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 15.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = buildString {
                            append(DateFmt.format(d, settings.dateFormat))
                            if (isGroup) catNames[e.categoryId]?.let { append(" · ").append(it) }
                            accNames[e.accountId]?.let { append(" · ").append(it) }
                        }
                        Text(sub, fontSize = 12.sp, color = p.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        fmt(e.amount), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (e.type == EntryType.INCOME || isOwn) p.income else p.text
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (addSub) {
        CategoryDialog(
            category = null,
            kind = CategoryKind.EXPENSE,
            groups = listOf(key),
            onDismiss = { addSub = false },
            onSave = { c ->
                vm.saveCategory(c)
                addSub = false
            },
            onDelete = { addSub = false }
        )
    }
}

@Composable
private fun Figure(label: String, value: String, color: Color = Color.Unspecified) {
    val p = LocalPalette.current
    Column {
        Text(label, fontSize = 12.sp, color = p.muted)
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = if (color == Color.Unspecified) p.text else color)
    }
}
