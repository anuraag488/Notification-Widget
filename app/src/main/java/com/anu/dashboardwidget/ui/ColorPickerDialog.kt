package com.anu.dashboardwidget.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val setActive: (Int?) -> Unit = { c -> if (editingLight) draftLight = c else draftDark = c }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Customize Dark & Light independently", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeSlotCard("Dark", draftDark, !editingLight, { editingLight = false }, { draftDark = null }, Modifier.weight(1f))
                    ThemeSlotCard("Light", draftLight, editingLight, { editingLight = true }, { draftLight = null }, Modifier.weight(1f))
                }
                HsvColorPicker("$title:$editingLight", activeColor, if (editingLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt(), presets, setActive)
                if (activeColor != (if (editingLight) draftDark else draftLight)) {
                    FilledTonalButton(
                        onClick = { if (editingLight) draftDark = draftLight else draftLight = draftDark },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_copy), null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (editingLight) "Copy Light to Dark" else "Copy Dark to Light", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { Button(onClick = { onSave(draftDark, draftLight) }, shape = RoundedCornerShape(12.dp)) { Text("Apply") } }
    )
}

@Composable
private fun ThemeSlotCard(
    label: String,
    colorArgb: Int?,
    selected: Boolean,
    onSelect: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) cs.primaryContainer else cs.surfaceContainerLow)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) cs.primary else cs.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(colorArgb?.let(::Color) ?: cs.surface).border(1.dp, cs.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) { if (colorArgb == null) Text("A", fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
            Text(
                text = colorArgb?.let(::formatHex) ?: "Auto",
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontFamily = if (colorArgb != null) FontFamily.Monospace else FontFamily.Default,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (colorArgb != null) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(cs.surface.copy(alpha = 0.6f)).clickable(onClick = onReset), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_reset), "Reset $label", tint = cs.primary, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun HsvColorPicker(
    slotKey: String,
    selectedArgb: Int?,
    fallbackArgb: Int,
    presets: List<Int>,
    onSelected: (Int?) -> Unit
) {
    val latestOnSelected by rememberUpdatedState(onSelected)
    val seed = remember(slotKey) { FloatArray(3).also { AndroidColor.colorToHSV(selectedArgb ?: fallbackArgb, it) } }
    var hue by remember(slotKey) { mutableFloatStateOf(seed[0]) }
    var sat by remember(slotKey) { mutableFloatStateOf(seed[1]) }
    var value by remember(slotKey) { mutableFloatStateOf(seed[2]) }
    var hexText by remember(slotKey) { mutableStateOf(selectedArgb?.let(::formatHex).orEmpty()) }
    var lastEmitted by remember(slotKey) { mutableStateOf(selectedArgb) }

    fun sync(argb: Int?) {
        lastEmitted = argb
        if (argb == null) {
            hexText = ""
        } else {
            val hsv = FloatArray(3).also { AndroidColor.colorToHSV(argb, it) }
            if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
            sat = hsv[1]; value = hsv[2]; hexText = formatHex(argb)
        }
    }
    LaunchedEffect(slotKey, selectedArgb) { if (selectedArgb != lastEmitted) sync(selectedArgb) }
    fun applyExternal(argb: Int?) { sync(argb); latestOnSelected(argb) }
    fun emit(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f); sat = s.coerceIn(0f, 1f); value = v.coerceIn(0f, 1f)
        val argb = AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, sat, value))
        lastEmitted = argb; hexText = formatHex(argb); latestOnSelected(argb)
    }

    val cs = MaterialTheme.colorScheme
    val hueBrush = remember { Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(144.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, cs.outline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .pointerInput(slotKey) { detectTapGestures { o -> emit(hue, (o.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f), 1f - (o.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)) } }
                .pointerInput(slotKey) { detectDragGestures { ch, _ -> ch.consume(); emit(hue, (ch.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f), 1f - (ch.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)) } }
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color(AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset((sat * size.width).coerceIn(0f, size.width), ((1f - value) * size.height).coerceIn(0f, size.height))
            drawCircle(Color.Black.copy(alpha = 0.65f), 10.dp.toPx(), c, style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, 8.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        }

        Canvas(
            Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(999.dp)).border(1.dp, cs.outline.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                .pointerInput(slotKey) { detectTapGestures { o -> emit((o.x / size.width.coerceAtLeast(1)) * 360f, sat.coerceAtLeast(0.15f), value.coerceAtLeast(0.20f)) } }
                .pointerInput(slotKey) { detectDragGestures { ch, _ -> ch.consume(); emit((ch.position.x / size.width.coerceAtLeast(1)) * 360f, sat.coerceAtLeast(0.15f), value.coerceAtLeast(0.20f)) } }
        ) {
            drawRect(hueBrush)
            val pad = 10.dp.toPx()
            val c = Offset(((hue / 360f) * size.width).coerceIn(pad, (size.width - pad).coerceAtLeast(pad)), size.height * 0.5f)
            drawCircle(Color(AndroidColor.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))), 8.5.dp.toPx(), c)
            drawCircle(Color.White, 8.5.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
        }

        Row(Modifier.fillMaxWidth().height(32.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val isAuto = selectedArgb == null
            Box(
                Modifier.height(28.dp).clip(RoundedCornerShape(999.dp)).background(if (isAuto) cs.primaryContainer else cs.surfaceContainerLow)
                    .border(if (isAuto) 1.5.dp else 1.dp, if (isAuto) cs.primary else cs.outline.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                    .clickable { applyExternal(null) }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) { Text("Auto", style = MaterialTheme.typography.labelSmall, fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium) }
            presets.forEach { argb ->
                val sel = selectedArgb == argb
                Box(
                    Modifier.size(28.dp).clip(CircleShape)
                        .border(if (sel) 2.dp else 0.dp, if (sel) cs.primary else Color.Transparent, CircleShape).padding(2.dp)
                        .clip(CircleShape).background(Color(argb)).border(1.dp, cs.outline.copy(alpha = 0.7f), CircleShape)
                        .clickable { applyExternal(argb) }
                )
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.padding(top = 6.dp).size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(selectedArgb?.let(::Color) ?: cs.surfaceContainerLow)
                    .border(1.25.dp, cs.outline.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            )
            OutlinedTextField(
                value = hexText,
                onValueChange = { input ->
                    val cleaned = input.uppercase(Locale.US).filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                    hexText = cleaned
                    parseHex(cleaned)?.let(::applyExternal)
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

private fun formatHex(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)
private fun parseHex(raw: String): Int? = raw.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { (0xFF shl 24) or it }
