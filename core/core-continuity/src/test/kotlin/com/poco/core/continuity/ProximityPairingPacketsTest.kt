package com.poco.core.continuity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ProximityPairingPacketsTest {
    private val fixedTail = ByteArray(16) { (0xA0 + it).toByte() }

    @Test
    fun buildPayloadWithKnownFieldsMatchesExact27Bytes() {
        val pkt = ProximityPairingPackets.buildPayload(
            prefixByte = 0x07,
            modelIdHigh = 0x0E,
            modelIdLow = 0x20,
            statusByte = 0x75,
            colorByte = 0x01,
            leftBatteryPct = 80,
            rightBatteryPct = 60,
            caseBatteryPct = 50,
            caseCharging = true,
            podsCharging = false,
            caseByteOverride = null,
            lidCounter = 0x42,
            tailBytes = fixedTail,
        )
        assertEquals(27, pkt.size)
        assertEquals(0x07.toByte(), pkt[0])
        assertEquals(0x19.toByte(), pkt[1])
        assertEquals(0x07.toByte(), pkt[2])
        assertEquals(0x0E.toByte(), pkt[3])
        assertEquals(0x20.toByte(), pkt[4])
        assertEquals(0x75.toByte(), pkt[5])
        // left=8 (0x8), right=6 (0x6) -> 0x86
        assertEquals(0x86.toByte(), pkt[6])
        // caseCharging=true (0x04 << 4 = 0x40) | case=5 -> 0x45
        assertEquals(0x45.toByte(), pkt[7])
        assertEquals(0x42.toByte(), pkt[8])
        assertEquals(0x01.toByte(), pkt[9])
        assertEquals(0x00.toByte(), pkt[10])
        assertArrayEquals(fixedTail, pkt.copyOfRange(11, 27))
    }

    @Test
    fun exhaustiveBatteryPercentageRounding0To100AndClamping() {
        for (pct in -20..120) {
            val expectedNibble = (pct.coerceIn(0, 100) / 10f).roundToInt().coerceIn(0, 10)
            val pkt = ProximityPairingPackets.buildPayload(
                prefixByte = 0x07,
                modelIdHigh = 0x0E,
                modelIdLow = 0x20,
                statusByte = 0x75,
                colorByte = 0x00,
                leftBatteryPct = pct,
                rightBatteryPct = 100 - pct,
                caseBatteryPct = pct,
                caseCharging = false,
                podsCharging = false,
                caseByteOverride = null,
                lidCounter = 0,
                tailBytes = fixedTail,
            )
            val expectedRight = ((100 - pct).coerceIn(0, 100) / 10f).roundToInt().coerceIn(0, 10)
            val leftActual = (pkt[6].toInt() shr 4) and 0x0F
            val rightActual = pkt[6].toInt() and 0x0F
            val caseActual = pkt[7].toInt() and 0x0F
            assertEquals("left nibble for pct=$pct", expectedNibble, leftActual)
            assertEquals("right nibble for pct=$pct", expectedRight, rightActual)
            assertEquals("case nibble for pct=$pct", expectedNibble, caseActual)
        }
    }

    @Test
    fun allChargingFlagCombinationsEncodeCorrectHighNibble() {
        val cases = listOf(
            (false to false) to 0x0,
            (false to true) to 0x3,  // bit1 | bit0
            (true to false) to 0x4,  // bit2
            (true to true) to 0x7,   // bit2 | bit1 | bit0
        )
        for ((flags, expectedHigh) in cases) {
            val pkt = ProximityPairingPackets.buildPayload(
                prefixByte = 0x07,
                modelIdHigh = 0x0E,
                modelIdLow = 0x20,
                statusByte = 0x75,
                colorByte = 0x00,
                leftBatteryPct = 100,
                rightBatteryPct = 100,
                caseBatteryPct = 90,
                caseCharging = flags.first,
                podsCharging = flags.second,
                caseByteOverride = null,
                lidCounter = 1,
                tailBytes = fixedTail,
            )
            val actualHigh = (pkt[7].toInt() shr 4) and 0x0F
            assertEquals("caseCharging=${flags.first} podsCharging=${flags.second}", expectedHigh, actualHigh)
            assertEquals(0x09, pkt[7].toInt() and 0x0F)
        }
    }

    @Test
    fun caseByteOverrideIgnoresChargingAndCaseBattery() {
        for (overrideVal in listOf(0x00, 0x30, 0x7F, 0xAA, 0xFF, 0x135)) {
            val pkt = ProximityPairingPackets.buildPayload(
                prefixByte = 0x07,
                modelIdHigh = 0x0E,
                modelIdLow = 0x20,
                statusByte = 0x75,
                colorByte = 0x00,
                leftBatteryPct = 100,
                rightBatteryPct = 100,
                caseBatteryPct = 10,
                caseCharging = true,
                podsCharging = true,
                caseByteOverride = overrideVal,
                lidCounter = 0,
                tailBytes = fixedTail,
            )
            assertEquals((overrideVal and 0xFF).toByte(), pkt[7])
        }
    }

    @Test
    fun lidCounterMasksToSingleByte() {
        for (lid in listOf(-1, 0, 1, 127, 128, 255, 256, 0x1234)) {
            val pkt = ProximityPairingPackets.buildPayload(
                prefixByte = 0x07,
                modelIdHigh = 0x0E,
                modelIdLow = 0x20,
                statusByte = 0x75,
                colorByte = 0x00,
                leftBatteryPct = 50,
                rightBatteryPct = 50,
                caseBatteryPct = 50,
                caseCharging = false,
                podsCharging = false,
                caseByteOverride = null,
                lidCounter = lid,
                tailBytes = fixedTail,
            )
            assertEquals((lid and 0xFF).toByte(), pkt[8])
        }
    }

    @Test
    fun nullOrWrongLengthTailGeneratesRandom16Bytes() {
        val fromNull = (0 until 8).map {
            ProximityPairingPackets.buildPayload(
                0x07, 0x0E, 0x20, 0x75, 0x00, 100, 100, 100,
                caseCharging = false, podsCharging = false, caseByteOverride = null,
                lidCounter = 0, tailBytes = null,
            ).copyOfRange(11, 27).toHexString()
        }.toSet()
        assertTrue(fromNull.size > 1)

        val fromWrongLen = (0 until 8).map {
            ProximityPairingPackets.buildPayload(
                0x07, 0x0E, 0x20, 0x75, 0x00, 100, 100, 100,
                caseCharging = false, podsCharging = false, caseByteOverride = null,
                lidCounter = 0, tailBytes = ByteArray(15),
            ).copyOfRange(11, 27).toHexString()
        }.toSet()
        assertTrue(fromWrongLen.size > 1)
    }

    @Test
    fun wrappedProximityPairingIsExactly31BytesWithNoExtras() {
        val pkt = ProximityPairingPackets.buildPayload(
            0x07, 0x0E, 0x20, 0x75, 0x00, 100, 100, 100,
            caseCharging = true, podsCharging = true, caseByteOverride = 0x30,
            lidCounter = 1, tailBytes = fixedTail,
        )
        val ad = AdDataBuilder.buildAdData(
            companyId = ContinuityConstants.APPLE_COMPANY_ID,
            payload = pkt,
            includeFlagsAd = true,
            includeTxPowerAd = true,
            txPowerDbm = 14,
        )
        assertEquals(31, ad.size)
        assertEquals(30.toByte(), ad[0])
        assertEquals(0xFF.toByte(), ad[1])
        assertEquals(0x4C.toByte(), ad[2])
        assertEquals(0x00.toByte(), ad[3])
    }
}
