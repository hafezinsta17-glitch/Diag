package com.example

import com.example.data.bluetooth.Elm327Parser
import com.example.model.TelemetryParam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Elm327ParserTest {

    @Test
    fun parseRpm_standardFrame() {
        val rpm = Elm327Parser.parsePidValue(TelemetryParam.RPM, "41 0C 1A F8 >")
        assertEquals(1726f, rpm!!, 0.1f)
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
    fun parseDtcCodes_mode03AndCanCountByte() {
        val kwpDtcs = Elm327Parser.parseDtcCodes("43 01 34 03 00 00 00", "43")
        assertEquals(listOf("P0134", "P0300"), kwpDtcs)

        val canDtcs = Elm327Parser.parseDtcCodes("43 02 01 71 04 20", "43")
        assertEquals(listOf("P0171", "P0420"), canDtcs)

        val networkDtcs = Elm327Parser.parseDtcCodes("47 C1 00 40 35", "47")
        assertEquals(listOf("U0100", "C0035"), networkDtcs)
    }

    @Test
    fun parseDtcCodes_noDataReturnsEmpty() {
        assertTrue(Elm327Parser.parseDtcCodes("NO DATA", "43").isEmpty())
    }
}
