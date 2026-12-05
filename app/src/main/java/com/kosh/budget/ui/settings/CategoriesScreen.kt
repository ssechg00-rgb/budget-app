package com.kosh.budget.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.Seed
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.Segmented
import com.kosh.budget.ui.theme.LocalPalette

@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val categories by vm.categories.collectAsState()
    var kind by rememberSaveable { mutableStateOf(CategoryKind.EXPENSE) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val groups = categories.filter { it.kind == kind && !Stats.isGroupBudget(it) }.groupBy { it.groupName }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Categories", subtitle = "Expense categories and income sources", onBack = onBack) }
        item {
            Segmented(
                options = listOf("Expenses", "Income sources"),
                selected = if (kind == CategoryKind.EXPENSE) 0 else 1,
                onSelect = { kind = if (it == 0) CategoryKind.EXPENSE else CategoryKind.INCOME }
            )
        }
        for ((group, cats) in groups) {
            item(key = "$kind-$group") {
                KCard(padding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
                    Text(group, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                    cats.forEach { c ->
                        HorizontalDivider(Modifier.padding(top = 8.dp), color = p.line)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { editing = c }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                c.name, fontSize = 14.sp, color = if (c.archived) p.faint else p.text,
                                modifier = Modifier.weight(1f)
                            )
                            if (c.archived) Text("Hidden", fontSize = 12.sp, color = p.faint)
                            Icon(
                                Icons.Filled.Edit, contentDescription = "Edit ${c.name}", tint = p.muted,
                                modifier = Modifier.padding(horizontal = 8.dp).size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            Column {
                OutlinedButton(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        if (kind == CategoryKind.EXPENSE) "Add a category" else "Add an income source",
                        color = p.accent, fontWeight = FontWeight.SemiBold
                    )
                }
                val msg = message
                if (msg != null) Text(msg, fontSize = 12.sp, color = p.warn, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }

    val target = editing
    if (adding || target != null) {
        val dialogKind = target?.kind ?: kind
        CategoryDialog(
            category = target,
            kind = dialogKind,
            groups = categories.filter { it.kind == dialogKind }.map { it.groupName }.distinct(),
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { c ->
                vm.saveCategory(c)
                adding = false
                editing = null
            },
            onDelete = { c ->
                adding = false
                editing = null
                vm.deleteCategory(c.id) { ok ->
                    if (ok) {
                        message = "Deleted ${c.name}."
                    } else {
                        vm.saveCategory(c.copy(archived = true))
                        message = "${c.name} is used by entries, so it was hidden instead of deleted."
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryDialog(
    category: Category?,
    kind: String,
    groups: List<String>,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    onDelete: (Category) -> Unit
) {
    val p = LocalPalette.current
    val isIncome = kind == CategoryKind.INCOME
    var name by remember { mutableStateOf(category?.name ?: "") }
    var group by remember {
        mutableStateOf(category?.groupName ?: groups.firstOrNull() ?: if (isIncome) "Income" else "Other")
    }
    var newGroup by remember { mutableStateOf("") }
    var hiddenFlag by remember { mutableStateOf(category?.archived ?: false) }
    var counts by remember { mutableStateOf(category == null || category.groupName == Seed.INCOME_GROUP) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    category != null -> "Edit"
                    isIncome -> "Add income source"
                    else -> "Add category"
                }
            )
        },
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
                if (!isIncome) {
                    SectionLabel("Group")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        groups.forEach { g ->
                            Pill(g, group == g && newGroup.isBlank(), onClick = {
                                group = g
                                newGroup = ""
                            })
                        }
                    }
                    OutlinedTextField(
                        value = newGroup,
                        onValueChange = { newGroup = it },
                        label = { Text("Or a new group") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isIncome) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Counts in Net Disposable Income", color = p.text)
                            Text(
                                "On for salary, dividends, interest and cashback. Off for money from other people, refunds and transfers.",
                                fontSize = 12.sp, color = p.faint
                            )
                        }
                        Switch(checked = counts, onCheckedChange = { counts = it })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hide", modifier = Modifier.weight(1f), color = p.text)
                    Switch(checked = hiddenFlag, onCheckedChange = { hiddenFlag = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val finalGroup = when {
                    isIncome -> if (counts) Seed.INCOME_GROUP else Seed.OTHER_RECEIVED_GROUP
                    newGroup.isNotBlank() -> newGroup.trim()
                    else -> group
                }
                if (name.isNotBlank()) {
                    onSave(
                        Category(
                            id = category?.id ?: 0L,
                            name = name.trim(),
                            kind = kind,
                            groupName = finalGroup,
                            archived = hiddenFlag,
                            sortOrder = category?.sortOrder ?: 0
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (category != null) {
                    TextButton(onClick = { onDelete(category) }) { Text("Delete", color = p.spend) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
