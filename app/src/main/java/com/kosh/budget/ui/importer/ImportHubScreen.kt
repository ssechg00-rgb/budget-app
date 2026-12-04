package com.kosh.budget.ui.importer

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.PickedFile
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One place for every way of getting a statement into Kosh. */
@Composable
fun ImportHubScreen(vm: MainViewModel, onBack: () -> Unit, onBank: () -> Unit, onPasswords: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val picked = withContext(Dispatchers.IO) {
                    try {
                        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "statement"
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes == null || bytes.isEmpty() || bytes.size > 30_000_000) null else PickedFile(name, bytes, null)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (picked != null) vm.offerFile(picked) else Toast.makeText(context, "Could not open that file.", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(navigation = { TopBarBack(onBack) }, title = { TopBarTitle("Import statement") })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Bring in a bank, UPI or credit card statement. Kosh reads it on this phone, sorts each line into a category, " +
                    "and shows you everything before anything is saved.",
                fontSize = 13.sp, color = p.muted
            )
            HubCard("Pick a file", "PDF, Excel (.xlsx) or CSV statement saved on this phone.") {
                picker.launch(arrayOf("*/*"))
            }
            HubCard("Open my bank's website", "Log in inside Kosh, download the statement, and Kosh picks it up. Kosh never sees or stores your login.") {
                onBank()
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface).padding(14.dp)) {
                Text("From Gmail or any app", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open the email with the statement, tap the attachment, then Share (or ⋮ → Open with) and choose Kosh. " +
                        "It works the same from Files, Chrome downloads and WhatsApp.",
                    fontSize = 13.sp, color = p.muted
                )
            }
            HubCard("Statement passwords", "See, replace or remove the PDF passwords Kosh remembers.") {
                onPasswords()
            }
        }
    }

}

@Composable
private fun HubCard(title: String, body: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface).clickable(onClick = onClick).padding(14.dp)
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
        Spacer(Modifier.height(4.dp))
        Text(body, fontSize = 13.sp, color = p.muted)
    }
}
