package com.kosh.budget.ui.importer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.KoshApp
import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.theme.LocalPalette

/** The PDF passwords Kosh remembers: add, replace or remove. The passwords themselves are never shown. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordsScreen(app: KoshApp, vm: MainViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val accounts by vm.accounts.collectAsState()
    var saved by remember { mutableStateOf(app.secrets.allPdfPasswords().keys) }
    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    val usable = accounts.filter { !it.archived && it.type != AccountType.CASH && it.type != AccountType.WALLET }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(navigation = { TopBarBack(onBack) }, title = { TopBarTitle("Statement passwords") })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Kosh tries these automatically when you open a protected PDF. They are kept encrypted on this phone and are not included in backups.",
                fontSize = 13.sp, color = p.muted
            )
            val rows = usable.filter { it.id in saved }
            if (rows.isEmpty()) {
                Text("No passwords saved yet.", fontSize = 14.sp, color = p.faint, modifier = Modifier.padding(vertical = 12.dp))
            }
            for (a in rows) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                        Text("••••••••", fontSize = 13.sp, color = p.muted)
                    }
                    TextButton(onClick = { editing = a }) { Text("Replace", color = p.accent) }
                    TextButton(onClick = {
                        app.secrets.removePdfPassword(a.id)
                        saved = app.secrets.allPdfPasswords().keys
                    }) { Text("Remove", color = p.danger) }
                }
            }
            Button(
                onClick = { adding = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) { Text("Add a password", fontWeight = FontWeight.Bold) }
        }
    }

    editing?.let { acc ->
        PasswordDialog(
            title = "Replace password for ${acc.name}",
            accounts = null,
            onDismiss = { editing = null },
            onSave = { _, pw ->
                app.secrets.setPdfPassword(acc.id, pw)
                saved = app.secrets.allPdfPasswords().keys
                editing = null
            }
        )
    }
    if (adding) {
        PasswordDialog(
            title = "Add a statement password",
            accounts = usable,
            onDismiss = { adding = false },
            onSave = { id, pw ->
                if (id != null) app.secrets.setPdfPassword(id, pw)
                saved = app.secrets.allPdfPasswords().keys
                adding = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasswordDialog(title: String, accounts: List<Account>?, onDismiss: () -> Unit, onSave: (Long?, String) -> Unit) {
    val p = LocalPalette.current
    var pw by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(title, color = p.text, fontSize = 18.sp) },
        text = {
            Column {
                if (accounts != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (a in accounts) Pill(a.name, chosen == a.id, { chosen = a.id })
                    }
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it },
                    label = { Text("PDF password") }, singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show", color = p.accent) } }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(chosen, pw) }, enabled = pw.isNotEmpty() && (accounts == null || chosen != null)) {
                Text("Save", color = p.accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = p.muted) } }
    )
}
