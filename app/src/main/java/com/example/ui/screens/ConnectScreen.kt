package com.example.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBluetooth
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BluetoothDeviceUi
import com.example.model.ConnectionStatus
import com.example.model.EcuDataMode
import com.example.model.EcuProfile
import com.example.model.MainDestination
import com.example.model.TelemetryParam
import com.example.model.VehicleCategory
import com.example.ui.DiagnosticUiState
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.DemoModeBanner
import com.example.ui.components.EcuPickerSheet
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

@Composable
fun ConnectScreen(
    uiState: DiagnosticUiState,
    savedLogsCount: Int,
    onRequestBtPermission: () -> Unit,
    onRefreshBt: () -> Unit,
    onSelectCategory: (VehicleCategory) -> Unit,
    onSelectEcu: (EcuProfile) -> Unit,
    onConnectDevice: (BluetoothDeviceUi) -> Unit,
    onDisconnect: () -> Unit,
    onToggleDemo: () -> Unit,
    onRunDeepProbe: () -> Unit,
    onNavigate: (MainDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showEcuPicker by remember { mutableStateOf(false) }

    val accentColor = if (uiState.selectedCategory == VehicleCategory.MOTORCYCLE) MotoAmber else DiagCyan

    if (showEcuPicker) {
        EcuPickerSheet(
            selectedEcu = uiState.selectedEcu,
            initialCategory = uiState.selectedCategory,
            onSelect = onSelectEcu,
            onDismiss = { showEcuPicker = false },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero banner with custom automotive car + motorcycle blueprint illustration
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                shape = RoundedCornerShape(22.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_diag_hero_1797769404085),
                        contentDescription = "تصویر فنی عیب‌یابی خودرو و موتورسیکلت",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        ObsidianBg.copy(alpha = 0.25f),
                                        ObsidianBg.copy(alpha = 0.88f),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "دیاگ ایرانی",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "ELM327 Bluetooth · خودرو و موتورسیکلت",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                            }
                            ConnectionStatusPill(status = uiState.connectionStatus)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.connectionStatus == ConnectionStatus.ERROR) FaultRed else TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (uiState.connectionStatus == ConnectionStatus.CONNECTED ||
                                uiState.connectionStatus == ConnectionStatus.DEMO ||
                                uiState.connectionStatus == ConnectionStatus.ADAPTER_ONLY
                            ) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = onDisconnect,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FaultRed.copy(alpha = 0.18f),
                                        contentColor = FaultRed,
                                    ),
                                    border = BorderStroke(1.dp, FaultRed.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("disconnect_button"),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("قطع", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.connectionStatus == ConnectionStatus.DEMO) {
            item {
                DemoModeBanner(onExitDemo = onDisconnect)
            }
        }

        if (uiState.connectionStatus == ConnectionStatus.ADAPTER_ONLY ||
            (uiState.connectionStatus == ConnectionStatus.CONNECTED && uiState.dataMode == EcuDataMode.KWP_SESSION)
        ) {
            item {
                val isAdapterOnly = uiState.connectionStatus == ConnectionStatus.ADAPTER_ONLY
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ecu_diag_warning_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = MotoAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "هشدار ارتباط ایسیو",
                                tint = MotoAmber,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isAdapterOnly) {
                                        "آداپتور متصل شد اما داده‌ای از ایسیو دریافت نشد"
                                    } else {
                                        "نشست KWP2000 باز شد (بدون پاسخ Mode 01)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MotoAmber,
                                )
                                Text(
                                    text = if (isAdapterOnly) {
                                        "مطمئن شوید سوئیچ خودرو باز است. برای بررسی تمام پروتکل‌های KWP/CAN روی «تست عمیق پروتکل» بزنید یا پاسخ خام را در ترمینال ببینید."
                                    } else {
                                        "این ایسیو احتمالاً از فریم‌های اختصاصی 21xx/18xx استفاده می‌کند. برای بررسی دقیق، تست عمیق یا ترمینال را باز کنید."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary.copy(alpha = 0.9f),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onRunDeepProbe,
                                enabled = !uiState.isSniffing,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MotoAmber,
                                    contentColor = ObsidianBg,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("run_deep_probe_button"),
                            ) {
                                if (uiState.isSniffing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = ObsidianBg,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Troubleshoot,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تست عمیق پروتکل", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onNavigate(MainDestination.TOOLS) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MotoAmber),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("open_terminal_from_banner"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ترمینال", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Category Switcher (Car vs Motorcycle)
        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vehicle_category_toggle"),
            ) {
                VehicleCategory.entries.forEachIndexed { index, category ->
                    val isSelected = uiState.selectedCategory == category
                    val icon = if (category == VehicleCategory.CAR) Icons.Rounded.DirectionsCar else Icons.Rounded.TwoWheeler
                    val catAccent = if (category == VehicleCategory.MOTORCYCLE) MotoAmber else DiagCyan
                    SegmentedButton(
                        selected = isSelected,
                        onClick = { onSelectCategory(category) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = catAccent.copy(alpha = 0.18f),
                            activeContentColor = catAccent,
                            activeBorderColor = catAccent.copy(alpha = 0.65f),
                            inactiveContainerColor = ElevatedCard,
                            inactiveContentColor = TextSecondary,
                            inactiveBorderColor = HairlineBorder,
                        ),
                        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    ) {
                        Text(
                            text = if (category == VehicleCategory.CAR) "خودروهای ایرانی" else "موتورسیکلت‌های ایرانی",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        // Active ECU selector card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showEcuPicker = true }
                    .testTag("select_ecu_card"),
                shape = RoundedCornerShape(18.dp),
                color = ElevatedCard,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accentColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = "ایسیو",
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "ایسیو انتخاب‌شده (برای تغییر ضربه بزنید)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                                Text(
                                    text = uiState.selectedEcu.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "تغییر ایسیو",
                            tint = accentColor,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InfoMiniChip(
                            label = uiState.selectedEcu.protocol.shortCode,
                            tint = accentColor,
                            isLtr = true,
                        )
                        InfoMiniChip(
                            label = uiState.selectedEcu.brandGroup,
                            tint = TextSecondary,
                        )
                        uiState.selectedEcu.customHeader?.let { header ->
                            InfoMiniChip(
                                label = "HDR $header",
                                tint = TextMuted,
                                isLtr = true,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.selectedEcu.modelsFa,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )

                    if (uiState.selectedCategory == VehicleCategory.MOTORCYCLE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MotoAmber.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Cable, contentDescription = null, tint = MotoAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${uiState.selectedEcu.connectorTypeFa} — ${uiState.selectedEcu.pinoutSummaryFa}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary.copy(alpha = 0.9f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick telemetry summary row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickMetricBox(
                    title = "باتری",
                    value = formatTelemetryValue(TelemetryParam.VOLTAGE, uiState.liveValues[TelemetryParam.VOLTAGE]) + "V",
                    icon = Icons.Rounded.BatteryChargingFull,
                    tint = HealthyGreen,
                    modifier = Modifier.weight(1f),
                )
                QuickMetricBox(
                    title = "خطاها",
                    value = "${uiState.dtcList.size}",
                    icon = Icons.Rounded.ErrorOutline,
                    tint = if (uiState.dtcList.isEmpty()) HealthyGreen else FaultRed,
                    modifier = Modifier.weight(1f),
                )
                QuickMetricBox(
                    title = "سوابق",
                    value = "$savedLogsCount",
                    icon = Icons.Rounded.Terminal,
                    tint = DiagCyan,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Quick shortcuts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ShortcutTile(
                    title = "پارامترهای زنده",
                    subtitle = "RPM و سنسورها",
                    icon = Icons.Rounded.Speed,
                    tint = DiagCyan,
                    onClick = { onNavigate(MainDestination.LIVE) },
                    modifier = Modifier.weight(1f).testTag("shortcut_live"),
                )
                ShortcutTile(
                    title = "نمودار آنلاین",
                    subtitle = "موج سنسورها",
                    icon = Icons.Rounded.ShowChart,
                    tint = MotoAmber,
                    onClick = { onNavigate(MainDestination.CHARTS) },
                    modifier = Modifier.weight(1f).testTag("shortcut_charts"),
                )
            }
        }

        // Real Bluetooth ELM327 Devices section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = DiagCyan, modifier = Modifier.size(20.dp))
                    Text(
                        text = "آداپتورهای بلوتوث جفت‌شده (ELM327)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }
                IconButton(
                    onClick = onRefreshBt,
                    modifier = Modifier.testTag("refresh_bt_button"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "بروزرسانی لیست بلوتوث", tint = DiagCyan)
                }
            }
        }

        if (!uiState.isBluetoothAvailable) {
            item {
                BluetoothNoticeCard(
                    title = "سخت‌افزار بلوتوث در دسترس نیست",
                    subtitle = "این دستگاه از بلوتوث پشتیبانی نمی‌کند (مثلاً روی شبیه‌ساز مرورگر). برای تست محیط و نمودارها می‌توانید از حالت نمایشی استفاده کنید.",
                    primaryLabel = if (uiState.connectionStatus == ConnectionStatus.DEMO) "خروج از حالت نمایشی" else "فعال‌سازی حالت نمایشی",
                    onPrimary = onToggleDemo,
                )
            }
        } else if (!uiState.hasBluetoothPermission) {
            item {
                BluetoothNoticeCard(
                    title = "نیاز به مجوز بلوتوث",
                    subtitle = "برای یافتن و اتصال به آداپتور OBD-II / ELM327 جفت‌شده، مجوز اتصال بلوتوث را صادر کنید.",
                    primaryLabel = "درخواست مجوز بلوتوث",
                    onPrimary = onRequestBtPermission,
                )
            }
        } else if (!uiState.isBluetoothEnabled) {
            item {
                BluetoothNoticeCard(
                    title = "بلوتوث گوشی خاموش است",
                    subtitle = "برای اتصال به دانگل ELM327، بلوتوث دستگاه خود را روشن کنید.",
                    primaryLabel = "روشن کردن بلوتوث",
                    onPrimary = {
                        runCatching {
                            context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }
                    },
                )
            }
        } else if (uiState.pairedDevices.isEmpty()) {
            item {
                BluetoothNoticeCard(
                    title = "هیچ آداپتوری جفت (Pair) نشده",
                    subtitle = "ابتدا در تنظیمات بلوتوث گوشی، به آداپتور OBDII یا ELM327 (معمولاً رمز 1234 یا 0000) متصل شوید.",
                    primaryLabel = "باز کردن تنظیمات بلوتوث",
                    onPrimary = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        }
                    },
                )
            }
        } else {
            items(uiState.pairedDevices, key = { it.address }) { device ->
                val isCurrent = uiState.connectedDevice?.address == device.address &&
                    (uiState.connectionStatus == ConnectionStatus.CONNECTED ||
                        uiState.connectionStatus == ConnectionStatus.ADAPTER_ONLY ||
                        uiState.connectionStatus == ConnectionStatus.CONNECTING ||
                        uiState.connectionStatus == ConnectionStatus.INITIALIZING)
                val isAdapterOnlyCurrent = isCurrent && uiState.connectionStatus == ConnectionStatus.ADAPTER_ONLY
                val currentAccent = if (isAdapterOnlyCurrent) MotoAmber else DiagCyan
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = uiState.connectionStatus != ConnectionStatus.CONNECTING) {
                            if (isCurrent) onDisconnect() else onConnectDevice(device)
                        }
                        .testTag("bt_device_${device.address}"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCurrent) currentAccent.copy(alpha = 0.12f) else ElevatedCard,
                    border = BorderStroke(
                        1.dp,
                        when {
                            isCurrent -> currentAccent
                            device.isLikelyObd -> DiagCyan.copy(alpha = 0.4f)
                            else -> HairlineBorder
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (device.isLikelyObd) DiagCyan.copy(alpha = 0.16f) else SlateSurfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isCurrent) Icons.Rounded.BluetoothConnected else Icons.Rounded.SettingsBluetooth,
                                    contentDescription = null,
                                    tint = if (device.isLikelyObd || isCurrent) DiagCyan else TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (device.isLikelyObd) {
                                        InfoMiniChip(label = "OBD", tint = HealthyGreen, isLtr = true)
                                    }
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = device.address,
                                        style = MonoSmall,
                                        color = TextMuted,
                                    )
                                }
                            }
                        }

                        if (isCurrent && (uiState.connectionStatus == ConnectionStatus.CONNECTING || uiState.connectionStatus == ConnectionStatus.INITIALIZING)) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = DiagCyan,
                            )
                        } else {
                            Text(
                                text = if (isCurrent) "قطع" else "اتصال",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isCurrent) FaultRed else DiagCyan,
                            )
                        }
                    }
                }
            }
        }

        // Transparent Demo Preview Toggle card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SlateSurfaceVariant,
                border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "حالت نمایشی / آزمایشی (بدون آداپتور)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MotoAmber,
                        )
                        Text(
                            text = "فقط برای بررسی نمودارها، گیج‌ها و محیط عیب‌یابی پیش از اتصال واقعی به خودرو یا موتور.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = onToggleDemo,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MotoAmber),
                        modifier = Modifier.testTag("toggle_demo_button"),
                    ) {
                        Icon(
                            imageVector = if (uiState.connectionStatus == ConnectionStatus.DEMO) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (uiState.connectionStatus == ConnectionStatus.DEMO) "توقف" else "شروع")
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoMiniChip(
    label: String,
    tint: Color,
    isLtr: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
    ) {
        val content: @Composable () -> Unit = {
            Text(
                text = label,
                style = if (isLtr) MonoSmall.copy(fontWeight = FontWeight.SemiBold) else MaterialTheme.typography.labelSmall,
                color = tint,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        if (isLtr) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
        } else {
            content()
        }
    }
}

@Composable
private fun QuickMetricBox(
    title: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = value,
                    style = MonoMedium,
                    color = TextPrimary,
                    maxLines = 1,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun ShortcutTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BluetoothNoticeCard(
    title: String,
    subtitle: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Button(
                onClick = onPrimary,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DiagCyan, contentColor = ObsidianBg),
                modifier = Modifier.testTag("bt_notice_action"),
            ) {
                Text(primaryLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
