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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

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

        // Attempt 1: Standard SPP UUID RFCOMM socket
        var newSocket: BluetoothSocket? = null
        try {
            newSocket = device.createRfcommSocketToServiceRecord(sppUuid)
            newSocket.connect()
        } catch (primaryError: IOException) {
            runCatching { newSocket?.close() }
            // Attempt 2: Reflection fallback on RFCOMM channel 1 (common for clone ELM327 v1.5)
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

    suspend fun initializeElm(
        ecu: EcuProfile,
        onLog: (isOutgoing: Boolean, text: String, isError: Boolean) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext Result.failure(IllegalStateException("اتصال بلوتوث فعال نیست."))
        }

        val commands = buildList {
            add("ATZ" to 900L)
            add("ATE0" to 250L)
            add("ATL0" to 200L)
            add("ATS0" to 200L)
            add("ATH0" to 200L)
            add("ATST64" to 200L)
            add(ecu.protocol.elmCommand to 450L)
            ecu.initCommands.forEach { cmd ->
                if (cmd != ecu.protocol.elmCommand) {
                    add(cmd to 250L)
                }
            }
            add("ATDP" to 300L)
            add("ATRV" to 300L)
        }

        var lastProtocol = ecu.protocol.labelFa
        for ((cmd, waitMs) in commands) {
            onLog(true, cmd, false)
            val result = sendRawCommand(cmd, timeoutMs = waitMs + 1600L)
            result.onSuccess { response ->
                val cleaned = Elm327Parser.cleanResponse(response)
                val isErr = Elm327Parser.isErrorResponse(cleaned)
                onLog(false, cleaned.ifEmpty { "OK" }, isErr)
                if (cmd == "ATDP" && cleaned.isNotEmpty() && !isErr) {
                    lastProtocol = cleaned
                }
            }.onFailure { err ->
                onLog(false, err.message ?: "خطای ارتباطی", true)
                return@withContext Result.failure(err)
            }
            delay(60L)
        }

        Result.success(lastProtocol)
    }

    suspend fun sendRawCommand(
        command: String,
        timeoutMs: Long = 2200L,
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
                        delay(20L)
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
