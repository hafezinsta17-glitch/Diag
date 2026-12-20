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
    fun allIranianEcus_haveValidHeadersAndNoReversedInitCommands() {
        val hexRegex = Regex("^[0-9A-F]{3}$|^[0-9A-F]{6}$")
        val ssat = IranianEcuCatalog.findById("ssat_ecu")
        assertEquals(EcuProtocol.KWP_FAST, ssat.protocol)
        assertTrue(ssat.fallbackProtocols.contains(EcuProtocol.CAN_11_500))
        assertTrue(ssat.useKwpDtcFallback)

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
