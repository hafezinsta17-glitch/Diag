package com.example

import com.example.data.bluetooth.Elm327Parser
import com.example.data.ecu.IranianEcuCatalog
import com.example.model.EcuProtocol
import com.example.model.TelemetryParam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Elm327ParserTest {

    @Test
    fun parseRpm_standardFrame() {
        val rpm = Elm327Parser.parsePidValue(TelemetryParam.RPM, "41 0C 1A F8 >")
        assertEquals(1726f, rpm!!, 0.1f)
    }

    @Test
    fun parseRpm_noisyBusInitAndEchoAndColon() {
        val raw = "BUS INIT: ..OK\r\n010C\r\n0: 41 0C 0D 20\r>"
        val rpm = Elm327Parser.parsePidValue(TelemetryParam.RPM, raw)
        assertEquals(840f, rpm!!, 0.1f)
    }

    @Test
    fun parseCoolantAndSpeedAndMap() {
        val coolant = Elm327Parser.parsePidValue(TelemetryParam.COOLANT, "410582\r>")
        assertEquals(90f, coolant!!, 0.1f)

        val speed = Elm327Parser.parsePidValue(TelemetryParam.SPEED, "41 0D 3C")
        assertEquals(60f, speed!!, 0.1f)

        val map = Elm327Parser.parsePidValue(TelemetryParam.MAP, "41 0B 26")
        assertEquals(38f, map!!, 0.1f)
    }

    @Test
    fun parseVoltageAndFuelTrimAndO2() {
        val voltage = Elm327Parser.parsePidValue(TelemetryParam.VOLTAGE, "14.2V\r>")
        assertEquals(14.2f, voltage!!, 0.01f)

        val stft = Elm327Parser.parsePidValue(TelemetryParam.STFT, "41 06 88")
        assertEquals(6.25f, stft!!, 0.1f)

        val o2 = Elm327Parser.parsePidValue(TelemetryParam.O2_B1S1, "41 14 96 FF")
        assertEquals(0.75f, o2!!, 0.01f)
    }

    @Test
    fun parseSupportedPids0100() {
        val supported = Elm327Parser.parseSupportedPids0100("41 00 BE 3F A8 13")
        assertTrue(supported.contains("05"))
        assertTrue(supported.contains("0B"))
        assertTrue(supported.contains("0C"))
        assertTrue(supported.contains("0D"))
        assertTrue(supported.contains("11"))
    }

    @Test
    fun parseNegativeResponse7F() {
        val neg = Elm327Parser.parseNegativeResponse("7F 04 22")
        assertNotNull(neg)
        assertEquals("04", neg!!.serviceHex)
        assertEquals("22", neg.nrcHex)
    }

    @Test
    fun parseDtcCodes_mode03AndCanCountByteAndKwp58() {
        val kwpDtcs = Elm327Parser.parseDtcCodes("43 01 34 03 00 00 00", "43")
        assertEquals(listOf("P0134", "P0300"), kwpDtcs)

        val canDtcs = Elm327Parser.parseDtcCodes("43 02 01 71 04 20", "43")
        assertEquals(listOf("P0171", "P0420"), canDtcs)

        val networkDtcs = Elm327Parser.parseDtcCodes("47 C1 00 40 35", "47")
        assertEquals(listOf("U0100", "C0035"), networkDtcs)

        val kwp18Dtcs = Elm327Parser.parseDtcCodes("58 02 01 34 A0 03 00 E0", "58")
        assertEquals(listOf("P0134", "P0300"), kwp18Dtcs)
    }

    @Test
    fun parseDtcCodes_noDataReturnsEmpty() {
        assertTrue(Elm327Parser.parseDtcCodes("NO DATA", "43").isEmpty())
    }

    @Test
    fun parseKwpSessionAndDataAndInitAddress() {
        assertEquals("10", Elm327Parser.extractInitAddressByte("8110F1"))
        assertEquals("11", Elm327Parser.extractInitAddressByte("8011F1"))
        assertEquals("33", Elm327Parser.extractInitAddressByte("C133F1"))
        assertEquals(null, Elm327Parser.extractInitAddressByte("7E0"))

        assertTrue(Elm327Parser.isValidKwpSessionResponse("50 81"))
        assertTrue(Elm327Parser.isValidKwpSessionResponse("50 C0"))
        assertTrue(Elm327Parser.isValidKwpSessionResponse("5A 80 01 02"))
        assertTrue(Elm327Parser.isValidKwpSessionResponse("C1 EF 8F"))
        assertFalse(Elm327Parser.isValidKwpSessionResponse("7F 10 12"))
        assertFalse(Elm327Parser.isValidKwpSessionResponse("NO DATA"))

        assertTrue(Elm327Parser.isValidKwpDataResponse("61 01 0D 20"))
        assertTrue(Elm327Parser.isValidKwpDataResponse("61021B09"))
        // Real SSAT 2101 replies captured on ATSP5 / 8111F1 with ELM327 v2.1 (running + ignition ON)
        assertTrue(Elm327Parser.isValidKwpDataResponse("5C BD 15000016474D01E70F841279007403 2D0000 A2D8"))
        assertTrue(Elm327Parser.isValidKwpDataResponse("5C 3D 16 00 00 00 FF 00 B0 00 00 00 00 B3 96 EC 11 00 00 00 9A 09 00 81 01 7A 03 00 7A E1 03 00 10"))
        assertFalse(Elm327Parser.isValidKwpDataResponse("61 01"))
        assertFalse(Elm327Parser.isValidKwpDataResponse("7F 21 12"))

        // Real SSAT 1800FF00 replies (with and without ATH1 headers)
        assertEquals(listOf("P1661"), Elm327Parser.parseDtcCodes("58011661E1", "58"))
        assertEquals(listOf("P1661"), Elm327Parser.parseDtcCodes("85 F1 11 58 01 16 61 E1 38", "58"))

        // Real SSAT 1A80 ECU identification frame
        val raw1A80 = "80 F1 11 73 5A 80 FF FF FF FF FF FF FF FF FF FF FF FF FF FF 49 34 41 31 31 31 32 30 2D 2D 2D 2D 4B 48 2D 48 34 33 4D 2D 31 2D 31 32 FF FF FF FF"
        assertEquals("I4A11120----KH-H43M-1-12", Elm327Parser.parseKwpEcuId1A80(raw1A80))

        // Live byte matrix helpers
        val offBytes = Elm327Parser.parseHexBytes("5C 3D 16 00 00 00 FF 00 B0 00 00 00 00 B3 96 EC 11 00 00 00 9A 09 00 81 01 7A 03 00 7A E1 03 00 10")
        assertEquals(33, offBytes.size)
        assertEquals(0x5C, offBytes.first())
        assertEquals(0x10, offBytes.last())

        assertEquals(listOf(0x20, 0x0C), Elm327Parser.parse2102DataBytes("61 02 20 0C"))
        assertEquals(listOf(0x20, 0x0C), Elm327Parser.parse2102DataBytes("94 F1 11 61 02 20 0C 6F"))

        // Real SSAT ATH1/ATS1 2101 frame (strips "80 F1 11 5C 61 01" header and trailing "EA" checksum)
        val realAth1Frame2101 = "80 F1 11 5C 61 01 79 3D 58 9D 77 89 16 00 00 16 D4 00 00 80 2D 00 00 7A 00 00 00 78 03 FF 00 57 00 00 00 B0 B0 B0 B0 00 00 00 00 00 00 00 00 00 73 00 C5 F0 00 00 74 9A EC 11 14 EE 84 00 00 00 00 9A 09 00 84 01 83 03 00 7A E1 03 00 00 00 00 00 00 01 81 EA"
        assertTrue(Elm327Parser.isValidKwpDataResponse(realAth1Frame2101))
        val ath1Payload = Elm327Parser.parseKwp2101PayloadBytes(realAth1Frame2101)
        assertEquals(78, ath1Payload.size)
        assertEquals(0x79, ath1Payload.first())
        assertEquals(0x3D, ath1Payload[1])
        assertEquals(0x81, ath1Payload.last())

        // Legacy ATH0 fallback keeps all bytes when 61 01 prefix was stripped by adapter
        val legacyPayload = Elm327Parser.parseKwp2101PayloadBytes("5C 3D 16 00 00 00 FF 00 B0 00 00 00 00 B3 96 EC 11 00 00 00 9A 09 00 81 01 7A 03 00 7A E1 03 00 10")
        assertEquals(33, legacyPayload.size)
        assertEquals(0x5C, legacyPayload.first())
        assertEquals(0x10, legacyPayload.last())

        // Safe KWP 14FF00 -> 54 clear validation (ignores unrelated checksum 0x54)
        assertTrue(Elm327Parser.isValidKwpClearResponse("83 F1 11 54 FF 00 88"))
        assertTrue(Elm327Parser.isValidKwpClearResponse("54 FF 00"))
        assertFalse(Elm327Parser.isValidKwpClearResponse("82 F1 11 50 81 54"))
        assertFalse(Elm327Parser.isValidKwpClearResponse("85 F1 11 58 01 16 61 E1 38"))
        assertFalse(Elm327Parser.isValidKwpClearResponse("83 F1 11 7F 14 22 25"))

        // Real 90-byte SSAT running frame (Curr: 13.5V, 1332 RPM, 92C coolant, 898 target idle)
        val ssatCurr90 = Elm327Parser.parseKwp2101PayloadBytes(
            "84 BD 60 98 78 88 15 00 1F 16 3D F3 01 DC 0D 0E 12 79 00 34 05 82 03 FF 00 A3 00 00 00 96 96 96 96 9F 02 98 02 9F 02 9E 02 DF 02 50 00 01 D8 08 37 13 73 00 C5 F0 DE 00 EA 30 00 00 14 EE 2F 00 00 00 00 9A 09 00 2F 04 1B 03 00 7A E1 03 00 00 00 00 00 00 00 00 01 00 01 81",
        )
        assertEquals(90, ssatCurr90.size)
        val decodedCurr = Elm327Parser.decodeSsat2101Bytes(ssatCurr90)
        assertNotNull(decodedCurr)
        assertEquals(1332f, decodedCurr!!.values[TelemetryParam.RPM]!!, 0.1f)
        assertEquals(898, decodedCurr.targetIdleRpm)
        assertEquals(true, decodedCurr.engineRunning)
        assertEquals(92f, decodedCurr.values[TelemetryParam.COOLANT]!!, 0.1f)
        assertEquals(56f, decodedCurr.values[TelemetryParam.INTAKE_TEMP]!!, 0.1f)
        assertEquals(0f, decodedCurr.values[TelemetryParam.THROTTLE]!!, 0.1f)
        assertEquals(31f, decodedCurr.values[TelemetryParam.LOAD]!!, 0.1f)
        assertEquals(35.25f, decodedCurr.values[TelemetryParam.MAP]!!, 0.1f)

        // Real 90-byte SSAT baseline frame reconstructed from DIFF (2081 RPM, 90C coolant, 6% TPS)
        val ssatBase90 = ssatCurr90.toMutableList().apply {
            this[0] = 0x82; this[2] = 0x61; this[7] = 0x06; this[8] = 0x25
            this[19] = 0x21; this[20] = 0x08; this[21] = 0x84; this[62] = 0x51
        }
        val decodedBase = Elm327Parser.decodeSsat2101Bytes(ssatBase90)
        assertNotNull(decodedBase)
        assertEquals(2081f, decodedBase!!.values[TelemetryParam.RPM]!!, 0.1f)
        assertEquals(900, decodedBase.targetIdleRpm)
        assertEquals(90f, decodedBase.values[TelemetryParam.COOLANT]!!, 0.1f)
        assertEquals(6f, decodedBase.values[TelemetryParam.THROTTLE]!!, 0.1f)
        assertEquals(60.75f, decodedBase.values[TelemetryParam.MAP]!!, 0.1f)

        // Real engine-OFF ATH1 frame (0 RPM, 81C coolant, 888 target idle)
        val decodedOff = Elm327Parser.decodeSsat2101Bytes(ath1Payload)
        assertNotNull(decodedOff)
        assertEquals(0f, decodedOff!!.values[TelemetryParam.RPM]!!, 0.1f)
        assertEquals(888, decodedOff.targetIdleRpm)
        assertEquals(false, decodedOff.engineRunning)
        assertEquals(81f, decodedOff.values[TelemetryParam.COOLANT]!!, 0.1f)
    }

    @Test
    fun allIranianEcus_haveValidHeadersAndNoReversedInitCommands() {
        val hexRegex = Regex("^[0-9A-F]{3}$|^[0-9A-F]{6}$")
        val ssat = IranianEcuCatalog.findById("ssat_ecu")
        assertEquals(EcuProtocol.KWP_FAST, ssat.protocol)
        assertEquals("8111F1", ssat.customHeader)
        assertEquals("8111F1", ssat.headerCandidates.first())
        assertTrue(ssat.fallbackProtocols.contains(EcuProtocol.CAN_11_500))
        assertTrue(ssat.useKwpDtcFallback)
        assertEquals(null, ssat.wakeupCommand)
        assertTrue(ssat.headerCandidates.contains("8112F1"))
        assertTrue(ssat.headerCandidates.contains("8010F1"))

        IranianEcuCatalog.allEcus.forEach { ecu ->
            assertFalse("ECU ${ecu.id} must not put ATSP after ATSH in initCommands", ecu.initCommands.any { it.startsWith("ATSP") })
            ecu.headerCandidates.forEach { hdr ->
                assertTrue("Invalid header $hdr on ECU ${ecu.id}", hexRegex.matches(hdr))
            }
            ecu.customHeader?.let { hdr ->
                assertTrue("Invalid customHeader $hdr on ECU ${ecu.id}", hexRegex.matches(hdr))
            }
        }
    }
}
