package com.kosh.budget.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kosh.budget.KoshApp
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.lock.AppLock
import com.kosh.budget.ui.theme.Accents
import com.kosh.budget.ui.theme.LocalPalette
import com.kosh.budget.domain.DateFmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

/** Tools (backup, export, import, reset) and Settings (display, security, themes), like the iSaveMoney pair of tabs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    app: KoshApp,
    vm: MainViewModel,
    onBack: () -> Unit,
    onCategories: () -> Unit,
    onImport: () -> Unit,
    onPasswords: () -> Unit,
    onReports: () -> Unit,
    startOnSettings: Boolean
) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(if (startOnSettings) 1 else 0) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var setPin by remember { mutableStateOf(false) }
    var dupOpen by remember { mutableStateOf(false) }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                status = try {
                    val json = vm.exportJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }
                    "Backup saved."
                } catch (e: Exception) {
                    "Could not save the backup: ${e.message}"
                }
            }
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                status = try {
                    val csv = vm.exportCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    }
                    "Entries exported."
                } catch (e: Exception) {
                    "Could not export: ${e.message}"
                }
            }
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    }
                    if (text == null) status = "Could not open that file." else pendingRestore = text
                } catch (e: Exception) {
                    status = "Could not open that file."
                }
            }
        }
    }

    fun shareBackup() {
        scope.launch {
            try {
                val json = vm.exportJson()
                val uri = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "share").apply { mkdirs() }
                    val f = File(dir, "kosh-backup-${LocalDate.now()}.json")
                    f.writeText(json)
                    FileProvider.getUriForFile(context, context.packageName + ".files", f)
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Kosh backup")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share backup"))
            } catch (e: Exception) {
                status = "Could not share the backup: ${e.message}"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(navigation = { TopBarBack(onBack) }, title = { TopBarTitle("Tools & Settings") })
        Row(Modifier.fillMaxWidth().background(p.header)) {
            listOf("TOOLS", "SETTINGS").forEachIndexed { i, label ->
                Column(
                    Modifier.weight(1f).clickable { tab = i }.padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        label, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (tab == i) p.onAccent else p.onAccent.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (tab == i) p.onAccent else Color.Transparent))
                }
            }
        }

        Column(
            Modifier.weight(1f).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (tab == 0) {
                ToolRow("Reports", "Monthly budget report like iSaveMoney, yearly investments and net worth. Save or share as PDF.", onClick = onReports)
                ToolRow("Find duplicate entries", "The same payment saved twice, e.g. from a bank statement and from iSaveMoney a day apart.") { dupOpen = true }
                ToolRow("Backup", "Save all your data as a file on this phone or in Google Drive.") {
                    saveBackup.launch("kosh-backup-${LocalDate.now()}.json")
                }
                ToolRow("Restore", "Replace everything with the data from a backup file.") {
                    openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                }
                ToolRow("Share backup", "Send a backup file by email, WhatsApp or Drive.") { shareBackup() }
                ToolRow("Export entries (CSV)", "Every entry as a spreadsheet file that opens in Excel.") {
                    saveCsv.launch("kosh-entries-${LocalDate.now()}.csv")
                }
                ToolRow("Import statement", "Read a bank, UPI or credit card statement (PDF, Excel or CSV).", onClick = onImport)
                ToolRow("Statement passwords", "Passwords Kosh remembers for protected PDFs.", onClick = onPasswords)
                ToolRow("Categories & income sources", "Add, rename or hide categories such as salary, rent, dividends.", onClick = onCategories)
                ToolRow("Application reset", "Delete all entries, budgets and accounts and start again.", danger = true) { confirmReset = true }
                val st = status
                if (st != null) Text(st, fontSize = 13.sp, color = p.warn, modifier = Modifier.padding(4.dp))
            } else {
                SettingsCard("Display") {
                    SectionLabel("Number format")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("₹4,45,330 · Indian", settings.numberFormat == "indian", { vm.updateSettings { it.copy(numberFormat = "indian") } })
                        Pill("₹445,330 · International", settings.numberFormat == "intl", { vm.updateSettings { it.copy(numberFormat = "intl") } })
                    }
                    Spacer(Modifier.height(10.dp))
                    SwitchRow("Display decimals", "Always show paise, like ₹1,205.00.", settings.showDecimals) { on ->
                        vm.updateSettings { it.copy(showDecimals = on) }
                    }
                    SwitchRow("Display suggestions", "Offer earlier descriptions while typing a new entry.", settings.showSuggestions) { on ->
                        vm.updateSettings { it.copy(showSuggestions = on) }
                    }
                    Spacer(Modifier.height(6.dp))
                    SectionLabel("Date format")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (f in DateFmt.patterns) {
                            Pill(DateFmt.format(LocalDate.of(2026, 10, 25), f), settings.dateFormat == f, { vm.updateSettings { it.copy(dateFormat = f) } })
                        }
                    }
                }

                SettingsCard("Security") {
                    val phoneLock = AppLock.phoneLockAvailable(context)
                    SwitchRow(
                        "Fingerprint or phone lock",
                        if (phoneLock) "Ask for your fingerprint (or the phone's screen lock) when Kosh opens."
                        else "Set a fingerprint or screen lock in your phone's settings first.",
                        settings.fingerprintLock
                    ) { on ->
                        if (on && !phoneLock) {
                            Toast.makeText(context, "Set a fingerprint or screen lock on your phone first.", Toast.LENGTH_LONG).show()
                        } else {
                            vm.updateSettings { it.copy(fingerprintLock = on) }
                        }
                    }
                    SwitchRow(
                        "Kosh PIN",
                        if (settings.pinLock && app.secrets.hasPin()) "A ${app.secrets.pinLength()}-digit PIN is needed to open Kosh." else "Protect Kosh with your own PIN.",
                        settings.pinLock && app.secrets.hasPin()
                    ) { on ->
                        if (on) {
                            if (!app.secrets.available) {
                                Toast.makeText(context, "This phone's secure storage is not available.", Toast.LENGTH_LONG).show()
                            } else {
                                setPin = true
                            }
                        } else {
                            app.secrets.clearPin()
                            vm.updateSettings { it.copy(pinLock = false) }
                        }
                    }
                    if (settings.pinLock && app.secrets.hasPin()) {
                        TextButton(onClick = { setPin = true }) { Text("Change PIN", color = p.accent) }
                    }
                    Spacer(Modifier.height(6.dp))
                    SectionLabel("Lock again after leaving Kosh for")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Right away", 30 to "30 seconds", 60 to "1 minute", 300 to "5 minutes").forEach { (sec, label) ->
                            Pill(label, settings.lockTimeoutSec == sec, { vm.updateSettings { it.copy(lockTimeoutSec = sec) } })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SwitchRow(
                        "Hide from screenshots", "Blocks screenshots and hides Kosh in the recent-apps list.",
                        settings.blockScreenshots
                    ) { on -> vm.updateSettings { it.copy(blockScreenshots = on) } }
                    if (!settings.fingerprintLock && !(settings.pinLock && app.secrets.hasPin())) {
                        Text("Kosh currently opens without any lock.", fontSize = 12.sp, color = p.warn, modifier = Modifier.padding(top = 6.dp))
                    }
                }

                SettingsCard("Appearance") {
                    SectionLabel("Theme")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark", "black" to "Pure black").forEach { (key, label) ->
                            Pill(label, settings.theme == key, { vm.updateSettings { it.copy(theme = key) } })
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    SectionLabel("Accent colour")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accents.keys.forEach { key ->
                            val color = if (p.isDark) Accents.dark(key) else Accents.light(key)
                            Box(
                                Modifier.size(42.dp).clip(CircleShape).background(color)
                                    .border(3.dp, if (settings.accent == key) p.text else Color.Transparent, CircleShape)
                                    .clickable { vm.updateSettings { it.copy(accent = key) } }
                            )
                        }
                    }
                    Text(Accents.name(settings.accent), fontSize = 12.sp, color = p.faint, modifier = Modifier.padding(top = 6.dp))
                }

                SettingsCard("Savings goal") {
                    Text(
                        "Keep ${settings.goalPercent}% of each month's income (invested + saved in bank).",
                        fontSize = 13.sp, color = p.muted
                    )
                    Slider(
                        value = settings.goalPercent.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(goalPercent = (v / 5f).roundToInt() * 5) } },
                        valueRange = 10f..90f, steps = 15
                    )
                    SwitchRow(
                        "Month-end salary counts for next month",
                        "Salary received in the last week of a month is counted as next month's income. You can still change it on each entry.",
                        settings.salaryNextMonth
                    ) { on -> vm.updateSettings { it.copy(salaryNextMonth = on) } }
                }
                Text(
                    "Kosh 0.2 · your data stays on this phone",
                    fontSize = 12.sp, color = p.faint, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }

    val restoreText = pendingRestore
    if (restoreText != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = p.surface,
            title = { Text("Restore this backup?", color = p.text) },
            text = { Text("Everything in Kosh will be replaced with the data in the backup file.", color = p.muted) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        status = try {
                            vm.importJson(restoreText)
                            "Backup restored."
                        } catch (e: Exception) {
                            "This file could not be restored: ${e.message}"
                        }
                    }
                }) { Text("Restore", color = p.accent) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel", color = p.muted) } }
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = p.surface,
            title = { Text("Reset Kosh?", color = p.text) },
            text = {
                Text(
                    "This deletes every entry, budget and account and brings back the starting accounts and categories. " +
                        "Make a backup first if you may need your data. Saved passwords, PIN and settings stay.",
                    color = p.muted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.resetAll { status = "Kosh was reset." }
                }) { Text("Delete everything", color = p.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel", color = p.muted) } }
        )
    }
    if (dupOpen) DuplicatesDialog(vm, onClose = { dupOpen = false })
    if (setPin) {
        PinDialog(
            onDismiss = { setPin = false },
            onSave = { pin ->
                app.secrets.setPin(pin)
                vm.updateSettings { it.copy(pinLock = true) }
                setPin = false
            }
        )
    }
}

@Composable
private fun ToolRow(title: String, sub: String, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.surface).clickable(onClick = onClick).padding(14.dp)
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (danger) p.danger else p.text)
        Spacer(Modifier.height(2.dp))
        Text(sub, fontSize = 13.sp, color = p.muted)
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.surface).padding(14.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = p.text)
            Text(sub, fontSize = 12.sp, color = p.faint)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent)
        )
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val p = LocalPalette.current
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val ok = pin.length in 4..6 && pin == again
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text("Set a PIN", color = p.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Choose 4 to 6 digits. You will type it whenever Kosh opens.", fontSize = 13.sp, color = p.muted)
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text("New PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = again, onValueChange = { again = it.filter(Char::isDigit).take(6) },
                    label = { Text("Type it again") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                if (again.isNotEmpty() && pin != again) {
                    Text("The two PINs do not match.", fontSize = 12.sp, color = p.danger)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(pin) }, enabled = ok) {
                Text("Save PIN", color = p.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = p.muted)
            }
        }
    )
}

@Composable
private fun DuplicatesDialog(vm: MainViewModel, onClose: () -> Unit) {
    val p = LocalPalette.current
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val settings by vm.settings.collectAsState()
    val names = remember(accounts) { accounts.associate { it.id to it.name } }
    val pairs = remember(entries) { com.kosh.budget.domain.importer.Dedupe.duplicatesIn(entries, differentNotes = true) }
    val fmt: (Long) -> String = { com.kosh.budget.domain.Money.format(it, settings.numberFormat == "indian") }
    fun label(e: com.kosh.budget.data.Entry): String {
        val day = DateFmt.format(LocalDate.ofEpochDay(e.date), "d MMM")
        val where = names[e.accountId].orEmpty() + (e.toAccountId?.let { " → " + names[it].orEmpty() } ?: "")
        return "$day · ${e.note.ifBlank { "Entry" }} · $where"
    }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = p.surface,
        title = { Text("Duplicate entries", color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pairs.isEmpty()) {
                    Text("No duplicates found.", color = p.muted, fontSize = 14.sp)
                } else {
                    Text("Each pair looks like one payment saved twice. Delete the one you don't want.", color = p.muted, fontSize = 13.sp)
                }
                for ((a, b) in pairs) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.bg).padding(10.dp)) {
                        Text(fmt(a.amount), fontWeight = FontWeight.Bold, color = p.text, fontSize = 15.sp)
                        for (e in listOf(a, b)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(label(e), fontSize = 13.sp, color = p.text, modifier = Modifier.weight(1f))
                                TextButton(onClick = { vm.deleteEntry(e.id) {} }) { Text("Delete", color = p.danger) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close", color = p.accent) } }
    )
}
