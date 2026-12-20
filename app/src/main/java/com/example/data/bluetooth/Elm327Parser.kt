package com.example.data.bluetooth

import com.example.model.TelemetryParam

object Elm327Parser {

    fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", "")
            .replace("SEARCHING...", "", ignoreCase = true)
            .replace("BUS INIT: ...OK", "", ignoreCase = true)
            .replace("BUS INIT: OK", "", ignoreCase = true)
            .trim()
    }

    fun isErrorResponse(raw: String): Boolean {
        val upper = raw.uppercase()
        return upper.contains("NO DATA") ||
            upper.contains("UNABLE TO CONNECT") ||
            upper.contains("CAN ERROR") ||
            upper.contains("BUS ERROR") ||
            upper.contains("ERROR") ||
            upper.contains("?") ||
            upper.contains("STOPPED")
    }

    fun parseVoltage(raw: String): Float? {
        val cleaned = cleanResponse(raw)
        val match = Regex("""(\d{1,2}\.\d{1,2})\s*[Vv]?""").find(cleaned) ?: return null
        return match.groupValues[1].toFloatOrNull()
    }

    fun parsePidValue(param: TelemetryParam, raw: String): Float? {
        if (param == TelemetryParam.VOLTAGE) return parseVoltage(raw)
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned)) return null

        val hexOnly = cleaned.replace(" ", "").uppercase()
        if (!hexOnly.all { it in '0'..'9' || it in 'A'..'F' }) return null

        val expectedPidHex = param.pidCommand.removePrefix("01").uppercase()
        val header = "41$expectedPidHex"
        val startIdx = hexOnly.indexOf(header)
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

    /**
     * Parses OBD-II Mode 03 (43), Mode 07 (47), or Mode 0A (4A) DTC frames into SAE codes.
     */
    fun parseDtcCodes(raw: String, modeHeaderHex: String): List<String> {
        val cleaned = cleanResponse(raw)
        if (cleaned.isEmpty() || isErrorResponse(cleaned)) return emptyList()

        // Split multi-line CAN frames or concatenated spaces
        val tokens = cleaned
            .uppercase()
            .replace(":", " ")
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && it.all { ch -> ch in '0'..'9' || ch in 'A'..'F' } }

        val hex = tokens.joinToString("")
        val marker = modeHeaderHex.uppercase()
        val found = linkedSetOf<String>()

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
