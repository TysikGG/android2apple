package com.poco.core.continuity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyActionPacketsTest {
    @Test
    fun buildPayloadWithCustomTagMatchesExactLayout() {
        val tag = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte())
        val pkt = NearbyActionPackets.buildPayload(
            flagsByte = 0xC0.toByte(),
            actionByte = 0x09,
            tagBytes = tag,
        )
        assertArrayEquals(
            byteArrayOf(
                0x0F, 0x05, 0xC0.toByte(), 0x09,
                0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(),
                0x10, 0x02, 0x0B, 0x0C,
            ),
            pkt,
        )
    }

    @Test
    fun buildPayloadWithShortOrNullTagGeneratesRandomBytes() {
        val tagsFromNull = (0 until 16).map {
            NearbyActionPackets.buildPayload(0xC0.toByte(), 0x01, null).copyOfRange(4, 7).toHexString()
        }.toSet()
        assertTrue(tagsFromNull.size > 1)

        val tagsFromShort = (0 until 16).map {
            NearbyActionPackets.buildPayload(0xC0.toByte(), 0x01, byteArrayOf(0x01)).copyOfRange(4, 7).toHexString()
        }.toSet()
        assertTrue(tagsFromShort.size > 1)
    }

    @Test
    fun exhaustiveKeyFlagsByAll256Actions() {
        val keyFlags = intArrayOf(0xC0, 0xC1, 0x80, 0x40, 0x20, 0x10, 0x04, 0x00)
        val fixedTag = byteArrayOf(0x01, 0x02, 0x03)
        for (flags in keyFlags) {
            for (action in 0..255) {
                val pkt = NearbyActionPackets.buildPayload(
                    flagsByte = flags.toByte(),
                    actionByte = action.toByte(),
                    tagBytes = fixedTag,
                )
                assertEquals(11, pkt.size)
                assertEquals(0x0F.toByte(), pkt[0])
                assertEquals(0x05.toByte(), pkt[1])
                assertEquals(flags.toByte(), pkt[2])
                assertEquals(action.toByte(), pkt[3])
                assertArrayEquals(fixedTag, pkt.copyOfRange(4, 7))
                assertArrayEquals(byteArrayOf(0x10, 0x02, 0x0B, 0x0C), pkt.copyOfRange(7, 11))
            }
        }
    }

    @Test
    fun wrappedNearbyActionFitsWithFlagsAndTxPower() {
        val pkt = NearbyActionPackets.buildPayload(0xC0.toByte(), 0x08, byteArrayOf(0x10, 0x20, 0x30))
        val ad = AdDataBuilder.buildAdData(
            companyId = ContinuityConstants.APPLE_COMPANY_ID,
            payload = pkt,
            includeFlagsAd = true,
            includeTxPowerAd = true,
            txPowerDbm = 14,
        )
        // Flags(3) + Tx(3) + Mfg(1+1+2+11=15) = 21 <= 31
        assertEquals(21, ad.size)
    }
}
