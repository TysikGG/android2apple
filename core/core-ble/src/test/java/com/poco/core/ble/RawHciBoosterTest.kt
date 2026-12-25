package com.poco.core.ble

import com.poco.core.continuity.AdDataBuilder
import com.poco.core.continuity.AirDropPackets
import com.poco.core.continuity.ContinuityConstants
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RawHciBoosterTest {
    @Test
    fun buildAdDataDelegatesIdenticallyToAdDataBuilder() {
        val payloads = listOf(
            byteArrayOf(0x01, 0x02),
            AirDropPackets.buildV1(),
            AirDropPackets.buildV3(byteArrayOf(0x12, 0x34, 0x56)),
            ByteArray(27) { it.toByte() },
        )
        for (payload in payloads) {
            for (flags in listOf(false, true)) {
                for (tx in listOf(false, true)) {
                    val expected = AdDataBuilder.buildAdData(
                        companyId = ContinuityConstants.APPLE_COMPANY_ID,
                        payload = payload,
                        includeTxPowerAd = tx,
                        txPowerDbm = 14,
                        includeFlagsAd = flags,
                    )
                    val actual = RawHciBooster.buildAdData(
                        companyId = ContinuityConstants.APPLE_COMPANY_ID,
                        payload = payload,
                        includeTxPowerAd = tx,
                        txPowerDbm = 14,
                        includeFlagsAd = flags,
                    )
                    assertArrayEquals(expected, actual)
                }
            }
        }
    }

    @Test
    fun hciProbeAssetIsValidAarch64ElfAndContainsNoPrivatePaths() {
        val asset = File("src/main/assets/hci_probe")
        assertTrue("hci_probe asset must exist at ${asset.absolutePath}", asset.exists())
        val bytes = asset.readBytes()
        assertTrue("hci_probe must be non-empty", bytes.size > 1024)

        // ELF magic: 0x7F 'E' 'L' 'F'
        assertEquals(0x7F.toByte(), bytes[0])
        assertEquals('E'.code.toByte(), bytes[1])
        assertEquals('L'.code.toByte(), bytes[2])
        assertEquals('F'.code.toByte(), bytes[3])
        // ELF64 (class=2) little-endian (data=1)
        assertEquals(2.toByte(), bytes[4])
        assertEquals(1.toByte(), bytes[5])
        // e_machine == EM_AARCH64 (183 = 0x00B7 LE)
        val eMachine = (bytes[18].toInt() and 0xFF) or ((bytes[19].toInt() and 0xFF) shl 8)
        assertEquals(183, eMachine)

        // Regression check: ensure no developer machine paths leak into the prebuilt binary
        val content = bytes.toString(Charsets.ISO_8859_1)
        for (forbidden in listOf("/Users/", "/home/", "C:\\Users\\", "/brain/", ".local/share/")) {
            assertFalse(
                "hci_probe binary must not contain '$forbidden'",
                content.contains(forbidden),
            )
        }
    }
}
