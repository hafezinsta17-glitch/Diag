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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionStatus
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
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridParams = TelemetryParam.entries.filter { it != TelemetryParam.RPM }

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

        // Hero RPM Gauge Card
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
                        modifier = Modifier
                            .size(216.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HighlightStatPill(
                            title = "سرعت",
                            value = formatTelemetryValue(TelemetryParam.SPEED, uiState.liveValues[TelemetryParam.SPEED]),
                            unit = "km/h",
                            tint = TelemetryParam.SPEED.accentColor,
                            modifier = Modifier.weight(1f),
                        )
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

        // Control Bar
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

        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = "برای رسم نمودار زنده هر پارامتر روی کارت آن ضربه بزنید",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }

        // Live Parameter Grid Cards
        items(gridParams, key = { it.id }) { param ->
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
                            text = "PID ${param.pidCommand}",
                            style = MonoSmall.copy(fontSize = 10.sp),
                            color = TextMuted,
                        )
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
