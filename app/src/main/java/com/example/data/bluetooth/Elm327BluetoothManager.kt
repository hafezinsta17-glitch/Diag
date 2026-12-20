package com.example.data.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.model.BluetoothDeviceUi
import com.example.model.EcuDataMode
import com.example.model.EcuProfile
import com.example.model.EcuProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class ElmInitResult(
    val protocolLabel: String,
    val lockedProtocol: EcuProtocol,
    val activeHeader: String?,
    val ecuResponded: Boolean,
    val dataMode: EcuDataMode,
    val supportedPids: Set<String>,
    val workingKwpReadCommands: List<String>,
    val elmVersion: String,
    val isCloneV21: Boolean,
    val lastRawHint: String = "",
    val ecuIdText: String = "",
)

data class DeepScanResult(
    val summaryText: String,
    val foundProtocol: EcuProtocol?,
    val foundHeader: String?,
    val foundDataMode: EcuDataMode,
    val workingKwpCommands: List<String>,
    val lastRawFrame: String,
)

class Elm327BluetoothManager(private val context: Context) {

    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B3446")
    private val ioMutex = Mutex()

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        manager?.adapter
    }

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    val isConnected: Boolean
        get() = socket?.isConnected == true && inputStream != null && outputStream != null

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothAvailable(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean {
        return try {
            bluetoothAdapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDeviceUi> {
        val adapter = bluetoothAdapter ?: return emptyList()
        if (!hasBluetoothPermissions()) return emptyList()
        return try {
            adapter.bondedDevices.orEmpty().map { device ->
                val name = device.name?.takeIf { it.isNotBlank() } ?: "دستگاه بلوتوث ناشناس"
                BluetoothDeviceUi(
                    name = name,
                    address = device.address,
                    isLikelyObd = isObdLikeName(name),
                    bondState = device.bondState,
                )
            }.sortedWith(compareByDescending<BluetoothDeviceUi> { it.isLikelyObd }.thenBy { it.name })
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    private fun isObdLikeName(name: String): Boolean {
        val upper = name.uppercase()
        val keywords = listOf("OBD", "ELM", "V-LINK", "VLINK", "VGATE", "KONNWEI", "SCAN", "DIAG", "BAFX", "CAR", "ECU", "KW902", "V1.5")
        return keywords.any { upper.contains(it) }
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermissions()) {
            return@withContext Result.failure(SecurityException("مجوز دسترسی به بلوتوث صادر نشده است."))
        }
        val adapter = bluetoothAdapter
            ?: return@withContext Result.failure(IllegalStateException("این دستگاه فاقد سخت‌افزار بلوتوث است."))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("بلوتوث گوشی خاموش است. لطفاً ابتدا آن را روشن کنید."))
        }

        disconnectInternal()

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            return@withContext Result.failure(IllegalArgumentException("آدرس MAC آداپتور نامعتبر است."))
        }

        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            ) {
                adapter.cancelDiscovery()
            }
        } catch (_: SecurityException) {
            // Safe to proceed without cancelling discovery
        }

        var newSocket: BluetoothSocket? = null
        try {
            newSocket = device.createRfcommSocketToServiceRecord(sppUuid)
            newSocket.connect()
        } catch (primaryError: IOException) {
            runCatching { newSocket?.close() }
            newSocket = try {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                val fallback = method.invoke(device, 1) as BluetoothSocket
                fallback.connect()
                fallback
            } catch (fallbackError: Exception) {
                return@withContext Result.failure(
                    IOException(
                        "اتصال به آداپتور برقرار نشد (${device.name ?: address}). مطمئن شوید آداپتور به سوکت OBD متصل و سوئیچ باز است.",
                        primaryError,
                    ),
                )
            }
        }

        socket = newSocket
        inputStream = newSocket.inputStream
        outputStream = newSocket.outputStream

        Result.success(device.name ?: address)
    }

    /**
     * Deep multi-stage ELM327 initialization tailored for Iranianized ECUs (SSAT, Sagem, Valeo,
     * Siemens, Bosch, Cruise/LZNF, EasyU, Delphi MT05):
     * - Uses clean base setup without buggy hardcoded ATWM keep-alive (uses manual 3E instead).
     * - Sets ATSPx FIRST, then ATIIA (for 5-baud/ISO9141), then tries default functional header
     *   BEFORE physical ATSH headers.
     * - Probes Mode 01 (0100/010C/0105) AND falls back cleanly to KWP2000 session (1081/10C0/1A80)
     *   + ReadDataByLocalIdentifier (2101/2102/2108/2180/21A0) if OBD Mode 01 is unsupported!
     */
    suspend fun initializeAndProbeElm(
        ecu: EcuProfile,
        onStatus: (String) -> Unit,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): Result<ElmInitResult> = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext Result.failure(IllegalStateException("اتصال بلوتوث فعال نیست."))
        }

        var elmVersion = "ELM327"
        val baseCommands = listOf(
            "ATZ" to 1200L,
            "ATI" to 300L,
            "ATE0" to 250L,
            "ATL0" to 200L,
            "ATS0" to 200L,
            "ATH0" to 200L,
            "ATAL" to 200L,
            "ATST96" to 200L, // ~600ms timeout for slower K-Line Iranian ECUs (SSAT / Sagem / Delphi)
        )

        for ((cmd, waitMs) in baseCommands) {
            onLog(true, cmd, false)
            val res = sendRawCommand(cmd, timeoutMs = waitMs + 1700L)
            res.onSuccess { response ->
                val cleaned = Elm327Parser.cleanResponse(response)
                val isErr = Elm327Parser.isErrorResponse(cleaned) && cmd != "ATAL"
                onLog(false, cleaned.ifEmpty { "OK" }, isErr)
                if ((cmd == "ATZ" || cmd == "ATI") && cleaned.contains("ELM", ignoreCase = true)) {
                    elmVersion = cleaned
                }
            }.onFailure { err ->
                onLog(false, err.message ?: "خطای ارتباطی", true)
                return@withContext Result.failure(err)
            }
            delay(50L)
        }

        val isCloneV21 = elmVersion.contains("2.1", ignoreCase = true)

        onLog(true, "ATRV", false)
        sendRawCommand("ATRV", timeoutMs = 1500L).onSuccess { raw ->
            onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "--" }, false)
        }

        val protocolsToTry = buildList {
            add(ecu.protocol)
            ecu.fallbackProtocols.forEach { if (it !in this) add(it) }
            if (EcuProtocol.AUTO !in this) add(EcuProtocol.AUTO)
        }

        var lastKwpSessionHit: ElmInitResult? = null
        var lastRawHint = ""
        var headersSpacesOn = false

        for (protocol in protocolsToTry) {
            onStatus("بررسی پروتکل ${protocol.shortCode} برای ${ecu.shortLabel}...")
            onLog(true, protocol.elmCommand, false)
            val spRes = sendRawCommand(protocol.elmCommand, timeoutMs = 2200L)
            spRes.onSuccess { raw ->
                val cleaned = Elm327Parser.cleanResponse(raw)
                onLog(false, cleaned.ifEmpty { "OK" }, Elm327Parser.isErrorResponse(cleaned))
            }.onFailure { err ->
                return@withContext Result.failure(err)
            }
            delay(80L)

            val candidateHeaders = buildList<String?> {
                val primaryCustom = ecu.customHeader?.takeIf { hdr ->
                    val isCanHeader = hdr.length == 3
                    val isCanProtocol = protocol == EcuProtocol.CAN_11_500 || protocol == EcuProtocol.CAN_29_500
                    protocol == EcuProtocol.AUTO || isCanHeader == isCanProtocol
                }
                // For KWP ECUs with a verified physical header (like SSAT 8111F1), try it first
                if (primaryCustom != null && protocol == EcuProtocol.KWP_FAST) {
                    add(primaryCustom)
                }
                add(null) // Built-in ELM327 functional header
                ecu.headerCandidates.forEach { hdr ->
                    val isCanHeader = hdr.length == 3
                    val isCanProtocol = protocol == EcuProtocol.CAN_11_500 || protocol == EcuProtocol.CAN_29_500
                    val matchesFamily = protocol == EcuProtocol.AUTO || isCanHeader == isCanProtocol
                    if (matchesFamily && hdr !in this) {
                        add(hdr)
                    }
                }
            }

            for (header in candidateHeaders) {
                val isKwpOrIso = protocol == EcuProtocol.KWP_FAST ||
                    protocol == EcuProtocol.KWP_5BAUD ||
                    protocol == EcuProtocol.ISO_9141

                // Set target init address byte for 5-baud KWP / ISO9141 (critical for non-0x33 Iranian ECUs)
                if (protocol == EcuProtocol.KWP_5BAUD || protocol == EcuProtocol.ISO_9141) {
                    val iiaByte = Elm327Parser.extractInitAddressByte(header) ?: "33"
                    onLog(true, "ATIIA$iiaByte", false)
                    sendRawCommand("ATIIA$iiaByte", timeoutMs = 1500L).onSuccess { raw ->
                        onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "OK" }, false)
                    }
                }

                if (header != null) {
                    val shCmd = "ATSH$header"
                    onLog(true, shCmd, false)
                    sendRawCommand(shCmd, timeoutMs = 1500L).onSuccess { raw ->
                        onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "OK" }, Elm327Parser.isErrorResponse(raw))
                    }.onFailure { err ->
                        return@withContext Result.failure(err)
                    }
                    delay(40L)
                }

                // 1) Try standard OBD-II Mode 01 (0100 -> 010C -> 0105)
                val probe0100 = probeCommand("0100", timeoutMs = 3000L, onLog = onLog)
                if (probe0100 != null) lastRawHint = probe0100
                if (probe0100 != null && Elm327Parser.isValidObd01Response(probe0100)) {
                    val supported = Elm327Parser.parseSupportedPids0100(probe0100)
                    val dpLabel = fetchActiveProtocolLabel(protocol, header)
                    return@withContext Result.success(
                        ElmInitResult(
                            protocolLabel = dpLabel,
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            dataMode = EcuDataMode.OBD_MODE_01,
                            supportedPids = supported,
                            workingKwpReadCommands = emptyList(),
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                            lastRawHint = probe0100,
                        ),
                    )
                }

                val probe010C = probeCommand("010C", timeoutMs = 2400L, onLog = onLog)
                if (probe010C != null) lastRawHint = probe010C
                if (probe010C != null && Elm327Parser.isValidObd01Response(probe010C)) {
                    val dpLabel = fetchActiveProtocolLabel(protocol, header)
                    return@withContext Result.success(
                        ElmInitResult(
                            protocolLabel = dpLabel,
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            dataMode = EcuDataMode.OBD_MODE_01,
                            supportedPids = emptySet(),
                            workingKwpReadCommands = emptyList(),
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                            lastRawHint = probe010C,
                        ),
                    )
                }

                // 2) If KWP/ISO header returned NO DATA on Mode 01, enable ATH1/ATS1 FIRST!
                // On ELM327 v2.1 clones, ATH0/ATS0 drops long 2101 frames (NO DATA) and corrupts 1A80,
                // whereas ATH1/ATS1 returns complete, deterministic KWP2000 frames.
                if (isKwpOrIso && header != null && ecu.useKwpDtcFallback) {
                    if (!headersSpacesOn) {
                        setHeadersAndSpaces(enabled = true, onLog = onLog)
                        headersSpacesOn = true
                    }
                    drainInputQuietly()

                    val sessionCmds = listOf("1081", "10C0")
                    var sessionOpened = false
                    for (sCmd in sessionCmds) {
                        val sRes = probeCommand(sCmd, timeoutMs = 2300L, onLog = onLog)
                        if (sRes != null) lastRawHint = sRes
                        if (sRes != null && Elm327Parser.isValidKwpSessionResponse(sRes)) {
                            sessionOpened = true
                            break
                        }
                    }

                    // If opening the session unlocked standard Mode 01, restore ATH0/ATS0 and prefer Mode 01
                    if (sessionOpened) {
                        delay(120L)
                        val reProbe010C = probeCommand("010C", timeoutMs = 2200L, onLog = onLog)
                        if (reProbe010C != null && Elm327Parser.isValidObd01Response(reProbe010C)) {
                            setHeadersAndSpaces(enabled = false, onLog = onLog)
                            val dpLabel = fetchActiveProtocolLabel(protocol, header)
                            return@withContext Result.success(
                                ElmInitResult(
                                    protocolLabel = "$dpLabel (OBD پس از 1081)",
                                    lockedProtocol = protocol,
                                    activeHeader = header,
                                    ecuResponded = true,
                                    dataMode = EcuDataMode.OBD_MODE_01,
                                    supportedPids = emptySet(),
                                    workingKwpReadCommands = emptyList(),
                                    elmVersion = elmVersion,
                                    isCloneV21 = isCloneV21,
                                    lastRawHint = reProbe010C,
                                ),
                            )
                        }
                    }

                    // Probe primary KWP2000 ReadDataByLocalIdentifier commands (2101, 2102) with ATH1/ATS1 ON
                    val workingReads = mutableListOf<String>()
                    var firstDataFrame = ""
                    drainInputQuietly()
                    var probe2101 = probeCommand("2101", timeoutMs = 2800L, onLog = onLog)
                    if (probe2101 == null || !Elm327Parser.isValidKwpDataResponse(probe2101)) {
                        delay(160L)
                        drainInputQuietly()
                        probe2101 = probeCommand("2101", timeoutMs = 2800L, onLog = onLog)
                    }
                    if (probe2101 != null && Elm327Parser.isValidKwpDataResponse(probe2101)) {
                        workingReads.add("2101")
                        firstDataFrame = probe2101
                    }
                    delay(100L)
                    drainInputQuietly()
                    val probe2102 = probeCommand("2102", timeoutMs = 2200L, onLog = onLog)
                    if (probe2102 != null && Elm327Parser.isValidKwpDataResponse(probe2102)) {
                        workingReads.add("2102")
                        if (firstDataFrame.isEmpty()) firstDataFrame = probe2102
                    }

                    if (workingReads.isEmpty() && sessionOpened) {
                        for (kCmd in listOf("2108", "2180", "21A0")) {
                            val kRes = probeCommand(kCmd, timeoutMs = 2000L, onLog = onLog)
                            if (kRes != null && Elm327Parser.isValidKwpDataResponse(kRes)) {
                                workingReads.add(kCmd)
                                if (firstDataFrame.isEmpty()) firstDataFrame = kRes
                                break
                            }
                        }
                    }

                    if (sessionOpened || workingReads.isNotEmpty()) {
                        // Read ECU software/hardware ID once (1A80 -> e.g. I4A11120----KH-H43M-1-12)
                        var ecuIdText = ""
                        delay(100L)
                        drainInputQuietly()
                        val idRes = probeCommand("1A80", timeoutMs = 2600L, onLog = onLog)
                        if (idRes != null) {
                            ecuIdText = Elm327Parser.parseKwpEcuId1A80(idRes).orEmpty()
                            if (ecuIdText.isNotEmpty()) {
                                onLog(false, "شناسه ایسیو: $ecuIdText", false)
                            }
                        }
                        val finalReads = when {
                            workingReads.isEmpty() -> listOf("2101")
                            ecu.id == "ssat_ecu" && "2101" !in workingReads -> listOf("2101") + workingReads
                            else -> workingReads.toList()
                        }
                        val dpLabel = fetchActiveProtocolLabel(protocol, header)
                        val hit = ElmInitResult(
                            protocolLabel = "$dpLabel (KWP · ATH1)",
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            dataMode = EcuDataMode.KWP_SESSION,
                            supportedPids = emptySet(),
                            workingKwpReadCommands = finalReads,
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                            lastRawHint = firstDataFrame.ifEmpty { lastRawHint },
                            ecuIdText = ecuIdText,
                        )
                        // Return immediately on physical KWP data hit while keeping ATH1/ATS1 ON!
                        if (workingReads.isNotEmpty()) {
                            return@withContext Result.success(hit)
                        }
                        if (lastKwpSessionHit == null) {
                            lastKwpSessionHit = hit
                        }
                    }

                    // Restore ATH0/ATS0 before trying the next Mode 01 header/protocol candidate
                    if (headersSpacesOn) {
                        setHeadersAndSpaces(enabled = false, onLog = onLog)
                        headersSpacesOn = false
                    }
                }
            }
        }

        // If we opened a KWP session earlier (even without Mode 01), keep ATH1/ATS1 ON and return it
        if (lastKwpSessionHit != null) {
            sendRawCommand(lastKwpSessionHit.lockedProtocol.elmCommand, timeoutMs = 1500L)
            lastKwpSessionHit.activeHeader?.let { sendRawCommand("ATSH$it", timeoutMs = 1500L) }
            setHeadersAndSpaces(enabled = true, onLog = onLog)
            return@withContext Result.success(lastKwpSessionHit)
        }

        // Restore selected primary protocol and clean ATH0/ATS0 so user can send manual commands
        if (headersSpacesOn) {
            setHeadersAndSpaces(enabled = false, onLog = onLog)
        }
        sendRawCommand(ecu.protocol.elmCommand, timeoutMs = 1800L)
        Result.success(
            ElmInitResult(
                protocolLabel = "${ecu.protocol.shortCode} (بدون پاسخ)",
                lockedProtocol = ecu.protocol,
                activeHeader = null,
                ecuResponded = false,
                dataMode = EcuDataMode.NONE,
                supportedPids = emptySet(),
                workingKwpReadCommands = emptyList(),
                elmVersion = elmVersion,
                isCloneV21 = isCloneV21,
                lastRawHint = lastRawHint,
            ),
        )
    }

    /**
     * Runs a quick diagnostic sniffer across common Iranian KWP/CAN protocols and headers
     * so users can immediately see which exact protocol/service an ECU (like SSAT) answers.
     */
    suspend fun runDeepDiagnosticSniffer(
        ecu: EcuProfile,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): DeepScanResult = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext DeepScanResult(
                summaryText = "ابتدا به آداپتور بلوتوث ELM327 متصل شوید.",
                foundProtocol = null,
                foundHeader = null,
                foundDataMode = EcuDataMode.NONE,
                workingKwpCommands = emptyList(),
                lastRawFrame = "",
            )
        }
        val summary = StringBuilder()
        onLog(false, "=== شروع اسکن عمیق پروتکل برای ${ecu.shortLabel} ===", false)

        val tests = listOf(
            Triple(EcuProtocol.KWP_FAST, "8111F1", listOf("0100", "1081", "2101", "2102", "1800FF00")),
            Triple(EcuProtocol.KWP_FAST, "C133F1", listOf("0100", "1081", "2101", "2102", "1800FF00")),
            Triple(EcuProtocol.KWP_FAST, "8110F1", listOf("0100", "1081", "2101", "1800FF00")),
            Triple(EcuProtocol.KWP_FAST, "8112F1", listOf("0100", "1081", "2101")),
            Triple(EcuProtocol.CAN_11_500, null, listOf("0100", "010C", "03")),
            Triple(EcuProtocol.CAN_11_500, "7E0", listOf("0100", "010C", "03")),
            Triple(EcuProtocol.KWP_5BAUD, "8110F1", listOf("ATIIA10", "0100", "1081")),
            Triple(EcuProtocol.ISO_9141, null, listOf("0100", "010C")),
        )

        var hits = 0
        var winProtocol: EcuProtocol? = null
        var winHeader: String? = null
        var winMode: EcuDataMode = EcuDataMode.NONE
        val winKwpCmds = mutableListOf<String>()
        var winFrame = ""

        var snifferHeadersOn = false
        for ((proto, hdr, cmds) in tests) {
            val wantHeaders = proto == EcuProtocol.KWP_FAST
            if (wantHeaders != snifferHeadersOn) {
                setHeadersAndSpaces(enabled = wantHeaders, onLog = onLog)
                snifferHeadersOn = wantHeaders
            }
            val sp = proto.elmCommand
            sendRawCommand(sp, 1800L)
            if (hdr != null) sendRawCommand("ATSH$hdr", 1500L)
            for (cmd in cmds) {
                drainInputQuietly()
                val res = sendRawCommand(cmd, 2400L).getOrNull().orEmpty()
                val cleaned = Elm327Parser.cleanResponse(res).ifEmpty { "NO DATA" }
                val isErr = Elm327Parser.isErrorResponse(cleaned) || Elm327Parser.isNegativeResponse(cleaned)
                onLog(true, "[$sp/${hdr ?: "DEF"}] $cmd", false)
                onLog(false, cleaned, isErr)
                if (!isErr && cleaned != "OK" && cleaned != "NO DATA") {
                    hits++
                    summary.appendLine("$sp/${hdr ?: "DEF"} $cmd -> $cleaned")
                    if (cmd.startsWith("01") && Elm327Parser.isValidObd01Response(cleaned) && winMode != EcuDataMode.OBD_MODE_01) {
                        winProtocol = proto
                        winHeader = hdr
                        winMode = EcuDataMode.OBD_MODE_01
                        winFrame = cleaned
                    } else if (cmd.startsWith("21") && Elm327Parser.isValidKwpDataResponse(cleaned)) {
                        if (winMode == EcuDataMode.NONE) {
                            winProtocol = proto
                            winHeader = hdr
                            winMode = EcuDataMode.KWP_SESSION
                            winFrame = cleaned
                        }
                        if (winProtocol == proto && winHeader == hdr && cmd !in winKwpCmds) {
                            winKwpCmds.add(cmd)
                        }
                    } else if (cmd == "1081" && winMode == EcuDataMode.NONE && Elm327Parser.isValidKwpSessionResponse(cleaned)) {
                        winProtocol = proto
                        winHeader = hdr
                        winMode = EcuDataMode.KWP_SESSION
                    }
                }
            }
        }

        // CRITICAL: Always restore winning protocol & header instead of leaving adapter stranded on ATSP3!
        val restoreProto = winProtocol ?: ecu.protocol
        val restoreHeader = winHeader ?: ecu.customHeader
        sendRawCommand(restoreProto.elmCommand, 1800L)
        if (restoreHeader != null) {
            sendRawCommand("ATSH$restoreHeader", 1500L)
        }
        val keepHeadersOn = winMode == EcuDataMode.KWP_SESSION
        if (keepHeadersOn != snifferHeadersOn) {
            setHeadersAndSpaces(enabled = keepHeadersOn, onLog = onLog)
        }
        if (keepHeadersOn) {
            sendRawCommand("1081", 1800L)
        }

        val footer = if (hits == 0) {
            "نتیجه اسکن عمیق: هیچ پاسخی دریافت نشد (سوئیچ باز، پین ۷/۶/۱۴ و نسخه ELM327 v1.5 را چک کنید)."
        } else {
            val lockedNote = if (winProtocol != null) " | قفل‌شده روی ${restoreProto.elmCommand}/${restoreHeader ?: "DEF"}" else ""
            "نتیجه اسکن عمیق: $hits پاسخ معتبر ثبت شد$lockedNote"
        }
        onLog(false, footer, hits == 0)
        DeepScanResult(
            summaryText = summary.toString().ifEmpty { footer },
            foundProtocol = winProtocol,
            foundHeader = winHeader,
            foundDataMode = winMode,
            workingKwpCommands = winKwpCmds.toList(),
            lastRawFrame = winFrame,
        )
    }

    /**
     * Captures raw KWP2000 responses with headers (ATH1) and spaces (ATS1) ON so manufacturer
     * frames (e.g. SSAT 2101/2102/1800FF00/1A80) can be inspected without ELM327 truncation.
     * Drains any late in-flight bytes before probing so responses stay aligned with commands.
     */
    suspend fun runSsatFrameInspector(
        ecu: EcuProfile,
        activeHeader: String?,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext ("" to "")
        val targetHdr = activeHeader ?: ecu.customHeader ?: "8111F1"
        onLog(false, "=== ثبت فریم خام با هدر (ATH1/ATS1) روی ATSP5/$targetHdr ===", false)

        // Wait for any cancelled poll reply to finish arriving on K-Line
        delay(350L)
        drainInputQuietly()

        val setup = listOf("ATSP5", "ATSH$targetHdr", "ATH1", "ATS1")
        for (cmd in setup) {
            onLog(true, cmd, false)
            val cleaned = Elm327Parser.cleanResponse(sendRawCommand(cmd, 1800L).getOrNull().orEmpty())
            onLog(false, cleaned.ifEmpty { "OK" }, false)
            delay(100L)
        }

        // Open KWP session cleanly and discard any stray buffered line before 2101
        drainInputQuietly()
        onLog(true, "[H1] 1081", false)
        val sRaw = sendRawCommand("1081", 2400L).getOrNull().orEmpty()
        onLog(false, Elm327Parser.cleanResponse(sRaw).ifEmpty { "NO DATA" }, false)
        delay(220L)

        val probeCmds = listOf("2101", "2101", "2102", "2110", "2120", "1A80", "1800FF00", "03")
        var lastData = ""
        var parsedId = ""
        for ((index, cmd) in probeCmds.withIndex()) {
            drainInputQuietly()
            val label = if (cmd == "2101") "[H1] 2101 #${index + 1}" else "[H1] $cmd"
            onLog(true, label, false)
            val raw = sendRawCommand(cmd, 2800L).getOrNull().orEmpty()
            val cleaned = Elm327Parser.cleanResponse(raw).ifEmpty { "NO DATA" }
            val isErr = Elm327Parser.isErrorResponse(cleaned) || Elm327Parser.isNegativeResponse(cleaned)
            onLog(false, cleaned, isErr)
            if (cmd == "2101" && !isErr && cleaned != "NO DATA") {
                lastData = cleaned
            } else if (cmd == "1A80" && !isErr && cleaned != "NO DATA") {
                parsedId = Elm327Parser.parseKwpEcuId1A80(cleaned).orEmpty()
                if (parsedId.isNotEmpty()) {
                    onLog(false, "شناسه ایسیو: $parsedId", false)
                }
            }
            delay(200L)
        }

        // Keep ATH1/ATS1 active so subsequent KWP2000 2101/2102 polling stays uncorrupted
        sendRawCommand("ATSP5", 1500L)
        sendRawCommand("ATSH$targetHdr", 1500L)
        delay(120L)
        onLog(false, "=== پایان ثبت فریم خام (ATH1/ATS1 برای پایداری KWP2000 فعال ماند) ===", false)
        lastData to parsedId
    }

    private suspend fun setHeadersAndSpaces(
        enabled: Boolean,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ) {
        val cmds = if (enabled) listOf("ATH1", "ATS1") else listOf("ATH0", "ATS0")
        for (cmd in cmds) {
            onLog(true, cmd, false)
            val cleaned = Elm327Parser.cleanResponse(sendRawCommand(cmd, 1500L).getOrNull().orEmpty())
            onLog(false, cleaned.ifEmpty { "OK" }, Elm327Parser.isErrorResponse(cleaned))
            delay(60L)
        }
    }

    private suspend fun drainInputQuietly() = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val input = inputStream ?: return@withContext
            val scratch = ByteArray(256)
            val deadline = System.currentTimeMillis() + 180L
            var lastReadAt = System.currentTimeMillis()
            while (System.currentTimeMillis() < deadline) {
                val avail = runCatching { input.available() }.getOrDefault(0)
                if (avail > 0) {
                    runCatching { input.read(scratch, 0, minOf(avail, scratch.size)) }
                    lastReadAt = System.currentTimeMillis()
                } else if (System.currentTimeMillis() - lastReadAt > 60L) {
                    break
                } else {
                    delay(15L)
                }
            }
        }
    }

    private suspend fun probeCommand(
        cmd: String,
        timeoutMs: Long,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): String? {
        onLog(true, cmd, false)
        val res = sendRawCommand(cmd, timeoutMs = timeoutMs)
        return res.getOrNull()?.let { raw ->
            val cleaned = Elm327Parser.cleanResponse(raw)
            val neg = Elm327Parser.parseNegativeResponse(cleaned)
            val isErr = Elm327Parser.isErrorResponse(cleaned) || neg != null
            onLog(false, neg?.let { "$cleaned (${it.messageFa})" } ?: cleaned.ifEmpty { "NO DATA" }, isErr)
            cleaned
        }
    }

    private suspend fun fetchActiveProtocolLabel(protocol: EcuProtocol, header: String?): String {
        val dp = sendRawCommand("ATDP", timeoutMs = 1500L)
            .getOrNull()
            ?.let { Elm327Parser.cleanResponse(it) }
            ?.takeIf { it.isNotEmpty() && !Elm327Parser.isErrorResponse(it) }
            ?: protocol.shortCode
        return if (header != null) "$dp · HDR $header" else dp
    }

    suspend fun sendRawCommand(
        command: String,
        timeoutMs: Long = 2400L,
    ): Result<String> = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val out = outputStream
            val input = inputStream
            if (out == null || input == null || socket?.isConnected != true) {
                return@withContext Result.failure(IllegalStateException("اتصال بلوتوث قطع شده است."))
            }

            try {
                // Drain stale bytes cleanly so a late response never shifts the next command
                val drainBuf = ByteArray(256)
                while (input.available() > 0) {
                    input.read(drainBuf, 0, minOf(input.available(), drainBuf.size))
                }
                val payload = (command.trim() + "\r").toByteArray(Charsets.US_ASCII)
                out.write(payload)
                out.flush()

                val buffer = StringBuilder()
                val byteBuf = ByteArray(512)
                val deadline = System.currentTimeMillis() + timeoutMs

                while (System.currentTimeMillis() < deadline) {
                    val avail = input.available()
                    if (avail > 0) {
                        val read = input.read(byteBuf, 0, minOf(avail, byteBuf.size))
                        if (read > 0) {
                            buffer.append(String(byteBuf, 0, read, Charsets.US_ASCII))
                            if (buffer.indexOf(">") >= 0) break
                        }
                    } else {
                        delay(18L)
                    }
                }
                Result.success(buffer.toString())
            } catch (e: IOException) {
                disconnectInternal()
                Result.failure(IOException("ارتباط با آداپتور ELM327 قطع شد.", e))
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        disconnectInternal()
    }

    private fun disconnectInternal() {
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        inputStream = null
        outputStream = null
        socket = null
    }
}
