package com.kosh.budget.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KCard
import com.kosh.budget.ui.components.Pill
import com.kosh.budget.ui.components.ScreenHeader
import com.kosh.budget.ui.components.SectionLabel
import com.kosh.budget.ui.theme.Accents
import com.kosh.budget.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onCategories: () -> Unit) {
    val p = LocalPalette.current
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }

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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Settings", onBack = onBack) }

        item {
            KCard {
                Text("Appearance", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Spacer(Modifier.height(12.dp))
                SectionLabel("Theme")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("system" to "System", "light" to "Light", "dark" to "Dark", "black" to "Pure black")
                        .forEach { (key, label) ->
                            Pill(label, settings.theme == key, onClick = { vm.updateSettings { it.copy(theme = key) } })
                        }
                }
                Spacer(Modifier.height(16.dp))
                SectionLabel("Accent colour")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Accents.keys.forEach { key ->
                        val color = if (p.isDark) Accents.dark(key) else Accents.light(key)
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(3.dp, if (settings.accent == key) p.text else Color.Transparent, CircleShape)
                                .clickable { vm.updateSettings { it.copy(accent = key) } }
                        )
                    }
                }
                Text(
                    Accents.name(settings.accent), fontSize = 12.sp, color = p.faint,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Spacer(Modifier.height(16.dp))
                SectionLabel("Number format")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Pill(
                        "₹4,45,330 · Indian", settings.numberFormat == "indian",
                        onClick = { vm.updateSettings { it.copy(numberFormat = "indian") } }
                    )
                    Pill(
                        "₹445,330 · International", settings.numberFormat == "intl",
                        onClick = { vm.updateSettings { it.copy(numberFormat = "intl") } }
                    )
                }
            }
        }

        item {
            KCard {
                Text("Savings goal", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Text(
                    "Keep ${settings.goalPercent}% of each month's income (invested + saved in bank).",
                    fontSize = 13.sp, color = p.muted
                )
                Slider(
                    value = settings.goalPercent.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(goalPercent = (v / 5f).roundToInt() * 5) } },
                    valueRange = 10f..90f,
                    steps = 15
                )
                HorizontalDivider(color = p.line)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Month-end salary counts for next month", fontSize = 14.sp, color = p.text)
                        Text(
                            "Salary received in the last 4 days of a month is counted as next month's income. " +
                                "You can still change it on each entry.",
                            fontSize = 12.sp, color = p.faint
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = settings.salaryNextMonth,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(salaryNextMonth = on) } }
                    )
                }
            }
        }

        item {
            KCard {
                Text("Categories & income sources", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Text(
                    "Add, rename or hide expense categories and income sources such as salary, rent or dividends.",
                    fontSize = 13.sp, color = p.muted
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onCategories, modifier = Modifier.fillMaxWidth()) {
                    Text("Manage categories", color = p.accent)
                }
            }
        }

        item {
            KCard {
                Text("Backup & export", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Text(
                    "Save a backup file to your phone, or pick Google Drive in the file picker. " +
                        "Restore it here on any phone.",
                    fontSize = 13.sp, color = p.muted
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { saveBackup.launch("kosh-backup-${LocalDate.now()}.json") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                ) { Text("Save backup file") }
                OutlinedButton(
                    onClick = { openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Restore from a backup file", color = p.accent) }
                OutlinedButton(
                    onClick = { saveCsv.launch("kosh-entries-${LocalDate.now()}.csv") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export entries for Excel (CSV)", color = p.accent) }
                val st = status
                if (st != null) Text(st, fontSize = 13.sp, color = p.warn, modifier = Modifier.padding(top = 6.dp))
            }
        }

        item {
            Text(
                "Kosh 0.1 · your data stays on this phone",
                fontSize = 12.sp, color = p.faint, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
        }
    }

    val restoreText = pendingRestore
    if (restoreText != null) {
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = { Text("Everything in Kosh will be replaced with the data in the backup file.") },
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
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text("Cancel") }
            }
        )
    }
}
