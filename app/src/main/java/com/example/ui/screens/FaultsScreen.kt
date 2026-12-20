package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.ecu.PersianDtcDictionary
import com.example.model.ConnectionStatus
import com.example.model.DtcBucket
import com.example.model.DtcInfo
import com.example.model.DtcSeverity
import com.example.ui.DiagnosticUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.DemoModeBanner
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.FaultRed
import com.example.ui.theme.FaultRedContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.HealthyGreenContainer
import com.example.ui.theme.MonoMedium
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SkyTelemetry
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun FaultsScreen(
    uiState: DiagnosticUiState,
    onSelectBucket: (DtcBucket) -> Unit,
    onScanDtcs: () -> Unit,
    onClearDtcs: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDictionaryMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var expandedCode by remember { mutableStateOf<String?>(null) }

    val bucketFiltered = remember(uiState.dtcList, uiState.selectedDtcBucket) {
        uiState.dtcList.filter { it.bucket == uiState.selectedDtcBucket }
    }

    val dictionaryResults = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            PersianDtcDictionary.allList.take(25)
        } else {
            val q = searchQuery.trim().lowercase()
            PersianDtcDictionary.allList.filter {
                it.code.lowercase().contains(q) ||
                    it.titleFa.lowercase().contains(q) ||
                    it.causesFa.lowercase().contains(q)
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = ElevatedCard,
            title = {
                Text(
                    text = if (uiState.dataMode == com.example.model.EcuDataMode.KWP_SESSION || uiState.selectedEcu.id == "ssat_ecu") {
                        "پاک کردن کدهای خطا (14FF00 / Mode 04)"
                    } else {
                        "پاک کردن کدهای خطا (Mode 04)"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = FaultRed,
                )
            },
            text = {
                Text(
                    text = "آیا از ارسال فرمان پاک کردن تمامی خطاها و خاموش کردن چراغ چک (MIL) مطمئن هستید؟\n\nتوجه: سوئیچ خودرو/موتور باید باز و موتور خاموش باشد. در صورتی که ایراد سخت‌افزاری رفع نشده باشد، خطا مجدداً ثبت خواهد شد.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearDtcs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FaultRed, contentColor = TextPrimary),
                    modifier = Modifier.testTag("confirm_clear_dtc"),
                ) {
                    Text("بله، پاک شود")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("انصراف", color = TextSecondary)
                }
            },
        )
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
                Text(
                    text = "خواندن و پاک کردن خطاها",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                )
                ConnectionStatusPill(status = uiState.connectionStatus)
            }
        }

        if (uiState.connectionStatus == ConnectionStatus.DEMO) {
            item {
                DemoModeBanner(onExitDemo = onDisconnect)
            }
        }

        // MIL Status Banner
        item {
            val hasFaults = uiState.dtcList.isNotEmpty()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = if (hasFaults) FaultRedContainer else HealthyGreenContainer,
                border = BorderStroke(1.dp, (if (hasFaults) FaultRed else HealthyGreen).copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background((if (hasFaults) FaultRed else HealthyGreen).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (hasFaults) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (hasFaults) FaultRed else HealthyGreen,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasFaults) "${uiState.dtcList.size} کد خطا در ایسیو ثبت شده" else "سیستم سالم — خطایی ثبت نشده",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (hasFaults) FaultRed else HealthyGreen,
                        )
                        Text(
                            text = uiState.lastDtcScanTime?.let { "آخرین اسکن: $it · ${uiState.selectedEcu.shortLabel}" }
                                ?: "برای بررسی حافظه خطای ${uiState.selectedEcu.shortLabel} روی اسکن بزنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary.copy(alpha = 0.82f),
                        )
                    }
                }
            }
        }

        // Action Buttons (Read / Clear)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onScanDtcs,
                    enabled = !uiState.isScanningDtc && !uiState.isClearingDtc,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DiagCyan, contentColor = ObsidianBg),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scan_dtc_button"),
                ) {
                    if (uiState.isScanningDtc) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ObsidianBg)
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اسکن خطاها", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = !uiState.isClearingDtc && !uiState.isScanningDtc,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FaultRed.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FaultRed),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("clear_dtc_button"),
                ) {
                    if (uiState.isClearingDtc) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = FaultRed)
                    } else {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("پاک کردن خطا", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Mode toggle: ECU scan results vs Persian DTC dictionary
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !showDictionaryMode,
                    onClick = { showDictionaryMode = false },
                    label = { Text("خطاهای ایسیو (${uiState.dtcList.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DiagCyan.copy(alpha = 0.2f),
                        selectedLabelColor = DiagCyan,
                    ),
                )
                FilterChip(
                    selected = showDictionaryMode,
                    onClick = { showDictionaryMode = true },
                    label = { Text("دیکشنری خطاهای فارسی") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MotoAmber.copy(alpha = 0.2f),
                        selectedLabelColor = MotoAmber,
                    ),
                    modifier = Modifier.testTag("dtc_dictionary_chip"),
                )
            }
        }

        if (!showDictionaryMode) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DtcBucket.entries.forEach { bucket ->
                        val count = uiState.dtcList.count { it.bucket == bucket }
                        FilterChip(
                            selected = uiState.selectedDtcBucket == bucket,
                            onClick = { onSelectBucket(bucket) },
                            label = { Text("${bucket.modeCommand} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = FaultRed.copy(alpha = 0.18f),
                                selectedLabelColor = FaultRed,
                            ),
                        )
                    }
                }
            }

            if (bucketFiltered.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ElevatedCard,
                        border = BorderStroke(1.dp, HairlineBorder),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = HealthyGreen, modifier = Modifier.size(34.dp))
                            Text(
                                text = "کد خطایی در بخش ${uiState.selectedDtcBucket.titleFa} وجود ندارد",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = "برای خواندن کدهای جدید دکمه «اسکن خطاها» را لمس کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            } else {
                items(bucketFiltered, key = { "${it.bucket.name}_${it.code}" }) { dtc ->
                    DtcCard(
                        dtc = dtc,
                        expanded = expandedCode == "${dtc.bucket.name}_${dtc.code}",
                        onToggle = {
                            val key = "${dtc.bucket.name}_${dtc.code}"
                            expandedCode = if (expandedCode == key) null else key
                        },
                    )
                }
            }
        } else {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("کد خطا (مثلاً P0134) یا نام سنسور...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MotoAmber,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = ObsidianBg,
                        unfocusedContainerColor = ObsidianBg,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dtc_search_input"),
                )
            }

            items(dictionaryResults, key = { "dict_${it.code}" }) { dtc ->
                DtcCard(
                    dtc = dtc,
                    expanded = expandedCode == "dict_${dtc.code}",
                    onToggle = {
                        val key = "dict_${dtc.code}"
                        expandedCode = if (expandedCode == key) null else key
                    },
                )
            }
        }
    }
}

@Composable
private fun DtcCard(
    dtc: DtcInfo,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val severityColor = when (dtc.severity) {
        DtcSeverity.CRITICAL -> FaultRed
        DtcSeverity.WARNING -> MotoAmber
        DtcSeverity.INFO -> SkyTelemetry
    }
    val severityIcon = when (dtc.severity) {
        DtcSeverity.CRITICAL -> Icons.Rounded.Error
        DtcSeverity.WARNING -> Icons.Rounded.WarningAmber
        DtcSeverity.INFO -> Icons.Rounded.Info
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle)
            .testTag("dtc_card_${dtc.code}"),
        shape = RoundedCornerShape(16.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, if (expanded) severityColor.copy(alpha = 0.65f) else HairlineBorder),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = severityColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, severityColor.copy(alpha = 0.4f)),
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = dtc.code,
                                style = MonoMedium,
                                color = severityColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(severityIcon, contentDescription = null, tint = severityColor, modifier = Modifier.size(15.dp))
                        Text(text = dtc.severity.labelFa, style = MaterialTheme.typography.labelSmall, color = severityColor)
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "بستن جزئیات" else "نمایش جزئیات",
                    tint = TextMuted,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = dtc.titleFa,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = HairlineBorder)
                    DetailBlock("توضیح فنی", dtc.descriptionFa, TextSecondary)
                    DetailBlock("دلایل احتمالی در خودرو/موتور ایرانی", dtc.causesFa, MotoAmber.copy(alpha = 0.9f))
                    DetailBlock("مراحل پیشنهادی عیب‌یابی", dtc.checkStepsFa, DiagCyan.copy(alpha = 0.95f))
                }
            }
        }
    }
}

@Composable
private fun DetailBlock(
    label: String,
    body: String,
    labelColor: androidx.compose.ui.graphics.Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = labelColor)
        Text(text = body, style = MaterialTheme.typography.bodySmall, color = TextPrimary.copy(alpha = 0.9f))
    }
}
