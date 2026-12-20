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
                add(null) // Built-in ELM327 functional header first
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

                // 2) If KWP/ISO header returned NO DATA on Mode 01, try KWP2000 diagnostic session
                // (Common for Iranianized SSAT, Sagem S2000, Valeo J34, Siemens SIM2K!)
                if (isKwpOrIso && header != null && ecu.useKwpDtcFallback) {
                    val sessionCmds = listOf("1081", "10C0", "1A80")
                    var sessionOpened = false
                    for (sCmd in sessionCmds) {
                        val sRes = probeCommand(sCmd, timeoutMs = 2300L, onLog = onLog)
                        if (sRes != null) lastRawHint = sRes
                        if (sRes != null && Elm327Parser.isValidKwpSessionResponse(sRes)) {
                            sessionOpened = true
                            break
                        }
                    }

                    if (sessionOpened) {
                        // First check if opening the session unlocked standard Mode 01
                        val reProbe010C = probeCommand("010C", timeoutMs = 2200L, onLog = onLog)
                        if (reProbe010C != null && Elm327Parser.isValidObd01Response(reProbe010C)) {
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

                        // Otherwise probe KWP2000 ReadDataByLocalIdentifier (21 xx -> 61 xx)
                        val kwpReadCandidates = listOf("2101", "2102", "2108", "2180", "21A0", "21C0")
                        val workingReads = mutableListOf<String>()
                        for (kCmd in kwpReadCandidates) {
                            val kRes = probeCommand(kCmd, timeoutMs = 2000L, onLog = onLog)
                            if (kRes != null && Elm327Parser.isValidKwpDataResponse(kRes)) {
                                workingReads.add(kCmd)
                            }
                        }

                        val dpLabel = fetchActiveProtocolLabel(protocol, header)
                        val hit = ElmInitResult(
                            protocolLabel = "$dpLabel (نشست KWP)",
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            dataMode = EcuDataMode.KWP_SESSION,
                            supportedPids = emptySet(),
                            workingKwpReadCommands = workingReads,
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                            lastRawHint = lastRawHint,
                        )
                        if (workingReads.isNotEmpty()) {
                            return@withContext Result.success(hit)
                        }
                        // Keep searching other headers/protocols (e.g. CAN-11) in case Mode 01 lives there!
                        if (lastKwpSessionHit == null) {
                            lastKwpSessionHit = hit
                        }
                    }
                }
            }
        }

        // If we opened a KWP session earlier (even without Mode 01), return it honestly
        if (lastKwpSessionHit != null) {
            sendRawCommand(lastKwpSessionHit.lockedProtocol.elmCommand, timeoutMs = 1500L)
            lastKwpSessionHit.activeHeader?.let { sendRawCommand("ATSH$it", timeoutMs = 1500L) }
            return@withContext Result.success(lastKwpSessionHit)
        }

        // Restore selected primary protocol so user can still send manual commands in Terminal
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
    ): String = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext "ابتدا به آداپتور بلوتوث ELM327 متصل شوید."
        val summary = StringBuilder()
        onLog(false, "=== شروع اسکن عمیق پروتکل برای ${ecu.shortLabel} ===", false)

        val tests = listOf(
            Triple("ATSP5", null, listOf("0100", "010C")),
            Triple("ATSP5", "8110F1", listOf("0100", "1081", "10C0", "2101", "2180", "1A80", "1800FF00")),
            Triple("ATSP5", "8111F1", listOf("0100", "1081", "2101", "1800FF00")),
            Triple("ATSP5", "8112F1", listOf("0100", "1081", "2101")),
            Triple("ATSP6", null, listOf("0100", "010C", "03")),
            Triple("ATSP6", "7E0", listOf("0100", "010C", "1001", "03")),
            Triple("ATSP4", "8110F1", listOf("ATIIA10", "0100", "1081")),
            Triple("ATSP3", null, listOf("0100", "010C")),
        )

        var hits = 0
        for ((sp, hdr, cmds) in tests) {
            sendRawCommand(sp, 1800L)
            if (hdr != null) sendRawCommand("ATSH$hdr", 1500L)
            for (cmd in cmds) {
                val res = sendRawCommand(cmd, 2000L).getOrNull().orEmpty()
                val cleaned = Elm327Parser.cleanResponse(res).ifEmpty { "NO DATA" }
                val isErr = Elm327Parser.isErrorResponse(cleaned) || Elm327Parser.isNegativeResponse(cleaned)
                onLog(true, "[$sp/${hdr ?: "DEF"}] $cmd", false)
                onLog(false, cleaned, isErr)
                if (!isErr && cleaned != "OK" && cleaned != "NO DATA") {
                    hits++
                    summary.appendLine("$sp/${hdr ?: "DEF"} $cmd -> $cleaned")
                }
            }
        }

        val footer = if (hits == 0) {
            "نتیجه اسکن عمیق: هیچ پاسخی دریافت نشد (سوئیچ باز، پین ۷/۶/۱۴ و نسخه ELM327 v1.5 را چک کنید)."
        } else {
            "نتیجه اسکن عمیق: $hits پاسخ معتبر ثبت شد! می‌توانید این گزارش را کپی کنید."
        }
        onLog(false, footer, hits == 0)
        summary.toString().ifEmpty { footer }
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
                // Drain stale bytes cleanly
                while (input.available() > 0) {
                    input.read()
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
