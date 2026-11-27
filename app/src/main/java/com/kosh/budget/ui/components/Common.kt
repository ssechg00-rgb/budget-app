package com.kosh.budget.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.theme.LocalPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun KCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(p.surface)
            .padding(padding),
        content = content
    )
}

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val p = LocalPalette.current
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(p.line)
    ) {
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(height / 2))
                    .background(color)
            )
        }
    }
}

/** One bar split into coloured parts, sized by value. Zero or negative parts are skipped. */
@Composable
fun SplitBar(parts: List<Pair<Long, Color>>, modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val p = LocalPalette.current
    val shown = parts.filter { it.first > 0L }
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(p.line),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        shown.forEach { part ->
            Box(
                Modifier
                    .weight(part.first.toFloat())
                    .fillMaxHeight()
                    .background(part.second)
            )
        }
    }
}

/** Small vertical bars, one per day. Bars start at [floor] so changes are easy to see. */
@Composable
fun DayBars(
    values: List<Long>,
    color: Color,
    modifier: Modifier = Modifier,
    highlightIndex: Int = -1,
    futureFrom: Int = Int.MAX_VALUE,
    floor: Long = 0L,
    height: Dp = 90.dp
) {
    val p = LocalPalette.current
    val max = values.maxOrNull() ?: 0L
    val range = (max - floor).coerceAtLeast(1L)
    Row(
        modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        values.forEachIndexed { i, v ->
            val future = i >= futureFrom
            val f = if (future) 0.03f else ((v - floor).toFloat() / range.toFloat()).coerceIn(0.03f, 1f)
            val c = when {
                future -> p.line
                i == highlightIndex -> color.copy(alpha = 0.55f)
                else -> color
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(f)
                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    .background(c)
            )
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) p.accent else p.surface,
        contentColor = if (selected) p.onAccent else p.text,
        border = BorderStroke(1.dp, if (selected) p.accent else p.line)
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) p.surface2 else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center
            ) {
                Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) p.text else p.muted)
            }
        }
    }
}

@Composable
fun MonthSwitcher(monthKey: Int, onPrev: () -> Unit, onNext: () -> Unit, subtitle: String? = null) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month", tint = p.muted)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Stats.label(monthKey), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = p.faint)
        }
        IconButton(onClick = onNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month", tint = p.muted)
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = p.text)
            }
        }
        Column(Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp)) {
            Text(title, fontSize = if (onBack == null) 22.sp else 18.sp, fontWeight = FontWeight.Bold, color = p.text)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = p.faint)
        }
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LocalPalette.current.muted)
}

/** Pie-chart icon for the Insights tab, drawn so no extra icon library is needed. */
@Composable
fun PieGlyph(modifier: Modifier = Modifier) {
    val c = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val s = 2.dp.toPx()
        val d = size.minDimension - 2 * s
        drawArc(
            color = c, startAngle = 0f, sweepAngle = 270f, useCenter = true,
            topLeft = Offset(s, s + 1f), size = Size(d, d), style = Stroke(width = s)
        )
        drawArc(
            color = c, startAngle = 270f, sweepAngle = 90f, useCenter = true,
            topLeft = Offset(s + 2f, s - 1f), size = Size(d, d)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerHost(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val ms = state.selectedDateMillis
                if (ms != null) onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = state)
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val weekDay = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
private val weekDayYear = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)

fun dayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "Today, " + date.format(shortDay)
    today.minusDays(1) -> "Yesterday, " + date.format(shortDay)
    else -> if (date.year == today.year) date.format(weekDay) else date.format(weekDayYear)
}
