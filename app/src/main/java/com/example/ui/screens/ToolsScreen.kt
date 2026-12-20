package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.data.ecu.ConnectorGuides
import com.example.data.local.ScanLogEntity
import com.example.model.VehicleCategory
import com.example.ui.DiagnosticUiState
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.FaultRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.MonoSmall
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ToolSubTab(val labelFa: String) {
    TERMINAL("ترمینال"),
    HISTORY("سوابق"),
    PINOUT("راهنمای سوکت"),
}

@Composable
fun ToolsScreen(
    uiState: DiagnosticUiState,
    scanLogs: List<ScanLogEntity>,
    onSendCommand: (String) -> Unit,
    onRunDeepProbe: () -> Unit,
    onInspectKwpFrames: () -> Unit,
    onClearTerminal: () -> Unit,
    onDeleteLog: (Long) -> Unit,
    onClearAllLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeSubTab by remember { mutableStateOf(ToolSubTab.TERMINAL) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "ابزار تخصصی و سوابق",
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ToolSubTab.entries.forEachIndexed { index, tab ->
                val icon = when (tab) {
                    ToolSubTab.TERMINAL -> Icons.Rounded.Terminal
                    ToolSubTab.HISTORY -> Icons.Rounded.History
                    ToolSubTab.PINOUT -> Icons.Rounded.Cable
                }
                SegmentedButton(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = DiagCyan.copy(alpha = 0.18f),
                        activeContentColor = DiagCyan,
                        activeBorderColor = DiagCyan.copy(alpha = 0.6f),
                        inactiveContainerColor = ElevatedCard,
                        inactiveContentColor = TextSecondary,
                        inactiveBorderColor = HairlineBorder,
                    ),
                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tools_tab_${tab.name.lowercase()}"),
                ) {
                    Text(tab.labelFa, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }

        when (activeSubTab) {
            ToolSubTab.TERMINAL -> TerminalPane(
                uiState = uiState,
                onSendCommand = onSendCommand,
                onRunDeepProbe = onRunDeepProbe,
                onInspectKwpFrames = onInspectKwpFrames,
                onClearTerminal = onClearTerminal,
                modifier = Modifier.weight(1f),
            )
            ToolSubTab.HISTORY -> HistoryPane(
                scanLogs = scanLogs,
                onDeleteLog = onDeleteLog,
                onClearAllLogs = onClearAllLogs,
                modifier = Modifier.weight(1f),
            )
            ToolSubTab.PINOUT -> PinoutGuidesPane(
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TerminalPane(
    uiState: DiagnosticUiState,
    onSendCommand: (String) -> Unit,
    onRunDeepProbe: () -> Unit,
    onInspectKwpFrames: () -> Unit,
    onClearTerminal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var commandInput by remember { mutableStateOf("") }
    var copiedRecently by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val quickCommands = listOf("ATZ", "ATI", "ATRV", "ATDP", "2101", "2102", "1800FF00", "14FF00", "1081", "10C0", "0100", "010C", "0105", "03", "07", "04")

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800L)
            copiedRecently = false
        }
    }

    LaunchedEffect(uiState.terminalLogs.size) {
        if (uiState.terminalLogs.isNotEmpty()) {
            listState.animateScrollToItem(uiState.terminalLogs.lastIndex)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Quick AT / OBD command chips + ATH1 capture
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssistChip(
                onClick = onInspectKwpFrames,
                enabled = !uiState.isSniffing,
                label = {
                    Text(
                        text = "تحلیل 2101 (ATH1)",
                        style = MaterialTheme.typography.labelSmall,
                        color = HealthyGreen,
                        maxLines = 1,
                    )
                },
                colors = AssistChipDefaults.assistChipColors(containerColor = HealthyGreen.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, HealthyGreen.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("terminal_ath1_inspect_chip"),
            )
            quickCommands.forEach { cmd ->
                AssistChip(
                    onClick = { onSendCommand(cmd) },
                    label = {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(cmd, style = MonoSmall.copy(fontWeight = FontWeight.SemiBold), color = DiagCyan)
                        }
                    },
                    colors = AssistChipDefaults.assistChipColors(containerColor = ElevatedCard),
                    border = BorderStroke(1.dp, HairlineBorder),
                )
            }
        }

        // Terminal console output
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = ObsidianBg,
            border = BorderStroke(1.dp, HairlineBorder),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "کنسول خام AT / OBD-II",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = onRunDeepProbe,
                            enabled = !uiState.isSniffing,
                            label = {
                                Text(
                                    text = if (uiState.isSniffing) "در حال اسکن..." else "اسکن عمیق",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MotoAmber,
                                    maxLines = 1,
                                )
                            },
                            leadingIcon = {
                                if (uiState.isSniffing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MotoAmber,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Troubleshoot,
                                        contentDescription = null,
                                        tint = MotoAmber,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MotoAmber.copy(alpha = 0.12f),
                            ),
                            border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("terminal_deep_probe_button"),
                        )
                        IconButton(
                            onClick = {
                                if (uiState.terminalLogs.isNotEmpty()) {
                                    val logText = uiState.terminalLogs.joinToString("\n") { entry ->
                                        val dir = if (entry.isOutgoing) ">" else "<"
                                        "${entry.timestamp} $dir ${entry.text}"
                                    }
                                    clipboardManager.setText(AnnotatedString(logText))
                                    copiedRecently = true
                                }
                            },
                            enabled = uiState.terminalLogs.isNotEmpty(),
                            modifier = Modifier.testTag("terminal_copy_log_button"),
                        ) {
                            Icon(
                                imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "کپی گزارش کنسول",
                                tint = if (copiedRecently) HealthyGreen else TextSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = onClearTerminal,
                            modifier = Modifier.testTag("terminal_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "پاک کردن کنسول",
                                tint = TextMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = HairlineBorder)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(uiState.terminalLogs, key = { it.id }) { entry ->
                            val textColor = when {
                                entry.isError -> FaultRed
                                entry.isOutgoing -> MotoAmber
                                else -> HealthyGreen
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = entry.timestamp,
                                    style = MonoSmall.copy(fontSize = 10.sp),
                                    color = TextMuted,
                                )
                                Text(
                                    text = if (entry.isOutgoing) ">" else "<",
                                    style = MonoSmall.copy(fontWeight = FontWeight.Bold),
                                    color = textColor,
                                )
                                Text(
                                    text = entry.text,
                                    style = MonoSmall,
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Command input bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it.uppercase() },
                    placeholder = { Text("ATZ, 010C, 03...", style = MonoSmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MonoSmall.copy(color = TextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DiagCyan,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = ElevatedCard,
                        unfocusedContainerColor = ElevatedCard,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("terminal_command_input"),
                )
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DiagCyan,
                modifier = Modifier.size(52.dp),
            ) {
                IconButton(
                    onClick = {
                        if (commandInput.isNotBlank()) {
                            onSendCommand(commandInput)
                            commandInput = ""
                        }
                    },
                    modifier = Modifier.testTag("terminal_send_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "ارسال دستور",
                        tint = ObsidianBg,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryPane(
    scanLogs: List<ScanLogEntity>,
    onDeleteLog: (Long) -> Unit,
    onClearAllLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatter = remember { SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (scanLogs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${scanLogs.size} گزارش ذخیره‌شده",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
                TextButton(onClick = onClearAllLogs) {
                    Text("حذف همه", color = FaultRed)
                }
            }
        }

        if (scanLogs.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = ElevatedCard,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = TextMuted, modifier = Modifier.size(38.dp))
                    Text("هنوز گزارشی ثبت نشده", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "در تب «پارامترها» روی دکمه «ثبت گزارش» بزنید تا اسنپ‌شات وضعیت موتور، ولتاژ و کدهای خطا ذخیره شود.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(scanLogs, key = { it.id }) { log ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ElevatedCard,
                        border = BorderStroke(1.dp, HairlineBorder),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = log.ecuName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = "${formatter.format(Date(log.timestampMs))} · ${log.protocolCode}",
                                            style = MonoSmall.copy(fontSize = 11.sp),
                                            color = TextMuted,
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteLog(log.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "حذف گزارش", tint = TextMuted, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HistoryBadge(log.vehicleCategory, if (log.vehicleCategory == "موتورسیکلت") MotoAmber else DiagCyan)
                                HistoryBadge("${log.dtcCount} خطا", if (log.dtcCount == 0) HealthyGreen else FaultRed)
                                if (log.isDemoMode) {
                                    HistoryBadge("نمایشی", MotoAmber)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "خطاها: ${log.dtcCodesSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Text(
                                text = "دور موتور: ${log.rpmSnapshot} rpm  |  دمای آب: ${log.coolantTempC}°C  |  باتری: ${String.format(Locale.US, "%.1f", log.batteryVoltage)}V",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryBadge(label: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PinoutGuidesPane(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(ConnectorGuides.allGuides, key = { it.id }) { guide ->
            val accent = if (guide.category == VehicleCategory.MOTORCYCLE) MotoAmber else DiagCyan
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = ElevatedCard,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = guide.titleFa, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(text = guide.subtitleFa, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    HorizontalDivider(color = HairlineBorder)
                    guide.pins.forEach { pin ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(pin.colorHint),
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = pin.pinNumber,
                                    style = MonoSmall.copy(fontWeight = FontWeight.Bold),
                                    color = pin.colorHint,
                                    modifier = Modifier.width(68.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(text = pin.signal, style = MonoSmall, color = TextPrimary)
                                }
                                Text(text = pin.descriptionFa, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MotoAmber.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MotoAmber, modifier = Modifier.size(18.dp))
                            Text(text = guide.warningFa, style = MaterialTheme.typography.bodySmall, color = TextPrimary.copy(alpha = 0.9f))
                        }
                    }
                }
            }
        }
    }
}
