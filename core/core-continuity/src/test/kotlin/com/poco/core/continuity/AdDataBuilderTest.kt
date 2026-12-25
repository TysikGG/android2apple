package com.poco.core.continuity

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdDataBuilderTest {
    @Test
    fun buildsMinimalManufacturerDataWithLittleEndianCompanyId() {
        val payload = byteArrayOf(0x05, 0x12, 0x00)
        val ad = AdDataBuilder.buildAdData(
            companyId = ContinuityConstants.APPLE_COMPANY_ID,
            payload = payload,
        )
        assertArrayEquals(
            byteArrayOf(0x06, 0xFF.toByte(), 0x4C, 0x00, 0x05, 0x12, 0x00),
            ad,
        )
    }

    @Test
    fun encodesArbitraryCompanyIdsInLittleEndian() {
        val cases = listOf(
            0x0000 to (0x00 to 0x00),
            0x004C to (0x4C to 0x00),
            0x1234 to (0x34 to 0x12),
            0xABCD to (0xCD to 0xAB),
            0xFFFF to (0xFF to 0xFF),
        )
        for ((companyId, expected) in cases) {
            val ad = AdDataBuilder.buildAdData(companyId, byteArrayOf(0x42))
            assertEquals("low byte for 0x${companyId.toString(16)}", expected.first.toByte(), ad[2])
            assertEquals("high byte for 0x${companyId.toString(16)}", expected.second.toByte(), ad[3])
        }
    }

    @Test
    fun includesFlagsAndTxPowerWhenSpacePermits() {
        val payload = byteArrayOf(0x0F, 0x05, 0xC0.toByte(), 0x09, 0x01, 0x02, 0x03)
        val ad = AdDataBuilder.buildAdData(
            companyId = ContinuityConstants.APPLE_COMPANY_ID,
            payload = payload,
            includeFlagsAd = true,
            includeTxPowerAd = true,
            txPowerDbm = 14,
        )
        // Flags (3) + TxPower (3) + Mfg (1 + 1 + 2 + 7 = 11) = 17
        assertEquals(17, ad.size)
        assertArrayEquals(byteArrayOf(0x02, 0x01, 0x02), ad.copyOfRange(0, 3))
        assertArrayEquals(byteArrayOf(0x02, 0x0A, 14), ad.copyOfRange(3, 6))
        assertEquals(10.toByte(), ad[6])
        assertEquals(0xFF.toByte(), ad[7])
        assertEquals(0x4C.toByte(), ad[8])
        assertEquals(0x00.toByte(), ad[9])
        assertArrayEquals(payload, ad.copyOfRange(10, ad.size))
    }

    @Test
    fun handlesNegativeAndZeroTxPowerDbm() {
        for (tx in listOf(-128, -20, -1, 0, 1, 14, 20, 127)) {
            val ad = AdDataBuilder.buildAdData(
                companyId = ContinuityConstants.APPLE_COMPANY_ID,
                payload = byteArrayOf(0x01),
                includeTxPowerAd = true,
                txPowerDbm = tx,
            )
            assertEquals(0x02.toByte(), ad[0])
            assertEquals(0x0A.toByte(), ad[1])
            assertEquals(tx.toByte(), ad[2])
        }
    }

    @Test
    fun respectsExact31ByteBoundaryForOptionalStructures() {
        // Payload length 21: mfgLen=24, total mfg AD=25 -> fits BOTH flags (+3=28) and tx (+3=31)
        val p21 = ByteArray(21) { it.toByte() }
        val ad21 = AdDataBuilder.buildAdData(0x004C, p21, includeTxPowerAd = true, includeFlagsAd = true)
        assertEquals(31, ad21.size)
        assertEquals(0x01.toByte(), ad21[1])
        assertEquals(0x0A.toByte(), ad21[4])

        // Payload length 22: mfgLen=25, total mfg AD=26 -> fits ONLY flags (+3=29), drops tx
        val p22 = ByteArray(22) { it.toByte() }
        val ad22 = AdDataBuilder.buildAdData(0x004C, p22, includeTxPowerAd = true, includeFlagsAd = true)
        assertEquals(29, ad22.size)
        assertEquals(0x01.toByte(), ad22[1])
        assertEquals(0xFF.toByte(), ad22[4])

        // Payload length 24: mfgLen=27, total mfg AD=28 -> fits ONLY flags (+3=31), drops tx
        val p24 = ByteArray(24) { it.toByte() }
        val ad24 = AdDataBuilder.buildAdData(0x004C, p24, includeTxPowerAd = true, includeFlagsAd = true)
        assertEquals(31, ad24.size)
        assertEquals(0x01.toByte(), ad24[1])
        assertEquals(0xFF.toByte(), ad24[4])

        // Payload length 25: mfgLen=28, total mfg AD=29 -> fits NEITHER flags nor tx
        val p25 = ByteArray(25) { it.toByte() }
        val ad25 = AdDataBuilder.buildAdData(0x004C, p25, includeTxPowerAd = true, includeFlagsAd = true)
        assertEquals(29, ad25.size)
        assertEquals(0xFF.toByte(), ad25[1])

        // Payload length 27: mfgLen=30, total mfg AD=31 -> exact legacy BLE cap, no extras
        val p27 = ByteArray(27) { it.toByte() }
        val ad27 = AdDataBuilder.buildAdData(0x004C, p27, includeTxPowerAd = true, includeFlagsAd = true)
        assertEquals(31, ad27.size)
        assertEquals(0xFF.toByte(), ad27[1])
    }

    @Test
    fun exhaustivePayloadSizes0To27NeverExceed31Bytes() {
        for (size in 0..27) {
            val payload = ByteArray(size) { (it * 7).toByte() }
            val originalCopy = payload.copyOf()
            for (flags in listOf(false, true)) {
                for (tx in listOf(false, true)) {
                    val ad = AdDataBuilder.buildAdData(
                        companyId = ContinuityConstants.APPLE_COMPANY_ID,
                        payload = payload,
                        includeTxPowerAd = tx,
                        includeFlagsAd = flags,
                    )
                    assertTrue(
                        "size=$size flags=$flags tx=$tx produced ${ad.size} bytes",
                        ad.size <= 31,
                    )
                    // Input payload must not be mutated
                    assertArrayEquals(originalCopy, payload)
                    // Payload must be copied verbatim at the tail
                    assertArrayEquals(payload, ad.copyOfRange(ad.size - size, ad.size))
                    // Mfg AD header precedes payload
                    val mfgStart = ad.size - size - 4
                    assertEquals((size + 3).toByte(), ad[mfgStart])
                    assertEquals(0xFF.toByte(), ad[mfgStart + 1])
                    assertEquals(0x4C.toByte(), ad[mfgStart + 2])
                    assertEquals(0x00.toByte(), ad[mfgStart + 3])
                }
            }
        }
    }

    @Test
    fun handlesEmptyPayload() {
        val ad = AdDataBuilder.buildAdData(0x004C, byteArrayOf())
        assertArrayEquals(byteArrayOf(0x03, 0xFF.toByte(), 0x4C, 0x00), ad)
    }
}
