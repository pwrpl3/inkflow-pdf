package com.inkflow.pdfnotes.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Interactive HSV Color Wheel/Spectrum + Hex Input + Eyedropper launcher dialog.
 */
@Composable
fun CustomColorPickerDialog(
    initialColorArgb: Int,
    onDismiss: () -> Unit,
    onLaunchEyedropper: () -> Unit,
    onColorConfirmed: (Int) -> Unit
) {
    val palette = LocalInkFlowPalette.current
    val initialHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }

    fun currentArgb(): Int = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    fun toHex(argb: Int): String = String.format("#%06X", 0xFFFFFF and argb)

    var hexDraft by remember { mutableStateOf(toHex(initialColorArgb)) }

    fun syncHexFromHsv() {
        hexDraft = toHex(currentArgb())
    }

    val previewColor = Color(currentArgb())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Custom Ink Color", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = palette.accentSoft,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .bounceClick {
                            onDismiss()
                            onLaunchEyedropper()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Colorize, contentDescription = "Eyedropper", tint = palette.accent, modifier = Modifier.size(16.dp))
                        Text("Pick from Page", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 2D Saturation x Value panel
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                sat = (offset.x / size.width).coerceIn(0f, 1f)
                                value = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                                syncHexFromHsv()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                sat = (change.position.x / size.width).coerceIn(0f, 1f)
                                value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                                syncHexFromHsv()
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val pureHue = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHue)))
                        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
                        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 10.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
                    }
                }

                // Hue Spectrum Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                hue = ((offset.x / size.width).coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.9f)
                                syncHexFromHsv()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                hue = ((change.position.x / size.width).coerceIn(0f, 1f) * 360f).coerceIn(0f, 359.9f)
                                syncHexFromHsv()
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val rainbow = listOf(
                            Color(0xFFFF0000),
                            Color(0xFFFFFF00),
                            Color(0xFF00FF00),
                            Color(0xFF00FFFF),
                            Color(0xFF0000FF),
                            Color(0xFFFF00FF),
                            Color(0xFFFF0000)
                        )
                        drawRect(brush = Brush.horizontalGradient(rainbow))
                        val hx = (hue / 360f) * size.width
                        drawLine(
                            color = Color.White,
                            start = Offset(hx, 0f),
                            end = Offset(hx, size.height),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                }

                // Preview swatch + Hex code input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(previewColor)
                            .border(1.dp, palette.borderStrong, RoundedCornerShape(10.dp))
                    )
                    OutlinedTextField(
                        value = hexDraft,
                        onValueChange = { raw ->
                            hexDraft = raw.uppercase().take(7)
                            val clean = hexDraft.removePrefix("#")
                            if (clean.length == 6) {
                                runCatching {
                                    val parsed = AndroidColor.parseColor("#$clean")
                                    val arr = FloatArray(3)
                                    AndroidColor.colorToHSV(parsed, arr)
                                    hue = arr[0]; sat = arr[1]; value = arr[2]
                                }
                            }
                        },
                        singleLine = true,
                        label = { Text("Hex") },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onColorConfirmed(currentArgb()) }) {
                Text("Use Color", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
