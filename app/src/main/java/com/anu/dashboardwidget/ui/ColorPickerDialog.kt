package com.anu.dashboardwidget.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import java.util.Locale

@Composable
internal fun DualThemeColorDialog(
    title: String,
    darkColorArgb: Int?,
    lightColorArgb: Int?,
    presets: List<Int>,
    onSave: (darkColor: Int?, lightColor: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var draftDark by remember(title, darkColorArgb) { mutableStateOf(darkColorArgb) }
    var draftLight by remember(title, lightColorArgb) { mutableStateOf(lightColorArgb) }
    var editingLight by remember(title) { mutableStateOf(false) }

    val activeColor = if (editingLight) draftLight else draftDark
    val setActiveColor: (Int?) -> Unit = { newColor ->
        if (editingLight) draftLight = newColor else draftDark = newColor
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_palette),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Customize Dark & Light independently",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeModeSlotCard(
                        label = "Dark",
                        colorArgb = draftDark,
                        selected = !editingLight,
                        onSelect = { editingLight = false },
                        onReset = { draftDark = null },
                        modifier = Modifier.weight(1f)
                    )
                    ThemeModeSlotCard(
                        label = "Light",
                        colorArgb = draftLight,
                        selected = editingLight,
                        onSelect = { editingLight = true },
                        onReset = { draftLight = null },
                        modifier = Modifier.weight(1f)
                    )
                }

                HsvVisualColorPicker(
                    slotKey = "$title:$editingLight",
                    selectedColorArgb = activeColor,
                    fallbackColorArgb = if (editingLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt(),
                    presets = presets,
                    onColorSelected = setActiveColor
                )

                val otherColor = if (editingLight) draftDark else draftLight
                if (activeColor != otherColor) {
                    FilledTonalButton(
                        onClick = {
                            if (editingLight) draftDark = draftLight else draftLight = draftDark
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (editingLight) "Copy Light color to Dark" else "Copy Dark color to Light",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draftDark, draftLight) },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Apply")
            }
        }
    )
}

@Composable
private fun ThemeModeSlotCard(
    label: String,
    colorArgb: Int?,
    selected: Boolean,
    onSelect: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (colorArgb != null) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(colorArgb))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("A", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = colorArgb?.let { formatHexRgb(it) } ?: "Auto",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (colorArgb != null) {
            IconButton(onClick = onReset, modifier = Modifier.size(24.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_reset),
                    contentDescription = "Reset $label",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun HsvVisualColorPicker(
    slotKey: String,
    selectedColorArgb: Int?,
    fallbackColorArgb: Int,
    presets: List<Int>,
    onColorSelected: (Int?) -> Unit
) {
    val latestOnColorSelected by rememberUpdatedState(onColorSelected)

    val seedHsv = remember(slotKey) {
        FloatArray(3).also { AndroidColor.colorToHSV(selectedColorArgb ?: fallbackColorArgb, it) }
    }
    var hue by remember(slotKey) { mutableFloatStateOf(seedHsv[0]) }
    var sat by remember(slotKey) { mutableFloatStateOf(seedHsv[1]) }
    var value by remember(slotKey) { mutableFloatStateOf(seedHsv[2]) }
    var hexText by remember(slotKey) {
        mutableStateOf(selectedColorArgb?.let { formatHexRgb(it) }.orEmpty())
    }
    var lastEmittedArgb by remember(slotKey) { mutableStateOf(selectedColorArgb) }

    LaunchedEffect(slotKey, selectedColorArgb) {
        if (selectedColorArgb != lastEmittedArgb) {
            lastEmittedArgb = selectedColorArgb
            if (selectedColorArgb == null) {
                hexText = ""
            } else {
                val hsv = FloatArray(3)
                AndroidColor.colorToHSV(selectedColorArgb, hsv)
                if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
                sat = hsv[1]
                value = hsv[2]
                hexText = formatHexRgb(selectedColorArgb)
            }
        }
    }

    fun applyExternalColor(argb: Int?) {
        lastEmittedArgb = argb
        if (argb == null) {
            hexText = ""
            latestOnColorSelected(null)
        } else {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(argb, hsv)
            if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
            sat = hsv[1]
            value = hsv[2]
            hexText = formatHexRgb(argb)
            latestOnColorSelected(argb)
        }
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        val argb = AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, sat, value))
        lastEmittedArgb = argb
        hexText = formatHexRgb(argb)
        latestOnColorSelected(argb)
    }

    val hueGradient = remember {
        Brush.horizontalGradient(
            listOf(
                Color.Red,
                Color.Yellow,
                Color.Green,
                Color.Cyan,
                Color.Blue,
                Color.Magenta,
                Color.Red
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .pointerInput(slotKey) {
                    detectTapGestures { offset ->
                        val newS = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val newV = 1f - (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        emitHsv(hue, newS, newV)
                    }
                }
                .pointerInput(slotKey) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val pos = change.position
                        val newS = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val newV = 1f - (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        emitHsv(hue, newS, newV)
                    }
                }
        ) {
            val pureHueColor = Color(AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f)))
            drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
            drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))

            val cx = (sat * size.width).coerceIn(0f, size.width)
            val cy = ((1f - value) * size.height).coerceIn(0f, size.height)
            drawCircle(
                color = Color.Black.copy(alpha = 0.65f),
                radius = 10.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 3.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                .pointerInput(slotKey) {
                    detectTapGestures { offset ->
                        val newH = ((offset.x / size.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 360f)
                        emitHsv(newH, sat.coerceAtLeast(0.15f), value.coerceAtLeast(0.20f))
                    }
                }
                .pointerInput(slotKey) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val newH = ((change.position.x / size.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 360f)
                        emitHsv(newH, sat.coerceAtLeast(0.15f), value.coerceAtLeast(0.20f))
                    }
                }
        ) {
            drawRect(brush = hueGradient)
            val cx = ((hue / 360f) * size.width).coerceIn(10.dp.toPx(), (size.width - 10.dp.toPx()).coerceAtLeast(10.dp.toPx()))
            val cy = size.height * 0.5f
            drawCircle(
                color = Color(AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))),
                radius = 9.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White,
                radius = 9.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 2.5.dp.toPx())
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isAuto = selectedColorArgb == null
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        width = if (isAuto) 1.5.dp else 1.dp,
                        color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable { applyExternalColor(null) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Auto",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium
                )
            }
            presets.forEach { argb ->
                val selected = selectedColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(if (selected) 28.dp else 24.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { applyExternalColor(argb) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        selectedColorArgb?.let { Color(it) }
                            ?: MaterialTheme.colorScheme.surfaceContainerLow
                    )
                    .border(1.25.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            )
            OutlinedTextField(
                value = hexText,
                onValueChange = { input ->
                    val cleaned = input.uppercase(Locale.US).filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                    hexText = cleaned
                    parseHexColorOrNull(cleaned)?.let { applyExternalColor(it) }
                },
                label = { Text("Hex (#RRGGBB)") },
                placeholder = { Text("Auto") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun formatHexRgb(argb: Int): String =
    String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)

private fun parseHexColorOrNull(raw: String): Int? {
    val clean = raw.removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
}
