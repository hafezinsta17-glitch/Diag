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
    val supportedPids: Set<String>,
    val elmVersion: String,
    val isCloneV21: Boolean,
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
     * Multi-stage ELM327 initialization tailored for Iranianized ECUs (SSAT, Sagem, Valeo,
     * Siemens, Bosch, Cruise/LZNF, EasyU, Delphi MT05):
     * 1. Sends clean base AT setup (ATZ, ATE0, ATL0, ATS0, ATH0, ATAL, ATST64).
     * 2. Always sends ATSPx FIRST, then tries default functional header BEFORE overriding ATSH.
     * 3. Actively probes 0100 (and 010C/0105 fallback) to verify the ECU really responds.
     * 4. Falls back cleanly across all fallbackProtocols and headerCandidates until locked.
     */
    suspend fun initializeAndProbeElm(
        ecu: EcuProfile,
        onStatus: (String) -> Unit,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): Result<ElmInitResult> = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext Result.failure(IllegalStateException("اتصال بلوتوث فعال نیست."))
        }

        // Base adapter reset & setup
        var elmVersion = "ELM327"
        val baseCommands = listOf(
            "ATZ" to 1200L,
            "ATI" to 300L,
            "ATE0" to 250L,
            "ATL0" to 200L,
            "ATS0" to 200L,
            "ATH0" to 200L,
            "ATAL" to 200L,
            "ATST64" to 200L,
        )

        for ((cmd, waitMs) in baseCommands) {
            onLog(true, cmd, false)
            val res = sendRawCommand(cmd, timeoutMs = waitMs + 1600L)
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

        // Read battery voltage once early
        onLog(true, "ATRV", false)
        sendRawCommand("ATRV", timeoutMs = 1500L).onSuccess { raw ->
            onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "--" }, false)
        }

        val protocolsToTry = buildList {
            add(ecu.protocol)
            ecu.fallbackProtocols.forEach { if (it !in this) add(it) }
            if (EcuProtocol.AUTO !in this) add(EcuProtocol.AUTO)
        }

        for (protocol in protocolsToTry) {
            onStatus("بررسی پروتکل ${protocol.shortCode} برای ${ecu.shortLabel}...")
            onLog(true, protocol.elmCommand, false)
            val spRes = sendRawCommand(protocol.elmCommand, timeoutMs = 2200L)
            spRes.onSuccess { raw ->
                onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "OK" }, Elm327Parser.isErrorResponse(raw))
            }.onFailure { err ->
                return@withContext Result.failure(err)
            }
            delay(80L)

            // Always try default OBD functional header FIRST (no forced ATSH),
            // then only try headers matching the protocol family.
            val candidateHeaders = buildList<String?> {
                add(null) // ELM327 built-in functional header (7DF for CAN, C133F1 for KWP, 686AF1 for ISO9141)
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
                if (header != null) {
                    val shCmd = "ATSH$header"
                    onLog(true, shCmd, false)
                    val shRes = sendRawCommand(shCmd, timeoutMs = 1500L)
                    shRes.onSuccess { raw ->
                        onLog(false, Elm327Parser.cleanResponse(raw).ifEmpty { "OK" }, Elm327Parser.isErrorResponse(raw))
                    }.onFailure { err ->
                        return@withContext Result.failure(err)
                    }
                    delay(40L)
                }

                // Probe 0100 first (standard supported PIDs bitmap)
                val probe0100 = probeCommand("0100", timeoutMs = 2800L, onLog = onLog)
                if (probe0100 != null && Elm327Parser.isValidObd01Response(probe0100)) {
                    val supported = Elm327Parser.parseSupportedPids0100(probe0100)
                    val dpLabel = fetchActiveProtocolLabel(protocol, header)
                    return@withContext Result.success(
                        ElmInitResult(
                            protocolLabel = dpLabel,
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            supportedPids = supported,
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                        ),
                    )
                }

                // Some Iranian ECUs (e.g., SSAT / Sagem / Valeo / Delphi MT05) skip 0100
                // or return 7F 01 12, so test direct RPM (010C) and Coolant (0105)!
                val probe010C = probeCommand("010C", timeoutMs = 2400L, onLog = onLog)
                if (probe010C != null && Elm327Parser.isValidObd01Response(probe010C)) {
                    val dpLabel = fetchActiveProtocolLabel(protocol, header)
                    return@withContext Result.success(
                        ElmInitResult(
                            protocolLabel = dpLabel,
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            supportedPids = emptySet(),
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                        ),
                    )
                }

                val probe0105 = probeCommand("0105", timeoutMs = 2200L, onLog = onLog)
                if (probe0105 != null && Elm327Parser.isValidObd01Response(probe0105)) {
                    val dpLabel = fetchActiveProtocolLabel(protocol, header)
                    return@withContext Result.success(
                        ElmInitResult(
                            protocolLabel = dpLabel,
                            lockedProtocol = protocol,
                            activeHeader = header,
                            ecuResponded = true,
                            supportedPids = emptySet(),
                            elmVersion = elmVersion,
                            isCloneV21 = isCloneV21,
                        ),
                    )
                }

                // If KWP protocol & ECU uses wakeup command (e.g. SSAT/Sagem/Valeo), try starting diagnostic session 1081
                val isKwp = protocol == EcuProtocol.KWP_FAST || protocol == EcuProtocol.KWP_5BAUD
                if (isKwp && header != null && ecu.useKwpDtcFallback) {
                    val wake = probeCommand("1081", timeoutMs = 2000L, onLog = onLog)
                    if (wake != null && Elm327Parser.extractHexStream(wake).contains("5081")) {
                        ecu.wakeupCommand?.let { wm ->
                            onLog(true, wm, false)
                            sendRawCommand(wm, timeoutMs = 1500L)
                        }
                        val dpLabel = fetchActiveProtocolLabel(protocol, header)
                        return@withContext Result.success(
                            ElmInitResult(
                                protocolLabel = "$dpLabel (KWP Session)",
                                lockedProtocol = protocol,
                                activeHeader = header,
                                ecuResponded = true,
                                supportedPids = emptySet(),
                                elmVersion = elmVersion,
                                isCloneV21 = isCloneV21,
                            ),
                        )
                    }
                }
            }
        }

        // Restore selected primary protocol so user can still send manual commands in Terminal
        sendRawCommand(ecu.protocol.elmCommand, timeoutMs = 1800L)
        val fallbackLabel = "${ecu.protocol.shortCode} (پاسخ دریافت نشد)"
        Result.success(
            ElmInitResult(
                protocolLabel = fallbackLabel,
                lockedProtocol = ecu.protocol,
                activeHeader = null,
                ecuResponded = false,
                supportedPids = emptySet(),
                elmVersion = elmVersion,
                isCloneV21 = isCloneV21,
            ),
        )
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
                // Drain stale bytes
                while (input.available() > 0) {
                    input.read()
                }
                val payload = (command.trim() + "\r").toByteArray(Charsets.US_ASCII)
                out.write(payload)
                out.flush()

                val buffer = StringBuilder()
                val byteBuf = ByteArray(256)
                val deadline = System.currentTimeMillis() + timeoutMs

                while (System.currentTimeMillis() < deadline) {
                    if (input.available() > 0) {
                        val read = input.read(byteBuf)
                        if (read > 0) {
                            val chunk = String(byteBuf, 0, read, Charsets.US_ASCII)
                            buffer.append(chunk)
                            if (chunk.contains('>')) break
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
