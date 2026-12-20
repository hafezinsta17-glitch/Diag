package com.example.data.bluetooth

import com.example.model.TelemetryParam

data class NegativeResponse(
    val serviceHex: String,
    val nrcHex: String,
    val messageFa: String,
)

object Elm327Parser {

    fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", " ")
            .replace(Regex("SEARCHING\\.*", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("BUS\\s*INIT\\s*:\\s*\\.*\\s*OK", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("STOPPED", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isErrorResponse(raw: String): Boolean {
        val upper = raw.uppercase()
        return upper.contains("NO DATA") ||
            upper.contains("UNABLE TO CONNECT") ||
            upper.contains("CAN ERROR") ||
            upper.contains("BUS ERROR") ||
            upper.contains("BUS INIT: ...ERROR") ||
            upper.contains("FB ERROR") ||
            upper.contains("DATA ERROR") ||
            upper.contains("ERROR") ||
            upper.contains("?")
    }

    fun isNegativeResponse(raw: String): Boolean = parseNegativeResponse(raw) != null

    fun parseNegativeResponse(raw: String): NegativeResponse? {
        val hex = extractHexStream(raw, echoedCommand = null)
        val idx = hex.indexOf("7F")
        if (idx < 0 || idx + 6 > hex.length) return null
        val service = hex.substring(idx + 2, idx + 4)
        val nrc = hex.substring(idx + 4, idx + 6)
        val message = when (nrc) {
            "10" -> "خطای عمومی ایسیو (General Reject)"
            "11" -> "این سرویس توسط ایسیو پشتیبانی نمی‌شود"
            "12" -> "این پارامتر (PID) توسط ایسیو پشتیبانی نمی‌شود"
            "13" -> "طول پیام نامعتبر است"
            "21" -> "ایسیو مشغول است؛ مجدداً تلاش کنید"
            "22" -> "شرایط اجرا فراهم نیست (موتور خاموش و سوئیچ باز باشد)"
            "31" -> "مقدار یا آدرس خارج از محدوده ایسیو"
            "33" -> "نیاز به مجوز امنیتی ایسیو (Security Access)"
            "78" -> "ایسیو در حال آماده‌سازی پاسخ است"
            else -> "پاسخ منفی ایسیو (NRC 0x$nrc)"
        }
        return NegativeResponse(service, nrc, message)
    }

    /**
     * Extracts pure hex bytes from messy ELM327 responses containing BUS INIT, colons,
     * OK banners, optional echoed commands, or stray text.
     */
    fun extractHexStream(raw: String, echoedCommand: String? = null): String {
        val cleaned = cleanResponse(raw).uppercase()
        if (cleaned.isEmpty() || isErrorResponse(cleaned)) return ""

        // Strip CAN multi-frame index prefixes such as "0:", "1:", "2:"
        val withoutFramePrefixes = cleaned.replace(Regex("""(^|\s)[0-9A-F]\s*:"""), " ")

        val hexTokens = withoutFramePrefixes
            .split(Regex("\\s+"))
            .filter { token ->
                token.isNotEmpty() &&
                    token != "OK" &&
                    token != "ELM327" &&
                    token.length % 2 == 0 &&
                    token.all { ch -> ch in '0'..'9' || ch in 'A'..'F' }
            }

        var joined = hexTokens.joinToString("")
        if (!echoedCommand.isNullOrBlank()) {
            val echoHex = echoedCommand.replace(" ", "").uppercase()
            if (echoHex.length >= 2 && joined.startsWith(echoHex)) {
                joined = joined.removePrefix(echoHex)
            }
        }
        return joined
    }

    fun parseVoltage(raw: String): Float? {
        val cleaned = cleanResponse(raw)
        val match = Regex("""(\d{1,2}\.\d{1,2})\s*[Vv]?""").find(cleaned) ?: return null
        return match.groupValues[1].toFloatOrNull()
    }

    /**
     * Parses a Mode 01 supported PIDs response (e.g. 0100 -> 41 00 XX XX XX XX).
     * Returns the set of supported PID hex codes (e.g. "0C", "05", "11").
     */
    fun parseSupportedPids0100(raw: String): Set<String> {
        val hex = extractHexStream(raw, echoedCommand = "0100")
        val marker = "4100"
        val startIdx = hex.indexOf(marker)
        if (startIdx < 0 || startIdx + marker.length + 8 > hex.length) return emptySet()

        val bitmapHex = hex.substring(startIdx + marker.length, startIdx + marker.length + 8)
        val mask = bitmapHex.toLongOrNull(16) ?: return emptySet()
        val supported = linkedSetOf<String>()
        for (bit in 0 until 32) {
            if ((mask and (1L shl (31 - bit))) != 0L) {
                val pid = bit + 1
                supported.add(pid.toString(16).uppercase().padStart(2, '0'))
            }
        }
        return supported
    }

    fun isValidObd01Response(raw: String): Boolean {
        val hex = extractHexStream(raw, echoedCommand = null)
        return hex.contains("4100") || hex.contains("410C") || hex.contains("4105") || hex.contains("4111") || hex.contains("410B")
    }

    fun isValidKwpSessionResponse(raw: String): Boolean {
        val hex = extractHexStream(raw, echoedCommand = null)
        return findHeaderOnByteBoundary(hex, "5081") >= 0 ||
            findHeaderOnByteBoundary(hex, "50C0") >= 0 ||
            findHeaderOnByteBoundary(hex, "5001") >= 0 ||
            findHeaderOnByteBoundary(hex, "5003") >= 0 ||
            findHeaderOnByteBoundary(hex, "C1") >= 0 ||
            findHeaderOnByteBoundary(hex, "5A") >= 0
    }

    fun isValidKwpDataResponse(raw: String): Boolean {
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned) || isNegativeResponse(cleaned)) return false
        val hex = extractHexStream(cleaned, echoedCommand = null)
        if (hex.isEmpty()) return false
        val idx = findHeaderOnByteBoundary(hex, "61")
        if (idx >= 0 && hex.length >= idx + 6) return true
        // Some ELM327 v2.1 clones return long KWP2000 2101 payloads (e.g. SSAT "5C BD 15 00 00...")
        // without the leading 61 01 bytes. Accept non-error multi-byte hex frames >= 8 bytes (16 hex chars).
        return hex.length >= 16 &&
            !hex.startsWith("50") &&
            !hex.startsWith("41") &&
            !hex.startsWith("58") &&
            !hex.startsWith("7F")
    }

    /**
     * Formats raw KWP hex payload into space-separated 2-character bytes for clean inspection.
     */
    fun formatHexBytes(raw: String): String {
        val hex = extractHexStream(raw, echoedCommand = null)
        if (hex.isEmpty()) return cleanResponse(raw)
        return hex.chunked(2).joinToString(" ")
    }

    fun parseHexBytes(raw: String): List<Int> {
        val hex = extractHexStream(raw, echoedCommand = null)
        if (hex.isEmpty()) return emptyList()
        return hex.chunked(2).mapNotNull { pair ->
            if (pair.length == 2) pair.toIntOrNull(16) else null
        }
    }

    fun parse2102DataBytes(raw: String): List<Int> {
        val hex = extractHexStream(raw, echoedCommand = null)
        val idx = findHeaderOnByteBoundary(hex, "6102")
        if (idx < 0 || idx + 4 >= hex.length) return emptyList()
        val payload = hex.substring(idx + 4)
        val bytes = payload.chunked(2).mapNotNull { pair ->
            if (pair.length == 2) pair.toIntOrNull(16) else null
        }
        // When ATH1 is ON (e.g. "94 F1 11 61 02 20 0C 6F"), drop the single trailing checksum byte
        return if (idx >= 6 && bytes.size == 3) bytes.take(2) else bytes
    }

    /**
     * Parses a KWP2000 2101 response into clean payload bytes.
     * When ATH1/ATS1 is enabled (e.g. "80 F1 11 5C 61 01 79 3D ... EA"), strips the KWP header,
     * the "61 01" service/PID prefix, and the single trailing checksum byte.
     * Falls back to raw hex bytes for legacy ATH0 frames (e.g. "5C 3D 16 ...").
     */
    fun parseKwp2101PayloadBytes(raw: String): List<Int> {
        val hex = extractHexStream(raw, echoedCommand = null)
        if (hex.isEmpty()) return emptyList()
        val idx = findHeaderOnByteBoundary(hex, "6101")
        if (idx >= 0 && idx + 4 < hex.length) {
            val payload = hex.substring(idx + 4)
            val bytes = payload.chunked(2).mapNotNull { pair ->
                if (pair.length == 2) pair.toIntOrNull(16) else null
            }
            // With ATH1 header present (e.g. "80 F1 11 5C 61 01 ... EA"), drop trailing checksum byte
            return if (idx >= 6 && bytes.size >= 2) bytes.dropLast(1) else bytes
        }
        return hex.chunked(2).mapNotNull { pair ->
            if (pair.length == 2) pair.toIntOrNull(16) else null
        }
    }

    /**
     * Validates a KWP2000 ClearDiagnosticInformation (14FF00 -> 54) positive response
     * without false-positives from an ATH1 trailing checksum byte.
     */
    fun isValidKwpClearResponse(raw: String): Boolean {
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned) || isNegativeResponse(cleaned)) return false
        val hex = extractHexStream(cleaned, echoedCommand = "14FF00")
        val idx = findHeaderOnByteBoundary(hex, "54")
        if (idx < 0) return false
        if (idx >= 6 && idx == hex.length - 2) return false
        return true
    }

    /**
     * Decoded real-time telemetry extracted from a verified SSAT KWP2000 2101 payload
     * (e.g. I4A11120----KH-H43M-1-12, 90 payload bytes after "61 01"):
     * - B00: Coolant Temp = A - 40 (°C)           [Off: 81°C, Base: 90°C, Curr: 92°C]
     * - B01 bit 7: Engine Running flag            [Off: 0x3D, Run: 0xBD]
     * - B02: Intake Air Temp = A - 40 (°C)        [Off: 48°C, Base: 57°C, Curr: 56°C]
     * - B07: Throttle Position approx = A (%)     [Off: 0%, Base: 6%, Curr: 0%]
     * - B08: Relative Load approx = A (%)         [Off: 0%, Base: 37%, Curr: 31%]
     * - B19:B20 LE: Engine RPM = B19 + B20*256    [Off: 0, Base: 2081, Curr: 1332]
     * - B21:B22 LE: Target Idle RPM = B21+B22*256 [Off: 888, Base: 900, Curr: 898]
     * - B62: Manifold Pressure = A * 0.75 (kPa)   [Off: 99, Base: 61, Curr: 35]
     */
    data class SsatDecodedTelemetry(
        val values: Map<TelemetryParam, Float>,
        val targetIdleRpm: Int?,
        val engineRunning: Boolean?,
    )

    fun decodeSsat2101Bytes(bytes: List<Int>): SsatDecodedTelemetry? {
        if (bytes.size < 23) return null
        val rpm = bytes[19] + (bytes[20] shl 8)
        val targetIdle = bytes[21] + (bytes[22] shl 8)
        // Guard against legacy truncated/shifted frames
        if (rpm !in 0..8500 || targetIdle !in 400..2200) return null

        val coolantC = (bytes[0] - 40).toFloat()
        val intakeC = (bytes[2] - 40).toFloat()
        if (coolantC !in -40f..160f || intakeC !in -40f..140f) return null

        val map = linkedMapOf<TelemetryParam, Float>()
        map[TelemetryParam.RPM] = rpm.toFloat()
        map[TelemetryParam.COOLANT] = coolantC
        map[TelemetryParam.INTAKE_TEMP] = intakeC
        map[TelemetryParam.THROTTLE] = bytes[7].coerceIn(0, 100).toFloat()
        map[TelemetryParam.LOAD] = bytes[8].coerceIn(0, 100).toFloat()
        if (bytes.size >= 63) {
            val mapKpa = (bytes[62] * 0.75f).coerceIn(0f, 255f)
            map[TelemetryParam.MAP] = mapKpa
        }

        val running = (bytes[1] and 0x80) != 0
        return SsatDecodedTelemetry(
            values = map,
            targetIdleRpm = targetIdle,
            engineRunning = running,
        )
    }

    /**
     * Extracts readable ASCII ECU identification text from a KWP2000 1A80 -> 5A80 response
     * (e.g. SSAT "I4A11120----KH-H43M-1-12").
     */
    fun parseKwpEcuId1A80(raw: String): String? {
        val hex = extractHexStream(raw, echoedCommand = null)
        val idx = findHeaderOnByteBoundary(hex, "5A80")
        if (idx < 0) return null
        val payload = hex.substring(idx + 4)
        val sb = StringBuilder()
        val segments = mutableListOf<String>()
        for (pair in payload.chunked(2)) {
            if (pair.length != 2) break
            val b = pair.toIntOrNull(16) ?: continue
            if (b in 0x20..0x7E) {
                sb.append(b.toChar())
            } else if (sb.isNotEmpty()) {
                val seg = sb.toString().trim()
                if (seg.length >= 6) segments.add(seg)
                sb.setLength(0)
            }
        }
        if (sb.isNotEmpty()) {
            val seg = sb.toString().trim()
            if (seg.length >= 6) segments.add(seg)
        }
        return segments.maxByOrNull { it.length }
    }

    /**
     * Extracts the 2-hex-digit ECU physical address from a KWP/ISO header (e.g. "8110F1" -> "10").
     */
    fun extractInitAddressByte(header: String?): String? {
        if (header == null || header.length != 6) return null
        val target = header.substring(2, 4).uppercase()
        return if (target.all { it in '0'..'9' || it in 'A'..'F' }) target else null
    }

    fun parsePidValue(param: TelemetryParam, raw: String): Float? {
        if (param == TelemetryParam.VOLTAGE) return parseVoltage(raw)
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned) || isNegativeResponse(cleaned)) return null

        val hexOnly = extractHexStream(raw, echoedCommand = param.pidCommand)
        if (hexOnly.isEmpty()) return null

        val expectedPidHex = param.pidCommand.removePrefix("01").uppercase()
        val header = "41$expectedPidHex"
        val startIdx = findHeaderOnByteBoundary(hexOnly, header)
        if (startIdx < 0) return null

        val dataHex = hexOnly.substring(startIdx + header.length)
        val bytes = dataHex.chunked(2).mapNotNull { chunk ->
            if (chunk.length == 2) chunk.toIntOrNull(16) else null
        }
        if (bytes.isEmpty()) return null

        val a = bytes[0]
        val b = bytes.getOrNull(1) ?: 0

        return when (param) {
            TelemetryParam.RPM -> if (bytes.size >= 2) ((a * 256) + b) / 4f else null
            TelemetryParam.SPEED -> a.toFloat()
            TelemetryParam.COOLANT -> (a - 40).toFloat()
            TelemetryParam.THROTTLE -> (a * 100f) / 255f
            TelemetryParam.MAP -> a.toFloat()
            TelemetryParam.INTAKE_TEMP -> (a - 40).toFloat()
            TelemetryParam.LOAD -> (a * 100f) / 255f
            TelemetryParam.TIMING -> (a / 2f) - 64f
            TelemetryParam.STFT -> ((a - 128) * 100f) / 128f
            TelemetryParam.LTFT -> ((a - 128) * 100f) / 128f
            TelemetryParam.O2_B1S1 -> a / 200f
            TelemetryParam.VOLTAGE -> null
        }
    }

    private fun findHeaderOnByteBoundary(hex: String, header: String): Int {
        var idx = hex.indexOf(header)
        while (idx >= 0) {
            if (idx % 2 == 0) return idx
            idx = hex.indexOf(header, idx + 1)
        }
        return -1
    }

    /**
     * Parses OBD-II Mode 03 (43), Mode 07 (47), Mode 0A (4A) or KWP Mode 18 (58) DTC frames into SAE codes.
     */
    fun parseDtcCodes(raw: String, modeHeaderHex: String): List<String> {
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned) || isNegativeResponse(cleaned)) return emptyList()

        val hex = extractHexStream(raw, echoedCommand = null)
        if (hex.isEmpty()) return emptyList()

        val marker = modeHeaderHex.uppercase()
        val found = linkedSetOf<String>()

        // Special handling for KWP2000 ReadDTCByStatus (18 00 FF 00 -> 58 <count> <DTC_HI> <DTC_LO> <STATUS> ...)
        if (marker == "58") {
            val idx = findHeaderOnByteBoundary(hex, "58")
            if (idx >= 0 && idx + 4 <= hex.length) {
                val count = hex.substring(idx + 2, idx + 4).toIntOrNull(16) ?: 0
                var pos = idx + 4
                var parsed = 0
                while (parsed < count && pos + 6 <= hex.length) {
                    val word = hex.substring(pos, pos + 4)
                    pos += 6 // 2 bytes DTC + 1 byte status
                    parsed++
                    if (word != "0000") {
                        decodeDtcWord(word)?.let { found.add(it) }
                    }
                }
            }
            return found.toList()
        }

        var searchIndex = 0
        while (searchIndex < hex.length) {
            val idx = hex.indexOf(marker, searchIndex)
            if (idx < 0) break

            val afterHeader = hex.substring(idx + marker.length)
            // Some CAN ECUs return 1 byte DTC count right after 43/47/4A
            val payload = if (afterHeader.length >= 6 && afterHeader.length % 4 == 2) {
                afterHeader.substring(2)
            } else {
                afterHeader
            }

            var pos = 0
            while (pos + 4 <= payload.length) {
                val word = payload.substring(pos, pos + 4)
                pos += 4
                if (word == "0000") continue
                val decoded = decodeDtcWord(word)
                if (decoded != null) found.add(decoded)
            }
            searchIndex = idx + marker.length + 2
        }

        // Fallback if header was stripped by adapter
        if (found.isEmpty() && hex.length >= 4 && hex.length % 4 == 0 && !hex.startsWith("41")) {
            var pos = 0
            while (pos + 4 <= hex.length) {
                val word = hex.substring(pos, pos + 4)
                pos += 4
                if (word != "0000" && word != "4300" && word != "4700" && word != "4A00") {
                    decodeDtcWord(word)?.let { found.add(it) }
                }
            }
        }

        return found.toList()
    }

    private fun decodeDtcWord(word: String): String? {
        if (word.length != 4) return null
        val firstNibble = word[0].digitToIntOrNull(16) ?: return null
        val prefix = when ((firstNibble and 0x0C) shr 2) {
            0 -> 'P'
            1 -> 'C'
            2 -> 'B'
            3 -> 'U'
            else -> return null
        }
        val secondDigit = firstNibble and 0x03
        return "$prefix$secondDigit${word.substring(1)}"
    }
}
