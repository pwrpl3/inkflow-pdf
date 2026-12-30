package com.inkflow.pdfnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkflow.pdfnotes.model.LayoutMode
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.PdfFilterMode
import com.inkflow.pdfnotes.model.StylusButtonAction
import com.inkflow.pdfnotes.storage.AppSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    documentCount: Int,
    storageSizeLabel: String,
    onUpdateSettings: (AppSettings) -> Unit,
    onExportBackupZip: () -> Unit,
    onImportBackupZip: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalInkFlowPalette.current
    val bg = palette.background
    val cardBg = palette.surface
    val borderColor = palette.border
    val textPrimary = palette.textPrimary
    val textMuted = palette.textMuted
    val accent = palette.accent

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = textPrimary)
            }
            Text(
                text = "Settings",
                color = textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Stylus & Drawing
            SettingsSectionCard(
                title = "Stylus & Drawing",
                cardBg = cardBg,
                borderColor = borderColor,
                textMuted = textMuted
            ) {
                SettingsToggleRow(
                    title = "Auto Palm Rejection",
                    subtitle = "Automatically switch to finger-scroll / pen-write when stylus is detected",
                    checked = settings.autoPalmRejection,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(autoPalmRejection = it)) }
                )
                HorizontalDivider(color = borderColor)
                SettingsToggleRow(
                    title = "Stylus Hover Preview Ring",
                    subtitle = "Show brush or eraser cursor when hovering above the screen",
                    checked = settings.showStylusHover,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(showStylusHover = it)) }
                )
                HorizontalDivider(color = borderColor)
                SettingsToggleRow(
                    title = "Hold-to-Snap Smart Shapes",
                    subtitle = "Hold still at the end of a stroke to snap lines, arrows, circles & boxes",
                    checked = settings.holdToSnapShapes,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(holdToSnapShapes = it)) }
                )
                HorizontalDivider(color = borderColor)

                // Stylus side button action
                Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Stylus Side Button Action", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StylusButtonAction.entries.forEach { action ->
                            val selected = settings.stylusButtonAction == action
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accent.copy(alpha = 0.16f) else borderColor)
                                    .clickable { onUpdateSettings(settings.copy(stylusButtonAction = action)) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(action.label, color = if (selected) accent else textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                HorizontalDivider(color = borderColor)

                // Handwriting Stabilization / Smoothing Slider
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Handwriting Stabilization", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("${((settings.stabilization / 0.75f) * 100).toInt()}%", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Reduces micro-jitter when writing on smooth glass screens", color = textMuted, fontSize = 11.sp)
                    Slider(
                        value = settings.stabilization,
                        onValueChange = { onUpdateSettings(settings.copy(stabilization = it)) },
                        valueRange = 0f..0.75f
                    )
                }
                HorizontalDivider(color = borderColor)

                // Pressure sensitivity slider
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pressure Sensitivity", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("${(settings.pressureSensitivity * 100).toInt()}%", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Slider(
                        value = settings.pressureSensitivity,
                        onValueChange = { onUpdateSettings(settings.copy(pressureSensitivity = it)) },
                        valueRange = 0.6f..1.6f
                    )
                }
            }

            // Section 2: Reading, Scrolling & Screen
            SettingsSectionCard(
                title = "Reading, Scrolling & Comfort",
                cardBg = cardBg,
                borderColor = borderColor,
                textMuted = textMuted
            ) {
                SettingsToggleRow(
                    title = "Lock Horizontal Drift in Vertical Mode",
                    subtitle = "Prevents accidental sideways shifting while scrolling up/down a PDF",
                    checked = settings.lockHorizontalDrift,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(lockHorizontalDrift = it)) }
                )
                HorizontalDivider(color = borderColor)
                SettingsToggleRow(
                    title = "Keep Screen Awake",
                    subtitle = "Prevents tablet display from dimming while reading or studying",
                    checked = settings.keepScreenAwake,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(keepScreenAwake = it)) }
                )
                HorizontalDivider(color = borderColor)
                SettingsToggleRow(
                    title = "Auto-Hide Top Bar While Writing",
                    subtitle = "Distraction-free view that fades out top controls while your pen is down",
                    checked = settings.autoHideTopBar,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(autoHideTopBar = it)) }
                )
                HorizontalDivider(color = borderColor)
                Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PDF Reading Comfort Filter", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfFilterMode.entries.forEach { filter ->
                            val selected = settings.pdfFilterMode == filter
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accent.copy(alpha = 0.16f) else borderColor)
                                    .clickable { onUpdateSettings(settings.copy(pdfFilterMode = filter)) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(filter.label, color = if (selected) accent else textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Section 3: Rendering & Quality
            SettingsSectionCard(
                title = "Ink Quality & PDF Rendering",
                cardBg = cardBg,
                borderColor = borderColor,
                textMuted = textMuted
            ) {
                SettingsToggleRow(
                    title = "Always Crisp Vector Ink",
                    subtitle = "Render finished strokes as pure vectors at native screen DPI",
                    checked = settings.alwaysVectorInk,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(alwaysVectorInk = it)) }
                )
                HorizontalDivider(color = borderColor)
                SettingsToggleRow(
                    title = "High-DPI Zoomed PDF Pages",
                    subtitle = "Re-render visible PDF pages at 3x resolution when zoomed past 175%",
                    checked = settings.highDpiZoomPdf,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(highDpiZoomPdf = it)) }
                )
            }

            // Section 4: Appearance & Defaults
            SettingsSectionCard(
                title = "Appearance & Defaults",
                cardBg = cardBg,
                borderColor = borderColor,
                textMuted = textMuted
            ) {
                SettingsToggleRow(
                    title = "Dark Mode",
                    subtitle = "Dark UI with smart ink color inversion on blank notes",
                    checked = settings.darkMode,
                    textPrimary = textPrimary,
                    textMuted = textMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(darkMode = it)) }
                )
                HorizontalDivider(color = borderColor)
                Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Default Reading Layout", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LayoutMode.entries.forEach { mode ->
                            val selected = settings.defaultLayout == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accent.copy(alpha = 0.16f) else borderColor)
                                    .clickable { onUpdateSettings(settings.copy(defaultLayout = mode)) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(mode.label, color = if (selected) accent else textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                HorizontalDivider(color = borderColor)
                Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Default Note Template", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaperTemplate.entries.forEach { tpl ->
                            val selected = settings.defaultTemplate == tpl
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) accent.copy(alpha = 0.16f) else borderColor)
                                    .clickable { onUpdateSettings(settings.copy(defaultTemplate = tpl)) }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tpl.label, color = if (selected) accent else textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Section 5: Storage & Backup
            SettingsSectionCard(
                title = "Storage & Backup",
                cardBg = cardBg,
                borderColor = borderColor,
                textMuted = textMuted
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Local Library", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("$documentCount docs · $storageSizeLabel", color = textMuted, fontSize = 13.sp)
                }
                HorizontalDivider(color = borderColor)
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onExportBackupZip).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, tint = accent)
                    Column {
                        Text("Export Library Backup (.zip)", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Save all PDFs, drawings, extra notes, folders & thumbnails", color = textMuted, fontSize = 11.5.sp)
                    }
                }
                HorizontalDivider(color = borderColor)
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onImportBackupZip).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Unarchive, contentDescription = null, tint = textPrimary)
                    Column {
                        Text("Restore Library from Backup (.zip)", color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Import documents & annotations from a previous backup", color = textMuted, fontSize = 11.5.sp)
                    }
                }
            }

            Text(
                text = "InkFlow PDF v1.7.1 · Local-First Vector PDF Annotator",
                color = textMuted,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp)
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    cardBg: Color,
    borderColor: Color,
    textMuted: Color,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            color = textMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            modifier = Modifier.fillMaxWidth().border(1.dp, borderColor, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { content() }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    textPrimary: Color,
    textMuted: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = textMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
