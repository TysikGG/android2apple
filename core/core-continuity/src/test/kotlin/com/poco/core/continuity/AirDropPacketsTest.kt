package com.poco.core.continuity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AirDropPacketsTest {
    @Test
    fun buildV3WithCustomTagHasExactLayout() {
        val tag = byteArrayOf(0x11, 0x22, 0x33)
        val pkt = AirDropPackets.buildV3(tag)
        assertEquals(20, pkt.size)
        assertEquals(0x05.toByte(), pkt[0])
        assertEquals(0x12.toByte(), pkt[1])
        assertEquals(0x40.toByte(), pkt[2])
        assertEquals(0x11.toByte(), pkt[3])
        assertEquals(0x22.toByte(), pkt[4])
        assertEquals(0x33.toByte(), pkt[5])
        // 4 zero bytes at 6..9
        assertArrayEquals(ByteArray(4), pkt.copyOfRange(6, 10))
        // Version byte 0x03 at index 10
        assertEquals(0x03.toByte(), pkt[10])
        // Trailing 9 zero bytes at 11..19 (8 hashes + 0x00)
        assertArrayEquals(ByteArray(9), pkt.copyOfRange(11, 20))
    }

    @Test
    fun buildV3WithLongerTagUsesFirstThreeBytes() {
        val tag = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte())
        val pkt = AirDropPackets.buildV3(tag)
        assertEquals(20, pkt.size)
        assertEquals(0xAA.toByte(), pkt[3])
        assertEquals(0xBB.toByte(), pkt[4])
        assertEquals(0xCC.toByte(), pkt[5])
    }

    @Test
    fun buildV3WithShortOrNullTagGeneratesRandomTag() {
        val shortSamples = (0 until 16).map {
            AirDropPackets.buildV3(byteArrayOf(0x01, 0x02)).copyOfRange(3, 6).toHexString()
        }.toSet()
        assertTrue("Expected random tags for short input, got $shortSamples", shortSamples.size > 1)

        val nullSamples = (0 until 16).map {
            AirDropPackets.buildV3(null).copyOfRange(3, 6).toHexString()
        }.toSet()
        assertTrue("Expected random tags for null input, got $nullSamples", nullSamples.size > 1)
    }

    @Test
    fun buildV2HasExactDeterministicLayout() {
        val pkt1 = AirDropPackets.buildV2()
        val pkt2 = AirDropPackets.buildV2()
        assertEquals(20, pkt1.size)
        assertArrayEquals(pkt1, pkt2)
        assertEquals(0x05.toByte(), pkt1[0])
        assertEquals(0x12.toByte(), pkt1[1])
        assertArrayEquals(ByteArray(8), pkt1.copyOfRange(2, 10))
        assertEquals(0x02.toByte(), pkt1[10])
        assertArrayEquals(ByteArray(9), pkt1.copyOfRange(11, 20))
    }

    @Test
    fun buildV1HasExactDeterministicLayout() {
        val pkt1 = AirDropPackets.buildV1()
        val pkt2 = AirDropPackets.buildV1()
        assertEquals(20, pkt1.size)
        assertArrayEquals(pkt1, pkt2)
        assertEquals(0x05.toByte(), pkt1[0])
        assertEquals(0x12.toByte(), pkt1[1])
        assertArrayEquals(ByteArray(8), pkt1.copyOfRange(2, 10))
        assertEquals(0x01.toByte(), pkt1[10])
        assertArrayEquals(ByteArray(9), pkt1.copyOfRange(11, 20))
    }

    @Test
    fun v1AndV2DifferOnlyAtVersionByte() {
        val v1 = AirDropPackets.buildV1()
        val v2 = AirDropPackets.buildV2()
        assertFalse(v1.contentEquals(v2))
        for (i in v1.indices) {
            if (i == 10) {
                assertEquals(0x01.toByte(), v1[i])
                assertEquals(0x02.toByte(), v2[i])
            } else {
                assertEquals("byte $i should match", v1[i], v2[i])
            }
        }
    }

    @Test
    fun allAirDropVersionsFitIn31ByteLegacyAdWithFlagsAndTxPower() {
        val packets = listOf(
            AirDropPackets.buildV1(),
            AirDropPackets.buildV2(),
            AirDropPackets.buildV3(byteArrayOf(1, 2, 3)),
        )
        for (pkt in packets) {
            val ad = AdDataBuilder.buildAdData(
                companyId = ContinuityConstants.APPLE_COMPANY_ID,
                payload = pkt,
                includeFlagsAd = true,
                includeTxPowerAd = true,
                txPowerDbm = 14,
            )
            // Flags(3) + Tx(3) + Mfg(1+1+2+20=24) = 30 <= 31
            assertEquals(30, ad.size)
            assertTrue(ad.size <= 31)
        }
    }
}
