package com.kosh.budget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.ui.theme.LocalPalette

/** One line in a [PickSheet]. [group] draws a small heading whenever it changes. */
class Choice(val id: Long, val label: String, val group: String? = null, val sub: String? = null)

/** A bottom sheet with a list to pick one item from. */
@Composable
fun PickSheet(
    title: String,
    choices: List<Choice>,
    selected: Long?,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "Add new",
    onEdit: ((Long) -> Unit)? = null
) {
    val p = LocalPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.bg, contentColor = p.text) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f))
                if (onAdd != null) {
                    TextButton(onClick = onAdd) { Text(addLabel, color = p.income, fontWeight = FontWeight.SemiBold) }
                }
            }
            var lastGroup: String? = null
            for (c in choices) {
                if (c.group != null && c.group != lastGroup) {
                    Text(
                        c.group, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.faint,
                        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp)
                    )
                    lastGroup = c.group
                }
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(c.id) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.label, fontSize = 16.sp, color = if (c.id == selected) p.accent else p.text)
                        if (c.sub != null) Text(c.sub, fontSize = 12.sp, color = p.faint)
                    }
                    if (c.id == selected) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = p.accent)
                    if (onEdit != null) {
                        IconButton(onClick = { onEdit(c.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit " + c.label, tint = p.muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/** A label above a tappable value with a dropdown arrow and an underline, like the iSaveMoney form fields. */
@Composable
fun PickerField(
    label: String,
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = p.muted)
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                value ?: placeholder, fontSize = 17.sp,
                color = if (value != null) p.text else p.faint, modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = p.muted)
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        HorizontalDivider(color = p.line)
    }
}
