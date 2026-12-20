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
    val statusMessage: String = "آماده اتصال به آداپتور ELM327",
    val activeProtocolLabel: String = "CAN 11-bit / 500 kbps",
    val connectedDevice: BluetoothDeviceUi? = null,
    val hasBluetoothPermission: Boolean = false,
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val pairedDevices: List<BluetoothDeviceUi> = emptyList(),
    val isPolling: Boolean = false,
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

        // If really connected, apply new protocol/header live
        if (_uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
            viewModelScope.launch {
                val wasPolling = _uiState.value.isPolling
                stopPolling()
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.INITIALIZING, statusMessage = "تنظیم پروتکل ${ecu.protocol.shortCode}...") }
                val res = bluetoothManager.initializeElm(ecu) { out, txt, err ->
                    addTerminalLog(out, txt, err)
                }
                res.onSuccess { protocol ->
                    _uiState.update {
                        it.copy(
                            connectionStatus = ConnectionStatus.CONNECTED,
                            activeProtocolLabel = protocol,
                            statusMessage = "متصل — ${ecu.shortLabel}",
                        )
                    }
                    if (wasPolling) startPolling()
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            connectionStatus = ConnectionStatus.ERROR,
                            statusMessage = err.message ?: "خطا در تنظیم پروتکل",
                        )
                    }
                }
            }
        }
    }

    fun connectToDevice(device: BluetoothDeviceUi) {
        stopPolling()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.CONNECTING,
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

            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.INITIALIZING,
                    statusMessage = "راه‌اندازی آداپتور و پروتکل ${_uiState.value.selectedEcu.protocol.shortCode}...",
                )
            }

            val initRes = bluetoothManager.initializeElm(_uiState.value.selectedEcu) { out, txt, err ->
                addTerminalLog(out, txt, err)
            }

            initRes.onSuccess { protocol ->
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.CONNECTED,
                        activeProtocolLabel = protocol,
                        statusMessage = "متصل به ${device.name}",
                        snackbarMessage = "اتصال با موفقیت برقرار شد",
                    )
                }
                startPolling()
            }.onFailure { err ->
                bluetoothManager.disconnect()
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.ERROR,
                        connectedDevice = null,
                        statusMessage = err.message ?: "خطا در مقداردهی اولیه ELM327",
                    )
                }
            }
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
                val isMoto = _uiState.value.selectedCategory == VehicleCategory.MOTORCYCLE
                val demoDtcs = PersianDtcDictionary.demoFaultsForCategory(isMoto)
                addTerminalLog(false, "[حالت نمایشی] داده‌های شبیه‌سازی‌شده برای بررسی رابط و نمودارها فعال شد.")
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.DEMO,
                        connectedDevice = null,
                        statusMessage = "حالت نمایشی فعال است (داده شبیه‌سازی‌شده)",
                        activeProtocolLabel = it.selectedEcu.protocol.labelFa,
                        dtcList = demoDtcs,
                        lastDtcScanTime = nowTime(),
                        chartSamples = emptyList(),
                        snackbarMessage = "حالت نمایشی فعال شد — داده واقعی از خودرو نیست",
                    )
                }
                startPolling()
            }
        }
    }

    fun disconnect() {
        stopPolling()
        viewModelScope.launch {
            bluetoothManager.disconnect()
            addTerminalLog(false, "اتصال قطع شد.")
            _uiState.update {
                it.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    connectedDevice = null,
                    isPolling = false,
                    statusMessage = "اتصال قطع شد",
                )
            }
        }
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
                val liveParams = TelemetryParam.entries
                var cycle = 0
                while (isActive && _uiState.value.connectionStatus == ConnectionStatus.CONNECTED) {
                    val currentValues = _uiState.value.liveValues.toMutableMap()
                    val fastBatch = if (cycle % 3 == 0) {
                        liveParams
                    } else {
                        listOf(
                            TelemetryParam.RPM,
                            TelemetryParam.SPEED,
                            TelemetryParam.COOLANT,
                            TelemetryParam.THROTTLE,
                            TelemetryParam.MAP,
                            TelemetryParam.O2_B1S1,
                        )
                    }
                    for (param in fastBatch) {
                        if (!isActive) break
                        val res = bluetoothManager.sendRawCommand(param.pidCommand, timeoutMs = 1300L)
                        res.onSuccess { raw ->
                            Elm327Parser.parsePidValue(param, raw)?.let { parsed ->
                                currentValues[param] = parsed
                            }
                        }.onFailure { err ->
                            addTerminalLog(false, err.message ?: "قطع ارتباط", true)
                            _uiState.update {
                                it.copy(
                                    connectionStatus = ConnectionStatus.ERROR,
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

        if (status != ConnectionStatus.CONNECTED) {
            showMessage("ابتدا به آداپتور ELM327 متصل شوید.")
            return
        }

        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update { it.copy(isScanningDtc = true) }

            val collected = mutableListOf<DtcInfo>()
            val modeList = listOf(
                Triple(DtcBucket.STORED, "03", "43"),
                Triple(DtcBucket.PENDING, "07", "47"),
                Triple(DtcBucket.PERMANENT, "0A", "4A"),
            )

            for ((bucket, cmd, header) in modeList) {
                addTerminalLog(true, cmd)
                val res = bluetoothManager.sendRawCommand(cmd, timeoutMs = 2600L)
                res.onSuccess { raw ->
                    val cleaned = Elm327Parser.cleanResponse(raw)
                    addTerminalLog(false, cleaned.ifEmpty { "NO DATA" }, false)
                    val codes = Elm327Parser.parseDtcCodes(cleaned, header)
                    codes.forEach { code ->
                        collected.add(PersianDtcDictionary.lookup(code, bucket))
                    }
                }.onFailure { err ->
                    addTerminalLog(false, err.message ?: "خطا در اسکن", true)
                }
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

        if (status != ConnectionStatus.CONNECTED) {
            showMessage("ابتدا به آداپتور ELM327 متصل شوید.")
            return
        }

        viewModelScope.launch {
            val wasPolling = _uiState.value.isPolling
            stopPolling()
            _uiState.update { it.copy(isClearingDtc = true) }
            addTerminalLog(true, "04")
            val res = bluetoothManager.sendRawCommand("04", timeoutMs = 3000L)
            res.onSuccess { raw ->
                val cleaned = Elm327Parser.cleanResponse(raw)
                addTerminalLog(false, cleaned.ifEmpty { "44" })
                _uiState.update {
                    it.copy(
                        isClearingDtc = false,
                        dtcList = emptyList(),
                        lastDtcScanTime = nowTime(),
                        snackbarMessage = "فرمان پاک کردن خطاها ارسال شد؛ پس از استارت مجدد بررسی کنید.",
                    )
                }
            }.onFailure { err ->
                addTerminalLog(false, err.message ?: "خطا در پاک کردن کدها", true)
                _uiState.update {
                    it.copy(
                        isClearingDtc = false,
                        snackbarMessage = err.message ?: "ارسال فرمان 04 ناموفق بود",
                    )
                }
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

        if (status != ConnectionStatus.CONNECTED) {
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
