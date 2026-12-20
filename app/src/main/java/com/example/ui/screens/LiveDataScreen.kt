package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.model.ConnectionStatus
import com.example.model.EcuDataMode
import com.example.model.TelemetryParam
import com.example.ui.DiagnosticUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.RpmArcGauge
import com.example.ui.components.formatTelemetryValue
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.FaultRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.MonoMedium
import com.example.ui.theme.MonoSmall
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs

@Composable
fun LiveDataScreen(
    uiState: DiagnosticUiState,
    onTogglePolling: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onOpenParamChart: (TelemetryParam) -> Unit,
    onInspectKwpFrames: () -> Unit,
    onOpenFaults: () -> Unit,
    onCaptureKwpBaseline: () -> Unit,
    onClearKwpBaseline: () -> Unit,
    onBuildKwpReport: () -> String,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridParams = TelemetryParam.entries.filter { it != TelemetryParam.RPM }
    val isKwpActive = uiState.connectionStatus == ConnectionStatus.CONNECTED && uiState.dataMode == EcuDataMode.KWP_SESSION
    val hasDecodedKwp = isKwpActive && uiState.liveValues.containsKey(TelemetryParam.RPM)
    val visibleGridParams = if (hasDecodedKwp) {
        listOf(
            TelemetryParam.COOLANT,
            TelemetryParam.MAP,
            TelemetryParam.THROTTLE,
            TelemetryParam.LOAD,
            TelemetryParam.INTAKE_TEMP,
            TelemetryParam.VOLTAGE,
        ).filter { it == TelemetryParam.VOLTAGE || uiState.liveValues.containsKey(it) }
    } else {
        gridParams
    }
    var showRawKwpGrid by remember { mutableStateOf(false) }
    var copiedReport by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(copiedReport) {
        if (copiedReport) {
            delay(1800L)
            copiedReport = false
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header row
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "پارامترهای زنده موتور",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = uiState.selectedEcu.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ConnectionStatusPill(status = uiState.connectionStatus)
            }
        }

        if (uiState.connectionStatus == ConnectionStatus.DEMO) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                DemoModeBanner(onExitDemo = onDisconnect)
            }
        }

        // Hero RPM Gauge Card (OBD-II Mode 01, Demo, AND decoded SSAT KWP2000!)
        if (!isKwpActive || hasDecodedKwp) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenParamChart(TelemetryParam.RPM) }
                        .testTag("rpm_hero_gauge"),
                    shape = RoundedCornerShape(22.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, HairlineBorder),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RpmArcGauge(
                            rpm = uiState.liveValues[TelemetryParam.RPM],
                            ecuLabel = "${uiState.selectedEcu.shortLabel} · ${uiState.selectedEcu.protocol.shortCode}",
                            modifier = Modifier.size(216.dp),
                        )
                        if (hasDecodedKwp && uiState.ssatTargetIdleRpm != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val stateText = if (uiState.ssatEngineRunning == true) "روشن" else "سوئیچ باز"
                            val stateTint = if (uiState.ssatEngineRunning == true) HealthyGreen else MotoAmber
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = stateTint.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, stateTint.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = "موتور: $stateText · دور هدف درجا: ${uiState.ssatTargetIdleRpm} RPM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = stateTint,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasDecodedKwp) {
                                HighlightStatPill(
                                    title = "فشار منیفولد",
                                    value = formatTelemetryValue(TelemetryParam.MAP, uiState.liveValues[TelemetryParam.MAP]),
                                    unit = "kPa",
                                    tint = TelemetryParam.MAP.accentColor,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                HighlightStatPill(
                                    title = "سرعت",
                                    value = formatTelemetryValue(TelemetryParam.SPEED, uiState.liveValues[TelemetryParam.SPEED]),
                                    unit = "km/h",
                                    tint = TelemetryParam.SPEED.accentColor,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HighlightStatPill(
                                title = "دمای آب",
                                value = formatTelemetryValue(TelemetryParam.COOLANT, uiState.liveValues[TelemetryParam.COOLANT]),
                                unit = "°C",
                                tint = paramStatusColor(TelemetryParam.COOLANT, uiState.liveValues[TelemetryParam.COOLANT]),
                                modifier = Modifier.weight(1f),
                            )
                            HighlightStatPill(
                                title = "ولتاژ",
                                value = formatTelemetryValue(TelemetryParam.VOLTAGE, uiState.liveValues[TelemetryParam.VOLTAGE]),
                                unit = "V",
                                tint = paramStatusColor(TelemetryParam.VOLTAGE, uiState.liveValues[TelemetryParam.VOLTAGE]),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Control Bar (visible in all modes)
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onTogglePolling,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isPolling) MotoAmber else DiagCyan,
                        contentColor = ObsidianBg,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("toggle_polling_button"),
                ) {
                    Icon(
                        imageVector = if (uiState.isPolling) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.isPolling) "توقف موقت" else "شروع خواندن زنده",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                OutlinedButton(
                    onClick = onSaveSnapshot,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    modifier = Modifier.testTag("save_snapshot_button"),
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ثبت گزارش", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (!isKwpActive || hasDecodedKwp) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "برای رسم نمودار زنده هر پارامتر روی کارت آن ضربه بزنید",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            // Live Parameter Grid Cards (OBD-II Mode 01, Demo, and decoded SSAT KWP2000)
            items(visibleGridParams, key = { it.id }) { param ->
                val value = uiState.liveValues[param]
                val tint = paramStatusColor(param, value)
                val norm = if (value == null) 0f else {
                    ((value - param.minRange) / (param.maxRange - param.minRange).coerceAtLeast(1f)).coerceIn(0f, 1f)
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenParamChart(param) }
                        .testTag("param_card_${param.id}"),
                    shape = RoundedCornerShape(16.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, if (tint == FaultRed) FaultRed.copy(alpha = 0.5f) else HairlineBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = param.shortTitleFa,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Rounded.ShowChart,
                                contentDescription = "مشاهده نمودار",
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = formatTelemetryValue(param, value),
                                    style = MonoMedium.copy(fontSize = 21.sp),
                                    color = if (value == null) TextMuted else TextPrimary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = param.unit,
                                    style = MonoSmall.copy(fontSize = 11.sp),
                                    color = tint,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
                        }

                        // Mini telemetry bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(ObsidianBg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(norm)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(tint),
                            )
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = if (hasDecodedKwp && param != TelemetryParam.VOLTAGE) "KWP 2101" else "PID ${param.pidCommand}",
                                style = MonoSmall.copy(fontSize = 10.sp),
                                color = TextMuted,
                            )
                        }
                    }
                }
            }
        }

        if (isKwpActive) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kwp_live_frame_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = ElevatedCard,
                    border = BorderStroke(1.dp, DiagCyan.copy(alpha = 0.55f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, tint = DiagCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "پارامترهای خام KWP2000 (${uiState.selectedEcu.shortLabel})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DiagCyan,
                                )
                            }
                            Text(
                                text = "فریم #${uiState.kwpFrameCount}${uiState.kwpLastUpdatedTime?.let { " · $it" }.orEmpty()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HealthyGreen,
                            )
                        }

                        // Real-time summary pills: battery voltage + 2101 byte length + 2102 live bytes
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HighlightStatPill(
                                title = "ولتاژ باتری",
                                value = formatTelemetryValue(TelemetryParam.VOLTAGE, uiState.liveValues[TelemetryParam.VOLTAGE]),
                                unit = "V",
                                tint = paramStatusColor(TelemetryParam.VOLTAGE, uiState.liveValues[TelemetryParam.VOLTAGE]),
                                modifier = Modifier.weight(1f),
                            )
                            HighlightStatPill(
                                title = "سایز 2101",
                                value = "${uiState.kwpBytes.size}",
                                unit = "B",
                                tint = DiagCyan,
                                modifier = Modifier.weight(1f),
                            )
                            val b2102Text = if (uiState.kwp2102Bytes.isEmpty()) "--" else uiState.kwp2102Bytes.joinToString(" ") { "%02X".format(it) }
                            HighlightStatPill(
                                title = "سرویس 2102",
                                value = b2102Text,
                                unit = "hex",
                                tint = MotoAmber,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (uiState.ecuIdText.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = DiagCyan.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, DiagCyan.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "ECU ID: ${uiState.ecuIdText}",
                                        style = MonoSmall.copy(color = DiagCyan),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (hasDecodedKwp) {
                                "پارامترهای اصلی (${uiState.selectedEcu.shortLabel}) به‌صورت زنده از فریم 2101 رمزگشایی شده‌اند. برای کالیبراسیون سایر بایت‌ها (اکسیژن، آوانس، سرعت) می‌توانید مرجع بگیرید و گزارش را کپی کنید."
                            } else {
                                "این ایسیو از استاندارد OBD-II Mode 01 پشتیبانی نمی‌کند و تمام پارامترها را در فریم 2101 می‌فرستد. «ثبت مرجع» را در دور آرام بزنید و کمی گاز دهید؛ بایت‌های متغیر با رنگ زرد مشخص می‌شوند."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onCaptureKwpBaseline,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MotoAmber, contentColor = ObsidianBg),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("kwp_baseline_button"),
                            ) {
                                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (uiState.kwpBaselineBytes.isEmpty()) "ثبت مرجع مقایسه" else "مرجع جدید",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(onBuildKwpReport()))
                                    copiedReport = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DiagCyan.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = if (copiedReport) HealthyGreen else DiagCyan),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("kwp_copy_report_button"),
                            ) {
                                Icon(
                                    imageVector = if (copiedReport) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (copiedReport) "کپی شد" else "کپی", style = MaterialTheme.typography.labelMedium)
                            }
                            if (uiState.kwpBaselineBytes.isNotEmpty()) {
                                TextButton(onClick = onClearKwpBaseline) {
                                    Text("لغو", color = TextMuted, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onInspectKwpFrames,
                                enabled = !uiState.isSniffing,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HealthyGreen.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthyGreen),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("kwp_inspect_ath1_button"),
                            ) {
                                Icon(Icons.Rounded.Troubleshoot, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ثبت با هدر (ATH1)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenFaults,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, FaultRed.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = FaultRed),
                                modifier = Modifier.testTag("kwp_open_faults_button"),
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("خطاها (18)", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // Collapsible live 2101 byte grid — collapsed by default once main gauges are decoded
            if (uiState.kwpBytes.isNotEmpty()) {
                val expandGrid = !hasDecodedKwp || showRawKwpGrid
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        onClick = { showRawKwpGrid = !showRawKwpGrid },
                        shape = RoundedCornerShape(12.dp),
                        color = ElevatedCard,
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("toggle_raw_kwp_grid"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (uiState.kwpBaselineBytes.isNotEmpty()) {
                                    "بایت‌های خام 2101 (تغییرات: ${uiState.kwpChangedIndices.size} مورد از ${uiState.kwpBytes.size})"
                                } else {
                                    "بایت‌های خام 2101 (${uiState.kwpBytes.size} بایت — هگز / دسیمال)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Icon(
                                imageVector = if (expandGrid) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expandGrid) "بستن بایت‌های خام" else "نمایش بایت‌های خام",
                                tint = DiagCyan,
                            )
                        }
                    }
                }
                if (expandGrid) {
                    items(uiState.kwpBytes.size, key = { "kwp_b_$it" }) { idx ->
                        val byteVal = uiState.kwpBytes[idx]
                        val baseVal = uiState.kwpBaselineBytes.getOrNull(idx)
                        val changed = idx in uiState.kwpChangedIndices
                        val borderColor = if (changed) MotoAmber else HairlineBorder
                        val bgColor = if (changed) MotoAmber.copy(alpha = 0.14f) else ElevatedCard
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, borderColor),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = "B%02d".format(idx),
                                            style = MonoSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                            color = if (changed) MotoAmber else TextMuted,
                                        )
                                    }
                                    if (changed) {
                                        Text("تغییر", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = MotoAmber)
                                    }
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "%02X".format(byteVal),
                                            style = MonoMedium.copy(fontSize = 18.sp),
                                            color = if (changed) MotoAmber else HealthyGreen,
                                        )
                                        Text(
                                            text = "$byteVal",
                                            style = MonoSmall.copy(fontSize = 11.sp),
                                            color = TextSecondary,
                                            modifier = Modifier.padding(bottom = 2.dp),
                                        )
                                    }
                                }
                                if (baseVal != null && baseVal != byteVal) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = "%02X -> %02X".format(baseVal, byteVal),
                                            style = MonoSmall.copy(fontSize = 10.sp),
                                            color = MotoAmber.copy(alpha = 0.9f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightStatPill(
    title: String,
    value: String,
    unit: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = SlateSurfaceVariant,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(text = value, style = MonoMedium, color = tint)
                    Text(text = unit, style = MonoSmall.copy(fontSize = 10.sp), color = TextMuted)
                }
            }
        }
    }
}

private fun paramStatusColor(param: TelemetryParam, value: Float?): Color {
    if (value == null) return TextMuted
    return when (param) {
        TelemetryParam.VOLTAGE -> when {
            value < 11.7f -> FaultRed
            value < 12.1f || value > 15.0f -> MotoAmber
            else -> HealthyGreen
        }
        TelemetryParam.STFT, TelemetryParam.LTFT -> when {
            abs(value) > 20f -> FaultRed
            abs(value) > 12f -> MotoAmber
            else -> HealthyGreen
        }
        else -> {
            val danger = param.dangerThreshold
            val warn = param.warnThreshold
            when {
                danger != null && value >= danger -> FaultRed
                warn != null && value >= warn -> MotoAmber
                else -> param.accentColor
            }
        }
    }
}
