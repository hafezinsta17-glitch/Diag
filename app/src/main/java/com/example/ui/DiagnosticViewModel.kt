package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.bluetooth.Elm327BluetoothManager
import com.example.data.bluetooth.Elm327Parser
import com.example.data.ecu.IranianEcuCatalog
import com.example.data.ecu.PersianDtcDictionary
import com.example.data.local.AppDatabase
import com.example.data.local.DiagRepository
import com.example.data.local.ScanLogEntity
import com.example.model.BluetoothDeviceUi
import com.example.model.ConnectionStatus
import com.example.model.DtcBucket
import com.example.model.DtcInfo
import com.example.model.EcuDataMode
import com.example.model.EcuProfile
import com.example.model.LiveSamplePoint
import com.example.model.MainDestination
import com.example.model.TelemetryParam
import com.example.model.TerminalEntry
import com.example.model.VehicleCategory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

data class DiagnosticUiState(
    val currentTab: MainDestination = MainDestination.CONNECT,
    val selectedCategory: VehicleCategory = VehicleCategory.CAR,
    val selectedEcu: EcuProfile = IranianEcuCatalog.findById("bosch_me17"),
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val dataMode: EcuDataMode = EcuDataMode.NONE,
    val statusMessage: String = "آماده اتصال به آداپتور ELM327",
    val activeProtocolLabel: String = "CAN 11-bit / 500 kbps",
    val connectedDevice: BluetoothDeviceUi? = null,
    val hasBluetoothPermission: Boolean = false,
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val pairedDevices: List<BluetoothDeviceUi> = emptyList(),
    val isPolling: Boolean = false,
    val isSniffing: Boolean = false,
    val isScanningDtc: Boolean = false,
    val isClearingDtc: Boolean = false,
    val liveValues: Map<TelemetryParam, Float> = emptyMap(),
    val chartSamples: List<LiveSamplePoint> = emptyList(),
    val selectedChartParams: Set<TelemetryParam> = setOf(
        TelemetryParam.RPM,
        TelemetryParam.COOLANT,
        TelemetryParam.THROTTLE,
    ),
    val chartWindowSeconds: Int = 60,
    val chartStackedMode: Boolean = true,
    val dtcList: List<DtcInfo> = emptyList(),
    val selectedDtcBucket: DtcBucket = DtcBucket.STORED,
    val lastDtcScanTime: String? = null,
    val terminalLogs: List<TerminalEntry> = emptyList(),
    val lastKwpCommand: String = "",
    val lastKwpFrameHex: String = "",
    val kwpFrameCount: Int = 0,
    val kwpLastUpdatedTime: String? = null,
    val kwpBytes: List<Int> = emptyList(),
    val kwpPrevBytes: List<Int> = emptyList(),
    val kwpBaselineBytes: List<Int> = emptyList(),
    val kwp2102Bytes: List<Int> = emptyList(),
    val kwpChangedIndices: Set<Int> = emptySet(),
    val ecuIdText: String = "",
    val ssatTargetIdleRpm: Int? = null,
    val ssatEngineRunning: Boolean? = null,
    val snackbarMessage: String? = null,
)

class DiagnosticViewModel(application: Application) : AndroidViewModel(application) {

    private val bluetoothManager = Elm327BluetoothManager(application.applicationContext)
    private val repository = DiagRepository(AppDatabase.getInstance(application.applicationContext).diagDao())

    private val _uiState = MutableStateFlow(DiagnosticUiState())
    val uiState: StateFlow<DiagnosticUiState> = _uiState.asStateFlow()

    val scanLogs: StateFlow<List<ScanLogEntity>> = repository.allLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    private var pollingJob: Job? = null
    private var terminalCounter = 1L
    private var simTick = 0
    private var supportedPidHexes: Set<String> = emptySet()
    private val pidFailCounts: MutableMap<TelemetryParam, Int> = mutableMapOf()
    private val unsupportedParams: MutableSet<TelemetryParam> = mutableSetOf()
    private var isActiveKwpMode: Boolean = false
    private var activeKwpReadCommands: List<String> = emptyList()
    private var activeHeader: String? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        refreshBluetoothState()
        addTerminalLog(false, "دیاگ ایرانی آماده است. آداپتور ELM327 را انتخاب کنید یا برای بررسی محیط، حالت نمایشی را فعال نمایید.")
    }

    fun navigateTo(destination: MainDestination) {
        _uiState.update { it.copy(currentTab = destination) }
    }

    fun openParamInChart(param: TelemetryParam) {
        _uiState.update { state ->
            val updated = if (state.selectedChartParams.contains(param)) {
                state.selectedChartParams
            } else {
                val list = state.selectedChartParams.toMutableList()
                if (list.size >= 4) list.removeAt(0)
                list.add(param)
                list.toSet()
            }
            state.copy(
                selectedChartParams = updated,
                currentTab = MainDestination.CHARTS,
            )
        }
    }

    fun refreshBluetoothState() {
        val hasPerm = bluetoothManager.hasBluetoothPermissions()
        val available = bluetoothManager.isBluetoothAvailable()
        val enabled = if (available) bluetoothManager.isBluetoothEnabled() else false
        val paired = if (hasPerm && enabled) bluetoothManager.getPairedDevices() else emptyList()

        _uiState.update {
            it.copy(
                hasBluetoothPermission = hasPerm,
                isBluetoothAvailable = available,
                isBluetoothEnabled = enabled,
                pairedDevices = paired,
            )
        }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        refreshBluetoothState()
        if (!granted) {
            showMessage("برای مشاهده و اتصال به آداپتور ELM327، مجوز بلوتوث لازم است.")
        }
    }

    fun selectCategory(category: VehicleCategory) {
        val currentEcu = _uiState.value.selectedEcu
        val nextEcu = if (currentEcu.category == category) {
            currentEcu
        } else {
            if (category == VehicleCategory.CAR) {
                IranianEcuCatalog.findById("bosch_me17")
            } else {
                IranianEcuCatalog.findById("moto_delphi_mt05")
            }
        }
        val demoActive = _uiState.value.connectionStatus == ConnectionStatus.DEMO
        _uiState.update {
            it.copy(
                selectedCategory = category,
                selectedEcu = nextEcu,
                activeProtocolLabel = nextEcu.protocol.labelFa,
                dtcList = if (demoActive) PersianDtcDictionary.demoFaultsForCategory(category == VehicleCategory.MOTORCYCLE) else it.dtcList,
            )
        }
    }

    fun selectEcu(ecu: EcuProfile) {
        val demoActive = _uiState.value.connectionStatus == ConnectionStatus.DEMO
        val newCategory = if (ecu.id == "auto_obd") _uiState.value.selectedCategory else ecu.category
        _uiState.update {
            it.copy(
                selectedEcu = ecu,
                selectedCategory = newCategory,
                activeProtocolLabel = ecu.protocol.labelFa,
                dtcList = if (demoActive) PersianDtcDictionary.demoFaultsForCategory(newCategory == VehicleCategory.MOTORCYCLE) else it.dtcList,
                snackbarMessage = "ایسیو انتخاب شد: ${ecu.shortLabel} (${ecu.protocol.shortCode})",
            )
        }

        // If really connected (or adapter-only), re-probe with new ECU's protocols & headers
        val currStatus = _uiState.value.connectionStatus
        if (currStatus == ConnectionStatus.CONNECTED || currStatus == ConnectionStatus.ADAPTER_ONLY) {
            viewModelScope.launch {
                val wasPolling = _uiState.value.isPolling
                stopPolling()
                supportedPidHexes = emptySet()
                activeKwpReadCommands = emptyList()
                pidFailCounts.clear()
                unsupportedParams.clear()
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.INITIALIZING,
                        statusMessage = "جستجوی پروتکل مناسب برای ${ecu.shortLabel}...",
                        liveValues = emptyMap(),
                    )
                }
                val res = bluetoothManager.initializeAndProbeElm(
                    ecu = ecu,
                    onStatus = { statusText ->
                        _uiState.update { it.copy(statusMessage = statusText) }
                    },
                    onLog = { out, txt, err ->
                        addTerminalLog(out, txt, err)
                    },
                )
                res.onSuccess { init ->
                    supportedPidHexes = init.supportedPids
                    activeKwpReadCommands = init.workingKwpReadCommands
                    activeHeader = init.activeHeader
                    isActiveKwpMode = init.lockedProtocol == com.example.model.EcuProtocol.KWP_FAST ||
                        init.lockedProtocol == com.example.model.EcuProtocol.KWP_5BAUD ||
                        ecu.useKwpDtcFallback
                    val nextStatus = if (init.ecuResponded) ConnectionStatus.CONNECTED else ConnectionStatus.ADAPTER_ONLY
                    val msg = when {
                        init.dataMode == EcuDataMode.KWP_SESSION -> "متصل به ${ecu.shortLabel} (نشست KWP2000) — داده خام و خطاهای 1800FF00 فعال است"
                        init.ecuResponded -> "متصل به ${ecu.shortLabel} (${init.protocolLabel})"
                        init.isCloneV21 -> "پاسخ از ${ecu.shortLabel} دریافت نشد — آداپتور v2.1 شناسایی شد (پیشنهاد: ELM327 v1.5)"
                        else -> "آداپتور متصل است ولی ${ecu.shortLabel} داده‌ای ارسال نکرد"
                    }
                    val init2102 = if (init.dataMode == EcuDataMode.KWP_SESSION && init.lastRawHint.isNotBlank()) {
                        Elm327Parser.parse2102DataBytes(init.lastRawHint)
                    } else emptyList()
                    val initBytes = if (init.dataMode == EcuDataMode.KWP_SESSION && init.lastRawHint.isNotBlank() && init2102.isEmpty()) {
                        Elm327Parser.parseKwp2101PayloadBytes(init.lastRawHint)
                    } else emptyList()
                    val formattedFrame = if (initBytes.isNotEmpty()) {
                        initBytes.joinToString(" ") { "%02X".format(it) }
                    } else ""
                    val decodedInit = if (ecu.id == "ssat_ecu" || initBytes.size >= 63) {
                        Elm327Parser.decodeSsat2101Bytes(initBytes)
                    } else null
                    _uiState.update {
                        it.copy(
                            connectionStatus = nextStatus,
                            dataMode = init.dataMode,
                            activeProtocolLabel = init.protocolLabel,
                            statusMessage = msg,
                            liveValues = decodedInit?.values ?: emptyMap(),
                            lastKwpCommand = if (formattedFrame.isNotEmpty()) "2101" else if (init2102.isNotEmpty()) "2102" else "",
                            lastKwpFrameHex = formattedFrame,
                            kwpFrameCount = if (formattedFrame.isNotEmpty() || init2102.isNotEmpty()) 1 else 0,
                            kwpLastUpdatedTime = if (formattedFrame.isNotEmpty() || init2102.isNotEmpty()) nowTime() else null,
                            kwpBytes = initBytes,
                            kwpPrevBytes = emptyList(),
                            kwpBaselineBytes = emptyList(),
                            kwp2102Bytes = init2102,
                            kwpChangedIndices = emptySet(),
                            ecuIdText = init.ecuIdText,
                            ssatTargetIdleRpm = decodedInit?.targetIdleRpm,
                            ssatEngineRunning = decodedInit?.engineRunning,
                            snackbarMessage = if (init.ecuResponded) "ارتباط با ${ecu.shortLabel} برقرار شد" else msg,
                        )
                    }
                    if (wasPolling || init.ecuResponded) startPolling()
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            connectionStatus = ConnectionStatus.ERROR,
                            dataMode = EcuDataMode.NONE,
                            statusMessage = err.message ?: "خطا در تنظیم پروتکل",
                        )
                    }
                }
            }
        }
    }

    fun connectToDevice(device: BluetoothDeviceUi) {
        stopPolling()
        supportedPidHexes = emptySet()
        activeKwpReadCommands = emptyList()
        pidFailCounts.clear()
        unsupportedParams.clear()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.CONNECTING,
                    dataMode = EcuDataMode.NONE,
                    connectedDevice = device,
                    statusMessage = "در حال اتصال به ${device.name}...",
                    dtcList = emptyList(),
                    liveValues = emptyMap(),
                    chartSamples = emptyList(),
                )
            }
            addTerminalLog(true, "CONNECT ${device.address}")

            val connRes = bluetoothManager.connect(device.address)
            connRes.onFailure { err ->
                addTerminalLog(false, err.message ?: "اتصال ناموفق بود", true)
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.ERROR,
                        connectedDevice = null,
                        statusMessage = err.message ?: "خطا در اتصال بلوتوث",
                    )
                }
                return@launch
            }

            val targetEcu = _uiState.value.selectedEcu
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.INITIALIZING,
                    statusMessage = "راه‌اندازی آداپتور و جستجوی پروتکل ${targetEcu.shortLabel}...",
                )
            }

            val initRes = bluetoothManager.initializeAndProbeElm(
                ecu = targetEcu,
                onStatus = { statusText ->
                    _uiState.update { it.copy(statusMessage = statusText) }
                },
                onLog = { out, txt, err ->
                    addTerminalLog(out, txt, err)
                },
            )

            initRes.onSuccess { init ->
                supportedPidHexes = init.supportedPids
                activeKwpReadCommands = init.workingKwpReadCommands
                activeHeader = init.activeHeader
                isActiveKwpMode = init.lockedProtocol == com.example.model.EcuProtocol.KWP_FAST ||
                    init.lockedProtocol == com.example.model.EcuProtocol.KWP_5BAUD ||
                    targetEcu.useKwpDtcFallback
                val nextStatus = if (init.ecuResponded) ConnectionStatus.CONNECTED else ConnectionStatus.ADAPTER_ONLY
                val statusMsg = when {
                    init.dataMode == EcuDataMode.KWP_SESSION -> "متصل به ${targetEcu.shortLabel} (نشست KWP2000) — داده خام و خطاهای 1800FF00 فعال است"
                    init.ecuResponded -> "متصل به ${device.name} · ${targetEcu.shortLabel}"
                    init.isCloneV21 -> "پاسخی از ایسیو دریافت نشد — آداپتور شما v2.1 است؛ برای ${targetEcu.shortLabel} نسخه v1.5 لازم است."
                    else -> "آداپتور متصل شد اما هیچ داده‌ای از ایسیو دریافت نشد — روی «تست عمیق پروتکل» بزنید."
                }
                if (!init.ecuResponded) {
                    addTerminalLog(
                        false,
                        "راهنما: آداپتور متصل است ولی ایسیو پاسخ نداد. نسخه: ${init.elmVersion}. دکمه «تست عمیق» را بزنید تا تمام پروتکل‌های KWP/CAN بررسی شوند.",
                        true,
                    )
                }
                val init2102 = if (init.dataMode == EcuDataMode.KWP_SESSION && init.lastRawHint.isNotBlank()) {
                    Elm327Parser.parse2102DataBytes(init.lastRawHint)
                } else emptyList()
                val initBytes = if (init.dataMode == EcuDataMode.KWP_SESSION && init.lastRawHint.isNotBlank() && init2102.isEmpty()) {
                    Elm327Parser.parseKwp2101PayloadBytes(init.lastRawHint)
                } else emptyList()
                val formattedFrame = if (initBytes.isNotEmpty()) {
                    initBytes.joinToString(" ") { "%02X".format(it) }
                } else ""
                val decodedInit = if (targetEcu.id == "ssat_ecu" || initBytes.size >= 63) {
                    Elm327Parser.decodeSsat2101Bytes(initBytes)
                } else null
                _uiState.update {
                    it.copy(
                        connectionStatus = nextStatus,
                        dataMode = init.dataMode,
                        activeProtocolLabel = init.protocolLabel,
                        statusMessage = statusMsg,
                        liveValues = decodedInit?.values ?: emptyMap(),
                        lastKwpCommand = if (formattedFrame.isNotEmpty()) "2101" else if (init2102.isNotEmpty()) "2102" else "",
                        lastKwpFrameHex = formattedFrame,
                        kwpFrameCount = if (formattedFrame.isNotEmpty() || init2102.isNotEmpty()) 1 else 0,
                        kwpLastUpdatedTime = if (formattedFrame.isNotEmpty() || init2102.isNotEmpty()) nowTime() else null,
                        kwpBytes = initBytes,
                        kwpPrevBytes = emptyList(),
                        kwpBaselineBytes = emptyList(),
                        kwp2102Bytes = init2102,
                        kwpChangedIndices = emptySet(),
                        ecuIdText = init.ecuIdText,
                        ssatTargetIdleRpm = decodedInit?.targetIdleRpm,
                        ssatEngineRunning = decodedInit?.engineRunning,
                        snackbarMessage = if (init.ecuResponded) "ارتباط با ایسیو ${targetEcu.shortLabel} برقرار شد" else statusMsg,
                    )
                }
                if (init.ecuResponded) startPolling()
            }.onFailure { err ->
                bluetoothManager.disconnect()
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.ERROR,
                        dataMode = EcuDataMode.NONE,
                        connectedDevice = null,
                        statusMessage = err.message ?: "خطا در مقداردهی اولیه ELM327",
                    )
                }
            }
        }
    }

    fun runDeepDiagnosticSniffer() {
        val status = _uiState.value.connectionStatus
        if (status != ConnectionStatus.CONNECTED && status != ConnectionStatus.ADAPTER_ONLY) {
            showMessage("ابتدا به آداپتور بلوتوث ELM327 متصل شوید.")
            return
        }
        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update {
                it.copy(
                    isSniffing = true,
                    currentTab = MainDestination.TOOLS,
                    statusMessage = "در حال اسکن عمیق پروتکل‌ها و هدرهای ${_uiState.value.selectedEcu.shortLabel}...",
                )
            }
            val scanRes = bluetoothManager.runDeepDiagnosticSniffer(_uiState.value.selectedEcu) { out, txt, err ->
                addTerminalLog(out, txt, err)
            }
            val found = scanRes.foundProtocol != null
            if (found) {
                activeHeader = scanRes.foundHeader
                if (scanRes.workingKwpCommands.isNotEmpty()) {
                    activeKwpReadCommands = scanRes.workingKwpCommands
                }
                isActiveKwpMode = scanRes.foundDataMode == EcuDataMode.KWP_SESSION
            }
            val scan2102 = if (scanRes.lastRawFrame.isNotBlank() && scanRes.foundDataMode == EcuDataMode.KWP_SESSION) {
                Elm327Parser.parse2102DataBytes(scanRes.lastRawFrame)
            } else emptyList()
            val scanBytes = if (scanRes.lastRawFrame.isNotBlank() && scanRes.foundDataMode == EcuDataMode.KWP_SESSION && scan2102.isEmpty()) {
                Elm327Parser.parseKwp2101PayloadBytes(scanRes.lastRawFrame)
            } else emptyList()
            val formattedFrame = if (scanBytes.isNotEmpty()) {
                scanBytes.joinToString(" ") { "%02X".format(it) }
            } else _uiState.value.lastKwpFrameHex
            val nextLabel = if (found) {
                val protoCode = scanRes.foundProtocol?.shortCode.orEmpty()
                val hdrNote = scanRes.foundHeader?.let { " · HDR $it" }.orEmpty()
                "$protoCode$hdrNote"
            } else _uiState.value.activeProtocolLabel
            _uiState.update {
                it.copy(
                    isSniffing = false,
                    connectionStatus = if (found) ConnectionStatus.CONNECTED else it.connectionStatus,
                    dataMode = if (found) scanRes.foundDataMode else it.dataMode,
                    activeProtocolLabel = nextLabel,
                    lastKwpCommand = if (scanRes.workingKwpCommands.isNotEmpty()) scanRes.workingKwpCommands.first() else it.lastKwpCommand,
                    lastKwpFrameHex = formattedFrame,
                    kwpBytes = if (scanBytes.isNotEmpty()) scanBytes else it.kwpBytes,
                    kwp2102Bytes = if (scan2102.isNotEmpty()) scan2102 else it.kwp2102Bytes,
                    kwpFrameCount = if (scanRes.lastRawFrame.isNotBlank() && scanRes.foundDataMode == EcuDataMode.KWP_SESSION) it.kwpFrameCount + 1 else it.kwpFrameCount,
                    kwpLastUpdatedTime = if (scanRes.lastRawFrame.isNotBlank() && scanRes.foundDataMode == EcuDataMode.KWP_SESSION) nowTime() else it.kwpLastUpdatedTime,
                    statusMessage = if (found) "قفل‌شده روی $nextLabel" else "اسکن عمیق کامل شد",
                    snackbarMessage = if (found) "پروتکل فعال روی $nextLabel قفل شد." else "اسکن عمیق به پایان رسید؛ نتیجه در ترمینال ثبت شد.",
                )
            }
            if (wasPolling || found) startPolling()
        }
    }

    fun runSsatFrameInspector() {
        val status = _uiState.value.connectionStatus
        if (status != ConnectionStatus.CONNECTED && status != ConnectionStatus.ADAPTER_ONLY) {
            showMessage("ابتدا به آداپتور بلوتوث ELM327 متصل شوید.")
            return
        }
        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update {
                it.copy(
                    isSniffing = true,
                    currentTab = MainDestination.TOOLS,
                    statusMessage = "در حال ثبت فریم خام KWP2000 با هدر (ATH1)...",
                )
            }
            val (raw2101, parsedId) = bluetoothManager.runSsatFrameInspector(
                ecu = _uiState.value.selectedEcu,
                activeHeader = activeHeader,
            ) { out, txt, err ->
                addTerminalLog(out, txt, err)
            }
            val capturedBytes = if (raw2101.isNotBlank()) {
                Elm327Parser.parseKwp2101PayloadBytes(raw2101)
            } else emptyList()
            if (capturedBytes.isNotEmpty()) {
                activeKwpReadCommands = (listOf("2101") + activeKwpReadCommands).distinct()
            }
            val capturedDecoded = if (_uiState.value.selectedEcu.id == "ssat_ecu" || capturedBytes.size >= 63) {
                Elm327Parser.decodeSsat2101Bytes(capturedBytes)
            } else null
            _uiState.update { state ->
                val pretty = if (capturedBytes.isNotEmpty()) {
                    capturedBytes.joinToString(" ") { "%02X".format(it) }
                } else state.lastKwpFrameHex
                val mergedValues = if (capturedDecoded != null) {
                    state.liveValues + capturedDecoded.values
                } else state.liveValues
                state.copy(
                    isSniffing = false,
                    connectionStatus = if (capturedBytes.isNotEmpty()) ConnectionStatus.CONNECTED else state.connectionStatus,
                    dataMode = if (capturedBytes.isNotEmpty()) EcuDataMode.KWP_SESSION else state.dataMode,
                    liveValues = mergedValues,
                    lastKwpCommand = if (capturedBytes.isNotEmpty()) "2101" else state.lastKwpCommand,
                    lastKwpFrameHex = pretty,
                    kwpPrevBytes = if (capturedBytes.isNotEmpty()) state.kwpBytes else state.kwpPrevBytes,
                    kwpBytes = if (capturedBytes.isNotEmpty()) capturedBytes else state.kwpBytes,
                    kwpFrameCount = if (capturedBytes.isNotEmpty()) state.kwpFrameCount + 1 else state.kwpFrameCount,
                    kwpLastUpdatedTime = if (capturedBytes.isNotEmpty()) nowTime() else state.kwpLastUpdatedTime,
                    ecuIdText = parsedId.ifEmpty { state.ecuIdText },
                    ssatTargetIdleRpm = capturedDecoded?.targetIdleRpm ?: state.ssatTargetIdleRpm,
                    ssatEngineRunning = capturedDecoded?.engineRunning ?: state.ssatEngineRunning,
                    statusMessage = if (capturedBytes.isNotEmpty()) "فریم خام 2101 (${capturedBytes.size} بایت) دریافت شد و ATH1 فعال ماند" else "ثبت فریم خام کامل شد",
                    snackbarMessage = "گزارش ATH1 ثبت شد و برای پایداری داده زنده فعال ماند.",
                )
            }
            if (wasPolling || capturedBytes.isNotEmpty()) startPolling()
        }
    }

    fun toggleDemoMode() {
        val current = _uiState.value.connectionStatus
        if (current == ConnectionStatus.DEMO) {
            disconnect()
        } else {
            viewModelScope.launch {
                stopPolling()
                bluetoothManager.disconnect()
                simTick = 0
                activeKwpReadCommands = emptyList()
                activeHeader = null
                val isMoto = _uiState.value.selectedCategory == VehicleCategory.MOTORCYCLE
                val demoDtcs = PersianDtcDictionary.demoFaultsForCategory(isMoto)
                addTerminalLog(false, "[حالت نمایشی] داده‌های شبیه‌سازی‌شده برای بررسی رابط و نمودارها فعال شد.")
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.DEMO,
                        dataMode = EcuDataMode.NONE,
                        connectedDevice = null,
                        statusMessage = "حالت نمایشی فعال است (داده شبیه‌سازی‌شده)",
                        activeProtocolLabel = it.selectedEcu.protocol.labelFa,
                        dtcList = demoDtcs,
                        lastDtcScanTime = nowTime(),
                        chartSamples = emptyList(),
                        lastKwpCommand = "",
                        lastKwpFrameHex = "",
                        kwpFrameCount = 0,
                        kwpLastUpdatedTime = null,
                        kwpBytes = emptyList(),
                        kwpPrevBytes = emptyList(),
                        kwpBaselineBytes = emptyList(),
                        kwp2102Bytes = emptyList(),
                        kwpChangedIndices = emptySet(),
                        ecuIdText = "",
                        ssatTargetIdleRpm = null,
                        ssatEngineRunning = null,
                        snackbarMessage = "حالت نمایشی فعال شد — داده واقعی از خودرو نیست",
                    )
                }
                startPolling()
            }
        }
    }

    fun disconnect() {
        stopPolling()
        activeKwpReadCommands = emptyList()
        activeHeader = null
        viewModelScope.launch {
            bluetoothManager.disconnect()
            addTerminalLog(false, "اتصال قطع شد.")
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    dataMode = EcuDataMode.NONE,
                    connectedDevice = null,
                    isPolling = false,
                    lastKwpCommand = "",
                    lastKwpFrameHex = "",
                    kwpFrameCount = 0,
                    kwpLastUpdatedTime = null,
                    kwpBytes = emptyList(),
                    kwpPrevBytes = emptyList(),
                    kwpBaselineBytes = emptyList(),
                    kwp2102Bytes = emptyList(),
                    kwpChangedIndices = emptySet(),
                    ecuIdText = "",
                    ssatTargetIdleRpm = null,
                    ssatEngineRunning = null,
                    statusMessage = "اتصال قطع شد",
                )
            }
        }
    }

    fun captureKwpBaseline() {
        val current = _uiState.value.kwpBytes
        if (current.isEmpty()) {
            showMessage("هنوز فریمی از 2101 دریافت نشده است.")
            return
        }
        _uiState.update {
            it.copy(
                kwpBaselineBytes = current,
                kwpChangedIndices = emptySet(),
                snackbarMessage = "مرجع مقایسه (${current.size} بایت) ثبت شد؛ حالا گاز دهید تا بایت‌های متغیر مشخص شوند.",
            )
        }
    }

    fun clearKwpBaseline() {
        _uiState.update {
            it.copy(
                kwpBaselineBytes = emptyList(),
                kwpChangedIndices = emptySet(),
                snackbarMessage = "مرجع مقایسه پاک شد.",
            )
        }
    }

    fun buildKwpByteReport(): String {
        val s = _uiState.value
        val sb = StringBuilder()
        sb.appendLine("ECU: ${s.selectedEcu.shortLabel} | ID: ${s.ecuIdText.ifEmpty { "--" }} | ATRV: ${s.liveValues[TelemetryParam.VOLTAGE] ?: "--"}V")
        val decoded = if (s.selectedEcu.id == "ssat_ecu" || s.kwpBytes.size >= 63) {
            Elm327Parser.decodeSsat2101Bytes(s.kwpBytes)
        } else null
        if (decoded != null) {
            val rpm = decoded.values[TelemetryParam.RPM]?.toInt() ?: 0
            val idle = decoded.targetIdleRpm ?: 0
            val ect = decoded.values[TelemetryParam.COOLANT]?.toInt() ?: 0
            val iat = decoded.values[TelemetryParam.INTAKE_TEMP]?.toInt() ?: 0
            val tps = decoded.values[TelemetryParam.THROTTLE]?.toInt() ?: 0
            val load = decoded.values[TelemetryParam.LOAD]?.toInt() ?: 0
            val map = decoded.values[TelemetryParam.MAP]?.toInt()
            sb.appendLine("DECODED: RPM=$rpm (idle=$idle) | ECT=${ect}C | IAT=${iat}C | TPS=${tps}% | LOAD=${load}% | MAP=${map ?: "--"}kPa")
        }
        if (s.kwp2102Bytes.isNotEmpty()) {
            sb.appendLine("2102: " + s.kwp2102Bytes.joinToString(" ") { "%02X".format(it) })
        }
        sb.appendLine("2101 (${s.kwpBytes.size}B): " + s.kwpBytes.joinToString(" ") { "%02X".format(it) })
        if (s.kwpBaselineBytes.isNotEmpty()) {
            val diffs = s.kwpBytes.indices.mapNotNull { i ->
                val base = s.kwpBaselineBytes.getOrNull(i)
                val curr = s.kwpBytes[i]
                if (base != null && base != curr) {
                    "B%02d:%02X->%02X".format(i, base, curr)
                } else null
            }
            sb.appendLine("DIFF: " + if (diffs.isEmpty()) "بدون تغییر" else diffs.joinToString(", "))
        }
        return sb.toString().trim()
    }

    fun togglePolling() {
        if (_uiState.value.isPolling) {
            stopPolling()
        } else {
            val status = _uiState.value.connectionStatus
            if (status == ConnectionStatus.CONNECTED || status == ConnectionStatus.DEMO) {
                startPolling()
            } else {
                showMessage("ابتدا به آداپتور ELM327 متصل شوید یا حالت نمایشی را فعال کنید.")
            }
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        _uiState.update { it.copy(isPolling = true) }
        pollingJob = viewModelScope.launch {
            val status = _uiState.value.connectionStatus
            if (status == ConnectionStatus.DEMO) {
                while (isActive && _uiState.value.connectionStatus == ConnectionStatus.DEMO) {
                    emitSimulatedSample()
                    delay(420L)
                }
            } else if (status == ConnectionStatus.CONNECTED) {
                val allParams = TelemetryParam.entries
                var cycle = 0
                while (isActive && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
                    val currentValues = _uiState.value.liveValues.toMutableMap()

                    // KWP2000 session polling (SSAT / Sagem / Valeo): read 2101/2102 live frames + ATRV voltage
                    // Auto-reopen session with 1081 if the ECU drops out after consecutive errors.
                    if (_uiState.value.dataMode == EcuDataMode.KWP_SESSION) {
                        val kwpCmds = activeKwpReadCommands.ifEmpty { listOf("2101") }
                        var consecutiveFail = 0
                        var gotLiveFrame = false
                        for (kCmd in kwpCmds) {
                            if (!isActive) break
                            bluetoothManager.sendRawCommand(kCmd, timeoutMs = 2000L).onSuccess { raw ->
                                val cleaned = Elm327Parser.cleanResponse(raw)
                                if (Elm327Parser.isValidKwpDataResponse(cleaned)) {
                                    gotLiveFrame = true
                                    val nextCount = _uiState.value.kwpFrameCount + 1
                                    if (kCmd == "2102") {
                                        val b2102 = Elm327Parser.parse2102DataBytes(cleaned)
                                        _uiState.update {
                                            it.copy(
                                                kwp2102Bytes = if (b2102.isNotEmpty()) b2102 else it.kwp2102Bytes,
                                                kwpFrameCount = nextCount,
                                                kwpLastUpdatedTime = nowTime(),
                                            )
                                        }
                                        if (cycle == 0 || cycle % 10 == 0) {
                                            addTerminalLog(false, "[2102 #$nextCount] ${Elm327Parser.formatHexBytes(cleaned)}")
                                        }
                                    } else {
                                        val newBytes = Elm327Parser.parseKwp2101PayloadBytes(cleaned)
                                        val pretty = if (newBytes.isNotEmpty()) {
                                            newBytes.joinToString(" ") { "%02X".format(it) }
                                        } else Elm327Parser.formatHexBytes(cleaned)
                                        val decoded = if (_uiState.value.selectedEcu.id == "ssat_ecu" || newBytes.size >= 63) {
                                            Elm327Parser.decodeSsat2101Bytes(newBytes)
                                        } else null
                                        if (decoded != null) {
                                            currentValues.putAll(decoded.values)
                                        }
                                        _uiState.update { state ->
                                            val ref = state.kwpBaselineBytes.ifEmpty { state.kwpBytes }
                                            val changed = buildSet {
                                                for (i in newBytes.indices) {
                                                    val old = ref.getOrNull(i)
                                                    if (old != null && old != newBytes[i]) add(i)
                                                }
                                            }
                                            state.copy(
                                                lastKwpCommand = kCmd,
                                                lastKwpFrameHex = pretty,
                                                kwpPrevBytes = state.kwpBytes,
                                                kwpBytes = newBytes,
                                                kwpChangedIndices = changed,
                                                kwpFrameCount = nextCount,
                                                kwpLastUpdatedTime = nowTime(),
                                                ssatTargetIdleRpm = decoded?.targetIdleRpm ?: state.ssatTargetIdleRpm,
                                                ssatEngineRunning = decoded?.engineRunning ?: state.ssatEngineRunning,
                                            )
                                        }
                                        if (cycle == 0 || cycle % 10 == 0) {
                                            addTerminalLog(false, "[$kCmd #$nextCount] $pretty")
                                        }
                                    }
                                } else {
                                    consecutiveFail++
                                    if (cycle == 0 || consecutiveFail >= 2) {
                                        addTerminalLog(false, "$kCmd -> ${cleaned.ifEmpty { "NO DATA" }}", true)
                                    }
                                }
                            }
                        }
                        if (!gotLiveFrame && (cycle % 2 == 1 || consecutiveFail >= 1)) {
                            bluetoothManager.sendRawCommand("1081", timeoutMs = 2000L).onSuccess { raw ->
                                val cleaned = Elm327Parser.cleanResponse(raw)
                                if (Elm327Parser.isValidKwpSessionResponse(cleaned)) {
                                    addTerminalLog(false, "نشست KWP2000 بازیابی شد (1081 -> $cleaned)")
                                }
                            }
                            delay(120L)
                        } else if (cycle % 3 == 0) {
                            bluetoothManager.sendRawCommand("3E", timeoutMs = 1200L)
                        }
                        // Also keep battery voltage updated from ELM327 hardware
                        bluetoothManager.sendRawCommand("ATRV", timeoutMs = 1200L).onSuccess { raw ->
                            Elm327Parser.parseVoltage(raw)?.let { v ->
                                currentValues[TelemetryParam.VOLTAGE] = v
                            }
                        }
                        appendTelemetrySample(currentValues)
                        cycle++
                        delay(900L)
                        continue
                    }

                    val candidateBatch = if (cycle % 3 == 0) {
                        allParams
                    } else {
                        listOf(
                            TelemetryParam.RPM,
                            TelemetryParam.SPEED,
                            TelemetryParam.COOLANT,
                            TelemetryParam.THROTTLE,
                            TelemetryParam.MAP,
                            TelemetryParam.O2_B1S1,
                            TelemetryParam.VOLTAGE,
                        )
                    }

                    // Filter out unsupported PIDs so slow Iranian KWP ECUs (SSAT/Sagem/Delphi) stay responsive
                    val batch = candidateBatch.filter { param ->
                        if (param == TelemetryParam.VOLTAGE) return@filter true
                        if (param in unsupportedParams) return@filter false
                        val pidHex = param.pidCommand.removePrefix("01").uppercase()
                        if (supportedPidHexes.isNotEmpty() && pidHex in "01".."20" && pidHex !in supportedPidHexes) {
                            return@filter false
                        }
                        true
                    }

                    for (param in batch) {
                        if (!isActive) break
                        val res = bluetoothManager.sendRawCommand(param.pidCommand, timeoutMs = 1600L)
                        res.onSuccess { raw ->
                            val parsed = Elm327Parser.parsePidValue(param, raw)
                            if (parsed != null) {
                                currentValues[param] = parsed
                                pidFailCounts[param] = 0
                            } else {
                                val fails = (pidFailCounts[param] ?: 0) + 1
                                pidFailCounts[param] = fails
                                if (param != TelemetryParam.VOLTAGE && (fails == 1 || Elm327Parser.isNegativeResponse(raw))) {
                                    val cleaned = Elm327Parser.cleanResponse(raw).ifEmpty { "NO DATA" }
                                    val neg = Elm327Parser.parseNegativeResponse(raw)
                                    addTerminalLog(
                                        false,
                                        "${param.pidCommand}: ${neg?.messageFa ?: cleaned}",
                                        true,
                                    )
                                }
                                if (param != TelemetryParam.VOLTAGE && fails >= 3 && (Elm327Parser.isNegativeResponse(raw) || Elm327Parser.isErrorResponse(raw))) {
                                    unsupportedParams.add(param)
                                }
                            }
                        }.onFailure { err ->
                            addTerminalLog(false, err.message ?: "قطع ارتباط", true)
                            _uiState.update {
                                it.copy(
                                    connectionStatus = ConnectionStatus.ERROR,
                                    dataMode = EcuDataMode.NONE,
                                    isPolling = false,
                                    statusMessage = err.message ?: "قطع ارتباط با آداپتور",
                                )
                            }
                            return@launch
                        }
                    }
                    appendTelemetrySample(currentValues)
                    cycle++
                    delay(120L)
                }
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _uiState.update { it.copy(isPolling = false) }
    }

    private fun emitSimulatedSample() {
        simTick++
        val isMoto = _uiState.value.selectedCategory == VehicleCategory.MOTORCYCLE
        val t = simTick * 0.22
        val throttleWave = ((sin(t * 0.65) + 1.0) / 2.0).toFloat()
        val burst = ((sin(t * 1.3 + 0.5) + 1.0) / 2.0).toFloat()

        val rpm = if (isMoto) {
            (1350f + throttleWave * 4200f + burst * 900f + Random.nextFloat() * 140f).coerceIn(1100f, 6950f)
        } else {
            (840f + throttleWave * 2900f + burst * 650f + Random.nextFloat() * 90f).coerceIn(780f, 6200f)
        }
        val speed = if (isMoto) {
            ((rpm - 1300f) * 0.018f).coerceIn(0f, 128f)
        } else {
            ((rpm - 800f) * 0.029f).coerceIn(0f, 145f)
        }
        val coolantBase = if (isMoto) 84f else 89f
        val coolant = (coolantBase + sin(t * 0.14).toFloat() * 7.5f + Random.nextFloat() * 0.8f).coerceIn(65f, 107f)
        val throttle = (if (isMoto) 3f else 11f) + throttleWave * 54f + Random.nextFloat() * 2f
        val map = (28f + throttleWave * 58f + Random.nextFloat() * 3f).coerceIn(22f, 102f)
        val intake = (32f + sin(t * 0.09).toFloat() * 5f + throttleWave * 6f).coerceIn(20f, 62f)
        val load = (18f + throttleWave * 62f + Random.nextFloat() * 3f).coerceIn(12f, 95f)
        val timing = (10f + throttleWave * 24f + Random.nextFloat() * 1.5f).coerceIn(4f, 40f)
        val stft = (sin(t * 0.9).toFloat() * 6.5f + Random.nextFloat() * 1.4f - 0.7f).coerceIn(-18f, 18f)
        val ltft = (2.4f + sin(t * 0.05).toFloat() * 1.8f).coerceIn(-12f, 12f)
        val o2 = ((sin(t * 2.2 * PI * 0.45) + 1.0) / 2.0).toFloat() * 0.78f + 0.09f
        val voltage = (if (isMoto) 13.7f else 14.1f) + sin(t * 0.35).toFloat() * 0.25f

        val mapValues = mapOf(
            TelemetryParam.RPM to rpm,
            TelemetryParam.SPEED to speed,
            TelemetryParam.COOLANT to coolant,
            TelemetryParam.THROTTLE to throttle,
            TelemetryParam.MAP to map,
            TelemetryParam.INTAKE_TEMP to intake,
            TelemetryParam.LOAD to load,
            TelemetryParam.TIMING to timing,
            TelemetryParam.STFT to stft,
            TelemetryParam.LTFT to ltft,
            TelemetryParam.O2_B1S1 to o2,
            TelemetryParam.VOLTAGE to voltage,
        )
        appendTelemetrySample(mapValues)
    }

    private fun appendTelemetrySample(values: Map<TelemetryParam, Float>) {
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val maxSamples = 320
            val updatedSamples = (state.chartSamples + LiveSamplePoint(now, values)).takeLast(maxSamples)
            state.copy(
                liveValues = values,
                chartSamples = updatedSamples,
            )
        }
    }

    fun toggleChartParam(param: TelemetryParam) {
        _uiState.update { state ->
            val current = state.selectedChartParams
            val updated = when {
                current.contains(param) && current.size > 1 -> current - param
                current.contains(param) -> current
                current.size >= 4 -> current.drop(1).toSet() + param
                else -> current + param
            }
            state.copy(selectedChartParams = updated)
        }
    }

    fun setChartWindowSeconds(seconds: Int) {
        _uiState.update { it.copy(chartWindowSeconds = seconds) }
    }

    fun toggleChartStackedMode() {
        _uiState.update { it.copy(chartStackedMode = !it.chartStackedMode) }
    }

    fun clearChartBuffer() {
        _uiState.update { it.copy(chartSamples = emptyList()) }
    }

    fun selectDtcBucket(bucket: DtcBucket) {
        _uiState.update { it.copy(selectedDtcBucket = bucket) }
    }

    fun scanDtcCodes() {
        val status = _uiState.value.connectionStatus
        if (status == ConnectionStatus.DEMO) {
            viewModelScope.launch {
                _uiState.update { it.copy(isScanningDtc = true) }
                delay(700L)
                val isMoto = _uiState.value.selectedCategory == VehicleCategory.MOTORCYCLE
                val demoFaults = PersianDtcDictionary.demoFaultsForCategory(isMoto)
                addTerminalLog(true, "03 / 07 / 0A [نمایشی]")
                addTerminalLog(false, "کدهای نمایشی خوانده شد: ${demoFaults.joinToString { it.code }}")
                _uiState.update {
                    it.copy(
                        isScanningDtc = false,
                        dtcList = demoFaults,
                        lastDtcScanTime = nowTime(),
                        snackbarMessage = "${demoFaults.size} کد خطای نمایشی شناسایی شد",
                    )
                }
            }
            return
        }

        if (status != ConnectionStatus.CONNECTED && status != ConnectionStatus.ADAPTER_ONLY) {
            showMessage("ابتدا به آداپتور ELM327 متصل شوید.")
            return
        }

        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update { it.copy(isScanningDtc = true) }

            val collected = mutableListOf<DtcInfo>()
            val preferKwpFirst = _uiState.value.dataMode == EcuDataMode.KWP_SESSION ||
                _uiState.value.selectedEcu.id == "ssat_ecu"

            suspend fun queryKwp18(): Boolean {
                addTerminalLog(true, "1800FF00")
                var responded = false
                bluetoothManager.sendRawCommand("1800FF00", timeoutMs = 2800L).onSuccess { raw ->
                    val cleaned = Elm327Parser.cleanResponse(raw)
                    val neg = Elm327Parser.parseNegativeResponse(cleaned)
                    val isErr = Elm327Parser.isErrorResponse(cleaned) || neg != null
                    addTerminalLog(false, neg?.let { "$cleaned (${it.messageFa})" } ?: cleaned.ifEmpty { "NO DATA" }, isErr)
                    if (!isErr && cleaned.isNotEmpty()) {
                        responded = true
                        Elm327Parser.parseDtcCodes(cleaned, "58").forEach { code ->
                            collected.add(PersianDtcDictionary.lookup(code, DtcBucket.STORED))
                        }
                    }
                }.onFailure { err ->
                    addTerminalLog(false, err.message ?: "خطا در اسکن KWP", true)
                }
                return responded
            }

            if (preferKwpFirst) {
                var ok = queryKwp18()
                if (!ok) {
                    addTerminalLog(true, "1081")
                    bluetoothManager.sendRawCommand("1081", timeoutMs = 1800L)
                    ok = queryKwp18()
                }
            }

            if (!preferKwpFirst || collected.isEmpty()) {
                val modeList = listOf(
                    Triple(DtcBucket.STORED, "03", "43"),
                    Triple(DtcBucket.PENDING, "07", "47"),
                    Triple(DtcBucket.PERMANENT, "0A", "4A"),
                )
                for ((bucket, cmd, header) in modeList) {
                    addTerminalLog(true, cmd)
                    val res = bluetoothManager.sendRawCommand(cmd, timeoutMs = 2800L)
                    res.onSuccess { raw ->
                        val cleaned = Elm327Parser.cleanResponse(raw)
                        val neg = Elm327Parser.parseNegativeResponse(cleaned)
                        addTerminalLog(false, neg?.let { "$cleaned (${it.messageFa})" } ?: cleaned.ifEmpty { "NO DATA" }, neg != null)
                        val codes = Elm327Parser.parseDtcCodes(cleaned, header)
                        codes.forEach { code ->
                            if (collected.none { it.code == code && it.bucket == bucket }) {
                                collected.add(PersianDtcDictionary.lookup(code, bucket))
                            }
                        }
                    }.onFailure { err ->
                        addTerminalLog(false, err.message ?: "خطا در اسکن", true)
                    }
                }
            }

            // KWP2000 fallback (18 00 FF 00 -> 58) for non-SSAT KWP ECUs (Sagem/Valeo/Delphi MT05)
            if (!preferKwpFirst && collected.isEmpty() && (isActiveKwpMode || _uiState.value.selectedEcu.useKwpDtcFallback)) {
                queryKwp18()
            }

            _uiState.update {
                it.copy(
                    isScanningDtc = false,
                    dtcList = collected,
                    lastDtcScanTime = nowTime(),
                    snackbarMessage = if (collected.isEmpty()) "هیچ کد خطایی ثبت نشده است" else "${collected.size} کد خطا خوانده شد",
                )
            }
            if (wasPolling) startPolling()
        }
    }

    fun clearDtcCodes() {
        val status = _uiState.value.connectionStatus
        if (status == ConnectionStatus.DEMO) {
            viewModelScope.launch {
                _uiState.update { it.copy(isClearingDtc = true) }
                delay(600L)
                addTerminalLog(true, "04 [نمایشی]")
                addTerminalLog(false, "44 OK — خطاهای نمایشی پاک شدند")
                _uiState.update {
                    it.copy(
                        isClearingDtc = false,
                        dtcList = emptyList(),
                        lastDtcScanTime = nowTime(),
                        snackbarMessage = "خطاهای نمایشی و چراغ چک پاک شدند",
                    )
                }
            }
            return
        }

        if (status != ConnectionStatus.CONNECTED && status != ConnectionStatus.ADAPTER_ONLY) {
            showMessage("ابتدا به آداپتور ELM327 متصل شوید.")
            return
        }

        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update { it.copy(isClearingDtc = true) }
            var cleared = false
            var feedback = "ارسال فرمان پاک کردن خطا ناموفق بود"
            val preferKwpFirst = _uiState.value.dataMode == EcuDataMode.KWP_SESSION ||
                _uiState.value.selectedEcu.id == "ssat_ecu"

            suspend fun tryKwpClear(): Boolean {
                addTerminalLog(true, "14FF00")
                var ok = false
                bluetoothManager.sendRawCommand("14FF00", timeoutMs = 2800L).onSuccess { kwpRaw ->
                    val kwpClean = Elm327Parser.cleanResponse(kwpRaw)
                    val kwpNeg = Elm327Parser.parseNegativeResponse(kwpClean)
                    addTerminalLog(false, kwpNeg?.let { "$kwpClean (${it.messageFa})" } ?: kwpClean.ifEmpty { "NO DATA" }, kwpNeg != null)
                    if (Elm327Parser.isValidKwpClearResponse(kwpClean)) {
                        ok = true
                        feedback = "خطاها با دستور KWP2000 (14FF00) پاک شدند."
                    } else if (kwpNeg != null) {
                        feedback = kwpNeg.messageFa
                    } else {
                        feedback = "ایسیو پاسخ تایید پاک کردن خطا (54) را ارسال نکرد."
                    }
                }
                return ok
            }

            if (preferKwpFirst) {
                cleared = tryKwpClear()
            }

            if (!cleared) {
                addTerminalLog(true, "04")
                val res = bluetoothManager.sendRawCommand("04", timeoutMs = 3200L)
                res.onSuccess { raw ->
                    val cleaned = Elm327Parser.cleanResponse(raw)
                    val hex = Elm327Parser.extractHexStream(cleaned, echoedCommand = "04")
                    val neg = Elm327Parser.parseNegativeResponse(cleaned)
                    addTerminalLog(false, neg?.let { "$cleaned (${it.messageFa})" } ?: cleaned.ifEmpty { "NO DATA" }, neg != null || Elm327Parser.isErrorResponse(cleaned))
                    when {
                        hex.contains("44") -> {
                            cleared = true
                            feedback = "خطاها و چراغ چک با موفقیت پاک شدند."
                        }
                        neg != null -> {
                            feedback = neg.messageFa
                        }
                        !preferKwpFirst && (isActiveKwpMode || _uiState.value.selectedEcu.useKwpDtcFallback) -> {
                            cleared = tryKwpClear()
                        }
                        else -> {
                            feedback = "ایسیو پاسخ تایید (44/54) را ارسال نکرد؛ مطمئن شوید موتور خاموش و سوئیچ باز است."
                        }
                    }
                }.onFailure { err ->
                    addTerminalLog(false, err.message ?: "خطا در پاک کردن کدها", true)
                    feedback = err.message ?: "ارسال فرمان 04 ناموفق بود"
                }
            }

            _uiState.update {
                it.copy(
                    isClearingDtc = false,
                    dtcList = if (cleared) emptyList() else it.dtcList,
                    lastDtcScanTime = nowTime(),
                    snackbarMessage = feedback,
                )
            }
            if (wasPolling) startPolling()
        }
    }

    fun sendCustomTerminalCommand(command: String) {
        val trimmed = command.trim().uppercase()
        if (trimmed.isEmpty()) return

        val status = _uiState.value.connectionStatus
        if (status == ConnectionStatus.DEMO) {
            addTerminalLog(true, trimmed)
            val reply = when (trimmed) {
                "ATZ" -> "ELM327 v1.5 [DEMO]"
                "ATI" -> "ELM327 v1.5 (Simulated)"
                "ATRV" -> String.format(Locale.US, "%.1fV", _uiState.value.liveValues[TelemetryParam.VOLTAGE] ?: 12.6f)
                "ATDP" -> _uiState.value.activeProtocolLabel
                "0100" -> "41 00 BE 3E B8 11"
                "03" -> if (_uiState.value.dtcList.isEmpty()) "43 00" else "43 " + _uiState.value.dtcList.joinToString(" ") { it.code }
                "04" -> "44"
                else -> "پاسخ نمایشی برای $trimmed (در اتصال واقعی ارسال می‌شود)"
            }
            addTerminalLog(false, reply)
            return
        }

        if (status != ConnectionStatus.CONNECTED && status != ConnectionStatus.ADAPTER_ONLY) {
            addTerminalLog(true, trimmed)
            addTerminalLog(false, "ابتدا به آداپتور بلوتوث ELM327 متصل شوید.", true)
            return
        }

        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            if (wasPolling) stopPolling()
            addTerminalLog(true, trimmed)
            val res = bluetoothManager.sendRawCommand(trimmed, timeoutMs = 2800L)
            res.onSuccess { raw ->
                val cleaned = Elm327Parser.cleanResponse(raw)
                addTerminalLog(false, cleaned.ifEmpty { "NO DATA" }, Elm327Parser.isErrorResponse(cleaned))
            }.onFailure { err ->
                addTerminalLog(false, err.message ?: "خطا در ارسال", true)
            }
            if (wasPolling) startPolling()
        }
    }

    fun clearTerminalLogs() {
        _uiState.update { it.copy(terminalLogs = emptyList()) }
    }

    fun saveScanSnapshot(note: String = "") {
        val state = _uiState.value
        val log = ScanLogEntity(
            vehicleCategory = state.selectedCategory.titleFa,
            ecuName = state.selectedEcu.name,
            protocolCode = state.selectedEcu.protocol.shortCode,
            isDemoMode = state.connectionStatus == ConnectionStatus.DEMO,
            dtcCount = state.dtcList.size,
            dtcCodesSummary = if (state.dtcList.isEmpty()) "بدون خطا" else state.dtcList.joinToString("، ") { it.code },
            rpmSnapshot = state.liveValues[TelemetryParam.RPM]?.toInt() ?: 0,
            coolantTempC = state.liveValues[TelemetryParam.COOLANT]?.toInt() ?: 0,
            batteryVoltage = state.liveValues[TelemetryParam.VOLTAGE] ?: 0f,
            note = note.trim(),
        )
        viewModelScope.launch {
            repository.saveLog(log)
            showMessage("گزارش عیب‌یابی در سوابق ذخیره شد.")
        }
    }

    fun deleteScanLog(id: Long) {
        viewModelScope.launch {
            repository.deleteLog(id)
        }
    }

    fun clearAllScanLogs() {
        viewModelScope.launch {
            repository.clearAll()
            showMessage("تمامی سوابق پاک شدند.")
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun addTerminalLog(isOutgoing: Boolean, text: String, isError: Boolean = false) {
        val entry = TerminalEntry(
            id = terminalCounter++,
            timestamp = nowTime(),
            isOutgoing = isOutgoing,
            text = text,
            isError = isError,
        )
        _uiState.update { state ->
            state.copy(terminalLogs = (state.terminalLogs + entry).takeLast(120))
        }
    }

    private fun nowTime(): String = timeFormat.format(Date())

    override fun onCleared() {
        stopPolling()
        viewModelScope.launch { bluetoothManager.disconnect() }
        super.onCleared()
    }
}
