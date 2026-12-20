package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ConnectionStatus
import com.example.model.TelemetryParam
import com.example.ui.DiagnosticUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.LiveOscilloscopeChart
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ChartsScreen(
    uiState: DiagnosticUiState,
    onToggleParam: (TelemetryParam) -> Unit,
    onSetWindowSeconds: (Int) -> Unit,
    onToggleStacked: () -> Unit,
    onTogglePolling: () -> Unit,
    onClearBuffer: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeParams = remember(uiState.selectedChartParams) {
        TelemetryParam.entries.filter { uiState.selectedChartParams.contains(it) }
    }

    val windowedSamples = remember(uiState.chartSamples, uiState.chartWindowSeconds) {
        val latestTs = uiState.chartSamples.lastOrNull()?.timestampMs ?: 0L
        val cutoff = latestTs - uiState.chartWindowSeconds * 1000L
        uiState.chartSamples.filter { it.timestampMs >= cutoff }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "نمودارهای زنده سنسورها",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "انتخاب هم‌زمان تا ۴ کانال (${activeParams.size}/4 فعال)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                ConnectionStatusPill(status = uiState.connectionStatus)
            }
        }

        if (uiState.connectionStatus == ConnectionStatus.DEMO) {
            item {
                DemoModeBanner(onExitDemo = onDisconnect)
            }
        }

        // Control strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onTogglePolling,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isPolling) MotoAmber else DiagCyan,
                        contentColor = ObsidianBg,
                    ),
                    modifier = Modifier.testTag("chart_toggle_polling"),
                ) {
                    Icon(
                        imageVector = if (uiState.isPolling) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (uiState.isPolling) "توقف" else "شروع", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = onToggleStacked,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    modifier = Modifier.testTag("chart_toggle_mode"),
                ) {
                    Icon(
                        imageVector = if (uiState.chartStackedMode) Icons.Rounded.ViewAgenda else Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (uiState.chartStackedMode) "مجزا" else "ترکیبی", style = MaterialTheme.typography.labelLarge)
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onClearBuffer,
                    modifier = Modifier.testTag("chart_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "پاک کردن بافر نمودار",
                        tint = TextSecondary,
                    )
                }
            }
        }

        // Time window selector
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "بازه زمانی:", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                listOf(30 to "۳۰ ثانیه", 60 to "۶۰ ثانیه", 120 to "۱۲۰ ثانیه").forEach { (sec, label) ->
                    val selected = uiState.chartWindowSeconds == sec
                    FilterChip(
                        selected = selected,
                        onClick = { onSetWindowSeconds(sec) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiagCyan.copy(alpha = 0.2f),
                            selectedLabelColor = DiagCyan,
                        ),
                    )
                }
            }
        }

        // Channel selector chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TelemetryParam.entries.forEach { param ->
                    val isSelected = uiState.selectedChartParams.contains(param)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggleParam(param) },
                        label = { Text(param.shortTitleFa) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = param.accentColor.copy(alpha = 0.22f),
                            selectedLabelColor = param.accentColor,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            selectedBorderColor = param.accentColor,
                            borderColor = HairlineBorder,
                        ),
                        modifier = Modifier.testTag("chart_chip_${param.id}"),
                    )
                }
            }
        }

        // Live Oscilloscope Chart View
        item {
            LiveOscilloscopeChart(
                samples = windowedSamples,
                params = activeParams,
                stackedMode = uiState.chartStackedMode,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Tip card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = ElevatedCard,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "راهنمای تحلیل موج سنسورها",
                        style = MaterialTheme.typography.labelLarge,
                        color = DiagCyan,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "در موتور گرم و دور آرام، ولتاژ سنسور اکسیژن (B1S1) باید مرتب بین ۰.۱ تا ۰.۹ ولت نوسان کند. ثابت ماندن نمودار نشانه خرابی سنسور، نشتی هوا یا خام‌سوزی است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}
