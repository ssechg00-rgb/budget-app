package com.kosh.budget.ui.importer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kosh.budget.KoshApp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.DateFmt
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.importer.AccountGuess
import com.kosh.budget.domain.importer.ReportMapper
import com.kosh.budget.ui.PickedFile
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.Segmented
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.theme.LocalMoneyFormat
import com.kosh.budget.ui.theme.LocalPalette

/** Shows what Kosh read from a statement; nothing is saved until the person taps Import. */
@Composable
fun ImportReviewScreen(app: KoshApp, file: PickedFile, onClose: () -> Unit) {
    val p = LocalPalette.current
    val ivm: ImportViewModel = viewModel(
        key = "import-" + System.identityHashCode(file),
        factory = ImportViewModel.factory(app, file)
    )
    val stage by ivm.stage.collectAsState()
    BackHandler { onClose() }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = { TopBarBack(onClose) },
            title = { TopBarTitle("Import statement") }
        )
        when (val s = stage) {
            ImportViewModel.Stage.Reading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = p.accent)
                    Spacer(Modifier.height(14.dp))
                    Text("Reading ${file.name}…", color = p.muted, fontSize = 14.sp)
                }
            }
            is ImportViewModel.Stage.NeedPassword -> PasswordPanel(ivm, file, s.wrong)
            is ImportViewModel.Stage.Failed -> Column(Modifier.padding(20.dp)) {
                Text("Could not read this file", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.text)
                Spacer(Modifier.height(8.dp))
                Text(s.message, color = p.muted, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                ) { Text("Back") }
            }
            ImportViewModel.Stage.Ready -> ReviewList(ivm, onClose)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasswordPanel(ivm: ImportViewModel, file: PickedFile, wrong: Boolean) {
    val p = LocalPalette.current
    val busy by ivm.busy.collectAsState()
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(true) }
    val choices = remember { ivm.accountList.filter { !it.archived && it.type != AccountType.CASH && it.type != AccountType.WALLET } }
    var accountId by remember { mutableStateOf(AccountGuess.guess(file.name, ivm.accountList)?.id) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        KCard {
            Text("This PDF is password protected", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text)
            Spacer(Modifier.height(6.dp))
            Text(
                if (wrong) "None of the passwords Kosh knows opened it. Type the password for this statement."
                else "Type the password once. Kosh keeps it safe on this phone and uses it next time.",
                fontSize = 13.sp, color = if (wrong) p.danger else p.muted
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("PDF password") },
                singleLine = true,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show", color = p.accent) }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = keep, onCheckedChange = { keep = it },
                    colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = p.onAccent)
                )
                Text("Remember this password (replaces the old one)", fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
            }
            if (keep) {
                Spacer(Modifier.height(6.dp))
                SectionLabel("Which account is this statement for?")
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (a in choices) Pill(a.name, accountId == a.id, { accountId = a.id })
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { ivm.submitPassword(password, if (keep) accountId else null) },
                enabled = password.isNotEmpty() && !busy && (!keep || accountId != null),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) { Text(if (busy) "Opening…" else "Open statement", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Bank statement passwords are usually your date of birth, customer ID or the last digits of your card or phone number. " +
                "Kosh stores the password encrypted on this phone only; it is not part of backups.",
            fontSize = 12.sp, color = p.faint
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewList(ivm: ImportViewModel, onClose: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val fmtCode = LocalMoneyFormat.current
    val fmt: (Long) -> String = { Money.format(it, fmtCode == 1 || fmtCode == 3) }
    
    val rows by ivm.rows.collectAsState()
    val target by ivm.targetId.collectAsState()
    val result by ivm.result.collectAsState()
    val setBalance by ivm.setBalance.collectAsState()
    val busy by ivm.busy.collectAsState()
    var editing by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val accounts = remember { ivm.accountList.filter { !it.archived } }
    val offer = ivm.balanceOffer()
    val included = rows.count { it.include }
    val dupes = rows.count { it.duplicateOf != null }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                KCard {
                    Text(
                        if (rows.isEmpty()) "No transactions found"
                        else "${rows.size} transactions found",
                        fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text
                    )
                    if (dupes > 0) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "$dupes already in Kosh (left unticked). Open one to replace the existing entry instead.",
                            fontSize = 12.sp, color = p.muted
                        )
                        TextButton(onClick = {
                            val n = ivm.replaceCatchAll()
                            Toast.makeText(
                                context,
                                if (n == 0) "No entries need re-filing." else "$n entries will be replaced by this statement's version.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }) { Text("Fix earlier entries: wrong way round, or left in Other income / Other expenses", color = p.accent, fontSize = 13.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    val report = result?.report == true
                    if (report) {
                        val m = result?.reportMonth
                        Text(
                            "iSaveMoney report" + (if (m != null) " for " + DateFmt.format(m, "MMMM yyyy") else "") +
                                ". Each line goes to the account written on it, in the same group as in iSaveMoney. " +
                                "\"On 1st\" lines set that account's balance on the 1st.",
                            fontSize = 12.sp, color = p.muted
                        )
                    } else {
                        SectionLabel("Statement is for")
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (a in accounts) Pill(a.name, target == a.id, { ivm.setTarget(a.id) })
                        }
                    }
                    val warnings = result?.warnings.orEmpty()
                    if (warnings.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        for (w in warnings.take(4)) Text("• $w", fontSize = 12.sp, color = p.warn)
                    }
                    if (offer != null) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Take the balance from this statement", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(
                                    if (offer.onFirst) {
                                        "${offer.account.name} on ${DateFmt.format(offer.start, "d MMM yyyy")}: ${fmt(offer.amount)} " +
                                            "(end of ${DateFmt.format(offer.start.minusDays(1), "d MMM")})"
                                    } else {
                                        "${offer.account.name} at the end of ${DateFmt.format(offer.start.minusDays(1), "d MMM yyyy")}: ${fmt(offer.amount)}"
                                    },
                                    fontSize = 12.sp, color = p.muted
                                )
                            }
                            Switch(
                                checked = setBalance, onCheckedChange = { ivm.setSetBalance(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row {
                        TextButton(onClick = { ivm.selectAll(true) }) { Text("Select all", color = p.accent) }
                        TextButton(onClick = { ivm.selectAll(false) }) { Text("Select none", color = p.accent) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Statement text", ivm.plainText))
                            Toast.makeText(context, "Statement text copied", Toast.LENGTH_SHORT).show()
                        }) { Text("Copy text", color = p.muted) }
                    }
                    if (rows.isEmpty()) {
                        Text(
                            "Kosh could not find any dated amounts in this file. Use Copy text and send it to your developer " +
                                "(remove names and account numbers first) so the reader can be taught this format.",
                            fontSize = 12.sp, color = p.muted
                        )
                    }
                }
            }
            items(rows, key = { it.id }) { row ->
                ImportRowCard(row, ivm, fmt, onToggle = { ivm.toggleInclude(row.id) }, onEdit = { editing = row.id })
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Column(Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().padding(12.dp)) {
            if (error != null) {
                Text(error!!, color = p.danger, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
            }
            Button(
                onClick = {
                    error = null
                    ivm.importNow(
                        done = { n ->
                            Toast.makeText(context, if (n == 1) "1 entry added" else "$n entries added", Toast.LENGTH_LONG).show()
                            onClose()
                        },
                        failed = { error = it }
                    )
                },
                enabled = included > 0 && !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) {
                Text(
                    if (busy) "Saving…" else if (included == 0) "Nothing selected" else "Import $included ${if (included == 1) "entry" else "entries"}",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp
                )
            }
        }
    }

    val e = editing
    if (e != null) {
        val row = rows.firstOrNull { it.id == e }
        if (row == null) editing = null else RowEditSheet(ivm, row, accounts, target, fmt) { editing = null }
    }
}

@Composable
private fun ImportRowCard(row: ImportRow, ivm: ImportViewModel, fmt: (Long) -> String, onToggle: () -> Unit, onEdit: () -> Unit) {
    val p = LocalPalette.current
    val t = row.txn
    val accountName = ivm.accountList.firstOrNull { it.id == row.accountId }?.name
    val label = when (row.kind) {
        ReportMapper.BALANCE -> "Balance · " + (accountName ?: "choose account")
        EntryType.TRANSFER -> {
            val other = ivm.accountList.firstOrNull { it.id == row.counterAccountId }?.name ?: "choose account"
            if (t.isDebit) "Transfer → $other" else "Transfer ← $other"
        }
        else -> ivm.categoryList.firstOrNull { it.id == row.categoryId }?.name ?: "No category"
    }
    val showAccount = ivm.result.value?.report == true && row.kind != ReportMapper.BALANCE && accountName != null
    val color = when {
        row.kind == ReportMapper.BALANCE -> p.text
        row.kind == EntryType.TRANSFER -> p.invest
        t.isDebit -> p.spend
        else -> p.income
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface)
            .clickable(onClick = onEdit).padding(end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = row.include, onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = p.onAccent)
        )
        Column(Modifier.weight(1f)) {
            Text(row.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                DateFmt.format(t.date, "dd/MM/yyyy") + " · " + label + (if (showAccount) " · $accountName" else ""),
                fontSize = 12.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val note = when {
                row.kind == ReportMapper.BALANCE && row.uncertain -> "Please choose the account"
                row.duplicateOf != null && row.replace -> "Replaces the entry already in Kosh"
                row.duplicateOf != null -> "Already in Kosh"
                row.uncertain -> "Please check — " + row.reason
                else -> ""
            }
            if (note.isNotEmpty()) {
                Text(note, fontSize = 11.sp, color = if (row.duplicateOf != null) p.faint else p.warn, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            (if (row.kind == ReportMapper.BALANCE) "" else if (t.isDebit) "−" else "+") + fmt(t.amount),
            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowEditSheet(ivm: ImportViewModel, row: ImportRow, accounts: List<Account>, target: Long?, fmt: (Long) -> String, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val t = row.txn
    val kinds = listOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = p.bg,
        contentColor = p.text
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(row.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.text)
            Text(
                DateFmt.format(t.date, "dd/MM/yyyy") + " · " + (if (t.isDebit) "money out " else "money in ") + fmt(t.amount),
                fontSize = 13.sp, color = p.muted
            )
            Spacer(Modifier.height(6.dp))
            Text(t.description, fontSize = 12.sp, color = p.faint)
            Spacer(Modifier.height(14.dp))
            if (ivm.result.value?.report == true) {
                SectionLabel(if (row.kind == ReportMapper.BALANCE) "Balance of" else "Account")
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (a in accounts) Pill(a.name, row.accountId == a.id, { ivm.setAccount(row.id, a.id) })
                }
                Spacer(Modifier.height(14.dp))
            }
            if (row.kind == ReportMapper.BALANCE) {
                Text("Kosh sets this account's balance on ${DateFmt.format(t.date, "d MMM yyyy")} to ${fmt(t.amount)}.", fontSize = 13.sp, color = p.muted)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                ) { Text("Done", fontWeight = FontWeight.Bold) }
                return@Column
            }
            Segmented(
                listOf("Expense", "Income", "Transfer"),
                kinds.indexOf(row.kind).coerceAtLeast(0),
                { ivm.setKind(row.id, kinds[it]) }
            )
            Spacer(Modifier.height(14.dp))
            if (row.kind == EntryType.TRANSFER) {
                SectionLabel(if (t.isDebit) "Money went to" else "Money came from")
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (a in accounts.filter { it.id != target }) {
                        Pill(a.name, row.counterAccountId == a.id, { ivm.setCounter(row.id, a.id) })
                    }
                }
            } else {
                SectionLabel("Category")
                Spacer(Modifier.height(6.dp))
                val kind = if (row.kind == EntryType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in ivm.categoryList.filter { !it.archived && it.kind == kind }) {
                        Pill(c.name, row.categoryId == c.id, { ivm.setCategory(row.id, c.id) })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = row.remember, onCheckedChange = { ivm.setRemember(row.id, it) },
                    colors = CheckboxDefaults.colors(checkedColor = p.accent, checkmarkColor = p.onAccent)
                )
                Text("Remember this choice for similar entries", fontSize = 14.sp, color = p.text, modifier = Modifier.weight(1f))
            }
            if (row.duplicateOf != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = row.replace, onCheckedChange = { ivm.setReplace(row.id, it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Replace the entry already in Kosh", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Text("A matching entry exists. Turn this on to delete it and use this row instead.", fontSize = 12.sp, color = p.muted)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { ivm.flip(row.id) }) {
                Text(
                    if (t.isDebit) "This was money received, not spent" else "This was money spent, not received",
                    color = p.accent
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        }
    }
}
