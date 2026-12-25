package com.poco.core.continuity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuityConstantsTest {
    @Test
    fun appleCompanyIdMatchesBluetoothSig() {
        assertEquals(0x004C, ContinuityConstants.APPLE_COMPANY_ID)
    }

    @Test
    fun continuityTypeConstantsAreUniqueAndMatchSpec() {
        assertEquals(0x05, ContinuityConstants.TYPE_AIRDROP)
        assertEquals(0x07, ContinuityConstants.TYPE_PROXIMITY_PAIRING)
        assertEquals(0x09, ContinuityConstants.TYPE_AIRPLAY_TARGET)
        assertEquals(0x0C, ContinuityConstants.TYPE_INSTANT_HOTSPOT)
        assertEquals(0x0F, ContinuityConstants.TYPE_NEARBY_ACTION)
        assertEquals(0x10, ContinuityConstants.TYPE_NEARBY_INFO)
        assertEquals(0x12, ContinuityConstants.TYPE_FIND_MY)

        val all = listOf(
            ContinuityConstants.TYPE_AIRDROP,
            ContinuityConstants.TYPE_PROXIMITY_PAIRING,
            ContinuityConstants.TYPE_AIRPLAY_TARGET,
            ContinuityConstants.TYPE_INSTANT_HOTSPOT,
            ContinuityConstants.TYPE_NEARBY_ACTION,
            ContinuityConstants.TYPE_NEARBY_INFO,
            ContinuityConstants.TYPE_FIND_MY,
        )
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.all { it in 0x00..0xFF })
    }

    @Test
    fun toHexStringFormatsEmptyAndSingleBytes() {
        assertEquals("", byteArrayOf().toHexString())
        assertEquals("00", byteArrayOf(0x00).toHexString())
        assertEquals("0A", byteArrayOf(0x0A).toHexString())
        assertEquals("7F", byteArrayOf(0x7F).toHexString())
        assertEquals("80", byteArrayOf(0x80.toByte()).toHexString())
        assertEquals("FF", byteArrayOf(0xFF.toByte()).toHexString())
    }

    @Test
    fun toHexStringFormatsFullRange00ToFF() {
        val all = ByteArray(256) { it.toByte() }
        val hex = all.toHexString()
        val tokens = hex.split(" ")
        assertEquals(256, tokens.size)
        for (i in 0..255) {
            assertEquals(String.format("%02X", i), tokens[i])
        }
    }

    @Test
    fun toHexStringMatchesApplePacketPrefix() {
        val sample = byteArrayOf(0x4C, 0x00, 0x05, 0x12, 0x40, 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte())
        assertEquals("4C 00 05 12 40 AB CD EF", sample.toHexString())
    }
}
