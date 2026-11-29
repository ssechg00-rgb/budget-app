package com.kosh.budget.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.ui.theme.LocalPalette

/** Full-screen cover shown until the fingerprint or PIN is accepted. */
@Composable
fun LockScreen(
    pinEnabled: Boolean,
    pinLength: Int,
    fingerprintAvailable: Boolean,
    verifyPin: (String) -> Boolean,
    onFingerprint: () -> Unit,
    onUnlocked: () -> Unit
) {
    val p = LocalPalette.current
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (fingerprintAvailable) onFingerprint()
    }

    fun press(d: String) {
        if (entered.length >= 8) return
        entered += d
        error = false
        if (entered.length == pinLength) {
            if (verifyPin(entered)) {
                onUnlocked()
            } else {
                error = true
                entered = ""
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(p.bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .systemBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Kosh", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = p.accent)
        Spacer(Modifier.height(6.dp))
        Text(
            if (pinEnabled) "Enter your PIN" else "Kosh is locked",
            fontSize = 15.sp, color = p.muted
        )
        Spacer(Modifier.height(28.dp))

        if (pinEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(pinLength) { i ->
                    Box(
                        Modifier.size(16.dp).clip(CircleShape)
                            .background(if (i < entered.length) p.accent else p.surface2)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(if (error) "Wrong PIN. Try again." else " ", fontSize = 13.sp, color = p.danger)
            Spacer(Modifier.height(14.dp))
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
            for (row in rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    for (d in row) Key(d) { press(d) }
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Key("⌫") {
                    if (entered.isNotEmpty()) entered = entered.dropLast(1)
                }
                Key("0") { press("0") }
                Box(Modifier.size(72.dp))
            }
            if (fingerprintAvailable) {
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = onFingerprint) {
                    Text("Use fingerprint", color = p.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Button(
                onClick = onFingerprint,
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) {
                Text("Unlock", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text("Use your fingerprint or the phone's screen lock.", fontSize = 12.sp, color = p.faint)
        }
    }
}

@Composable
private fun Key(label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.size(72.dp).clip(CircleShape).background(p.surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 26.sp, color = p.text)
    }
}
