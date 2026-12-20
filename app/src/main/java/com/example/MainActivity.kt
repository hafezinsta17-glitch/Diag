package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.MainDestination
import com.example.ui.DiagnosticViewModel
import com.example.ui.screens.ChartsScreen
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.FaultsScreen
import com.example.ui.screens.LiveDataScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.FaultRed
import com.example.ui.theme.IranianDiagTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(SlateSurface.toArgb()),
        )
        setContent {
            IranianDiagTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    IranianDiagApp()
                }
            }
        }
    }
}

@Composable
fun IranianDiagApp(
    viewModel: DiagnosticViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scanLogs by viewModel.scanLogs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.all { it }
        viewModel.onBluetoothPermissionResult(granted)
    }

    val requestBluetoothPermissions = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                ),
            )
        } else {
            viewModel.refreshBluetoothState()
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    if (uiState.currentTab != MainDestination.CONNECT) {
        BackHandler {
            viewModel.navigateTo(MainDestination.CONNECT)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = SlateSurface,
                        tonalElevation = 0.dp,
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = uiState.currentTab == dest
                            val icon = navIcon(dest, selected)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    if (dest == MainDestination.FAULTS && uiState.dtcList.isNotEmpty()) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = FaultRed, contentColor = TextPrimary) {
                                                    Text("${uiState.dtcList.size}")
                                                }
                                            },
                                        ) {
                                            Icon(icon, contentDescription = dest.titleFa)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = dest.titleFa)
                                    }
                                },
                                label = {
                                    Text(
                                        text = dest.titleFa,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = DiagCyan,
                                    selectedTextColor = DiagCyan,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = ElevatedCard,
                                ),
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Spacer(modifier = Modifier.weight(0.2f))
                        MainDestination.entries.forEach { dest ->
                            val selected = uiState.currentTab == dest
                            val icon = navIcon(dest, selected)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    if (dest == MainDestination.FAULTS && uiState.dtcList.isNotEmpty()) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = FaultRed, contentColor = TextPrimary) {
                                                    Text("${uiState.dtcList.size}")
                                                }
                                            },
                                        ) {
                                            Icon(icon, contentDescription = dest.titleFa)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = dest.titleFa)
                                    }
                                },
                                label = {
                                    Text(text = dest.titleFa, style = MaterialTheme.typography.labelSmall)
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = DiagCyan,
                                    selectedTextColor = DiagCyan,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = ElevatedCard,
                                ),
                                modifier = Modifier.testTag("rail_${dest.name.lowercase()}"),
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Crossfade(
                        targetState = uiState.currentTab,
                        label = "screen_crossfade",
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp),
                    ) { tab ->
                        when (tab) {
                            MainDestination.CONNECT -> ConnectScreen(
                                uiState = uiState,
                                savedLogsCount = scanLogs.size,
                                onRequestBtPermission = requestBluetoothPermissions,
                                onRefreshBt = viewModel::refreshBluetoothState,
                                onSelectCategory = viewModel::selectCategory,
                                onSelectEcu = viewModel::selectEcu,
                                onConnectDevice = viewModel::connectToDevice,
                                onDisconnect = viewModel::disconnect,
                                onToggleDemo = viewModel::toggleDemoMode,
                                onRunDeepProbe = viewModel::runDeepDiagnosticSniffer,
                                onNavigate = viewModel::navigateTo,
                            )

                            MainDestination.LIVE -> LiveDataScreen(
                                uiState = uiState,
                                onTogglePolling = viewModel::togglePolling,
                                onSaveSnapshot = { viewModel.saveScanSnapshot() },
                                onOpenParamChart = viewModel::openParamInChart,
                                onInspectKwpFrames = viewModel::runSsatFrameInspector,
                                onOpenFaults = { viewModel.navigateTo(MainDestination.FAULTS) },
                                onCaptureKwpBaseline = viewModel::captureKwpBaseline,
                                onClearKwpBaseline = viewModel::clearKwpBaseline,
                                onBuildKwpReport = viewModel::buildKwpByteReport,
                                onDisconnect = viewModel::disconnect,
                            )

                            MainDestination.CHARTS -> ChartsScreen(
                                uiState = uiState,
                                onToggleParam = viewModel::toggleChartParam,
                                onSetWindowSeconds = viewModel::setChartWindowSeconds,
                                onToggleStacked = viewModel::toggleChartStackedMode,
                                onTogglePolling = viewModel::togglePolling,
                                onClearBuffer = viewModel::clearChartBuffer,
                                onDisconnect = viewModel::disconnect,
                            )

                            MainDestination.FAULTS -> FaultsScreen(
                                uiState = uiState,
                                onSelectBucket = viewModel::selectDtcBucket,
                                onScanDtcs = viewModel::scanDtcCodes,
                                onClearDtcs = viewModel::clearDtcCodes,
                                onDisconnect = viewModel::disconnect,
                            )

                            MainDestination.TOOLS -> ToolsScreen(
                                uiState = uiState,
                                scanLogs = scanLogs,
                                onSendCommand = viewModel::sendCustomTerminalCommand,
                                onRunDeepProbe = viewModel::runDeepDiagnosticSniffer,
                                onInspectKwpFrames = viewModel::runSsatFrameInspector,
                                onClearTerminal = viewModel::clearTerminalLogs,
                                onDeleteLog = viewModel::deleteScanLog,
                                onClearAllLogs = viewModel::clearAllScanLogs,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun navIcon(dest: MainDestination, selected: Boolean) = when (dest) {
    MainDestination.CONNECT -> if (selected) Icons.Rounded.Bluetooth else Icons.Outlined.Bluetooth
    MainDestination.LIVE -> if (selected) Icons.Rounded.Speed else Icons.Outlined.Speed
    MainDestination.CHARTS -> if (selected) Icons.Rounded.ShowChart else Icons.Outlined.ShowChart
    MainDestination.FAULTS -> if (selected) Icons.Rounded.Error else Icons.Outlined.ErrorOutline
    MainDestination.TOOLS -> if (selected) Icons.Rounded.Build else Icons.Outlined.Build
}
