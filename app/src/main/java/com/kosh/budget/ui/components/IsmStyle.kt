package com.kosh.budget.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kosh.budget.ui.theme.LocalPalette
import java.util.Locale

/**
 * The purple app bar used on every screen. The strip behind the status bar is a little darker.
 * Content colour follows the accent so it stays readable on any accent.
 */
@Composable
fun KoshTopBar(
    modifier: Modifier = Modifier,
    navigation: @Composable () -> Unit = {},
    title: @Composable RowScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth().background(p.headerStatus).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(p.header).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navigation()
            title()
            actions()
        }
    }
}

@Composable
fun TopBarBack(onClick: () -> Unit) {
    val p = LocalPalette.current
    IconButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = p.onAccent)
    }
}

@Composable
fun TopBarMenu(onClick: () -> Unit) {
    val p = LocalPalette.current
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = p.onAccent)
    }
}

@Composable
fun RowScope.TopBarTitle(text: String) {
    val p = LocalPalette.current
    Text(
        text, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = p.onAccent,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(start = 8.dp)
    )
}

/** A ring that fills clockwise from the top. [content] is drawn in the middle. */
@Composable
fun DonutRing(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 150.dp,
    thickness: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = thickness.toPx()
            val d = this.size.minDimension - sw
            val topLeft = Offset(sw / 2f, sw / 2f)
            drawArc(
                color = p.surface, startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = Size(d, d), style = Stroke(width = sw)
            )
            val f = fraction.coerceIn(0f, 1f)
            if (f > 0f) {
                drawArc(
                    color = color, startAngle = -90f, sweepAngle = 360f * f, useCenter = false,
                    topLeft = topLeft, size = Size(d, d), style = Stroke(width = sw)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content)
    }
}

/** One of the small figures under the rings: a muted label and a big value. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    val p = LocalPalette.current
    Column(
        modifier.clip(RoundedCornerShape(6.dp)).background(p.surface).padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, fontSize = 13.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Text(
            value, fontSize = 20.sp,
            color = if (valueColor == Color.Unspecified) p.text else valueColor,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Green outlined square with a plus, used on the section headers. */
@Composable
fun PlusBox(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(
        modifier.size(34.dp).clip(RoundedCornerShape(5.dp))
            .border(BorderStroke(2.dp, p.income), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Add", tint = p.income, modifier = Modifier.size(22.dp))
    }
}

/** A bare green plus, used on category blocks. */
@Composable
fun PlainPlus(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Filled.Add, contentDescription = "Add", tint = p.income, modifier = Modifier.size(30.dp))
    }
}

private val avatarColors = listOf(
    Color(0xFF4DD0E1), Color(0xFFFF9800), Color(0xFF4DB6AC), Color(0xFF81C784),
    Color(0xFF64B5F6), Color(0xFFBA68C8), Color(0xFFF06292), Color(0xFFFFD54F)
)

/** Round coloured badge with the first letter of a name. */
@Composable
fun Avatar(name: String, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    val letter = name.trim().firstOrNull { it.isLetterOrDigit() }?.toString()?.uppercase(Locale.ENGLISH) ?: "?"
    val color = avatarColors[(name.lowercase(Locale.ENGLISH).hashCode() and 0x7fffffff) % avatarColors.size]
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(letter, fontSize = (size.value * 0.46f).sp, fontWeight = FontWeight.Bold, color = Color(0xFF14152A))
    }
}

/** Budget progress: green, yellow from 80 %, red past 100 %, with the percentage in the middle. */
@Composable
fun BudgetBar(spent: Long, planned: Long, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val pct = when {
        planned > 0L -> spent * 100.0 / planned
        spent > 0L -> 100.0
        else -> 0.0
    }
    val color = when {
        pct > 100.0 -> p.danger
        pct >= 80.0 -> p.warn
        else -> p.income
    }
    val fraction = (pct / 100.0).coerceIn(0.0, 1.0).toFloat()
    Box(
        modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(13.dp)).background(p.bg),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(13.dp)).background(color))
        Text(
            if (planned > 0L) String.format(Locale.ENGLISH, "%.2f %%", pct) else "No budget",
            fontSize = 12.sp, textAlign = TextAlign.Center,
            color = if (pct > 100.0) Color.White else p.muted
        )
    }
}
