package com.poco.airdrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun bleWakeStatesHaveNonEmptyUniqueLabels() {
        val labels = BleWakeState.entries.map { it.label }
        assertTrue(labels.all { it.isNotBlank() })
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun awdlPeerDisplayTitlePrefersAirDropName() {
        assertEquals(
            "Test Phone",
            AwdlPeer(mac = "02:11:22:33:44:55", airDropName = "Test Phone").displayTitle,
        )
        assertEquals(
            "Apple · 33:44:55",
            AwdlPeer(mac = "02:11:22:33:44:55", airDropName = "").displayTitle,
        )
        assertEquals(
            "Apple · 33:44:55",
            AwdlPeer(mac = "02:11:22:33:44:55", airDropName = "   ").displayTitle,
        )
    }

    @Test
    fun amsduModeFromIntMapsKnownAndUnknownValues() {
        assertEquals(AmsduMode.OFF, AmsduMode.fromInt(0))
        assertEquals(AmsduMode.SINGLE, AmsduMode.fromInt(1))
        assertEquals(AmsduMode.MULTI, AmsduMode.fromInt(2))
        assertEquals(AmsduMode.OFF, AmsduMode.fromInt(-1))
        assertEquals(AmsduMode.OFF, AmsduMode.fromInt(99))
    }

    @Test
    fun turboProfileFromParamsCoversAllCombinations() {
        for (nss in 0..3) {
            assertEquals(TurboProfile.VHT2, TurboProfile.fromParams(phy = 3, nss = nss))
            assertEquals(TurboProfile.OFDM, TurboProfile.fromParams(phy = 0, nss = nss))
            assertEquals(TurboProfile.OFDM, TurboProfile.fromParams(phy = 1, nss = nss))
            assertEquals(TurboProfile.OFDM, TurboProfile.fromParams(phy = 4, nss = nss))
        }
        assertEquals(TurboProfile.HT1, TurboProfile.fromParams(phy = 2, nss = 1))
        assertEquals(TurboProfile.HT1, TurboProfile.fromParams(phy = 2, nss = 0))
        assertEquals(TurboProfile.HT2, TurboProfile.fromParams(phy = 2, nss = 2))
    }

    @Test
    fun kernelStatusMapsFrequenciesToChannels() {
        assertEquals(6, AirDropKernelStatus(freqMhz = 2437).channel)
        assertEquals(44, AirDropKernelStatus(freqMhz = 5220).channel)
        assertEquals(149, AirDropKernelStatus(freqMhz = 5745).channel)
        assertEquals(5180, AirDropKernelStatus(freqMhz = 5180).channel)
        assertEquals(0, AirDropKernelStatus(freqMhz = 0).channel)
        assertEquals(0, AirDropKernelStatus(freqMhz = -5).channel)
    }

    @Test
    fun kernelStatusTurboProfileDelegatesToFromParams() {
        assertEquals(TurboProfile.VHT2, AirDropKernelStatus(phy = 3, nss = 2).turboProfile)
        assertEquals(TurboProfile.HT2, AirDropKernelStatus(phy = 2, nss = 2).turboProfile)
        assertEquals(TurboProfile.HT1, AirDropKernelStatus(phy = 2, nss = 1).turboProfile)
        assertEquals(TurboProfile.OFDM, AirDropKernelStatus(phy = 0, nss = 1).turboProfile)
    }

    @Test
    fun systemStatusIsRunningTruthTable() {
        for (enabled in listOf(false, true)) {
            for (hasStandalone in listOf(false, true)) {
                for (hasReceive in listOf(false, true)) {
                    val status = SystemStatus(
                        kernel = AirDropKernelStatus(enabled = enabled),
                        standalonePid = if (hasStandalone) "1001" else null,
                        receivePid = if (hasReceive) "1002" else null,
                    )
                    assertEquals(
                        enabled && hasStandalone && hasReceive,
                        status.isRunning,
                    )
                }
            }
        }
    }

    @Test
    fun receivedFileItemMediaDetectionHandlesAllExtensionsAndCases() {
        val images = listOf("a.jpg", "B.JPEG", "c.png", "d.WeBp", "e.heic", "f.GIF")
        val videos = listOf("a.mp4", "B.MOV", "c.mkv", "d.M4V")
        val others = listOf("doc.pdf", "archive.zip", "noext", "fake.jpg.txt", "")

        for (name in images) {
            val item = ReceivedFileItem(name = name, path = "/sdcard/$name", sizeBytes = 10, modifiedMs = 1)
            assertTrue("$name should be image", item.isImage)
            assertFalse("$name should not be video", item.isVideo)
        }
        for (name in videos) {
            val item = ReceivedFileItem(name = name, path = "/sdcard/$name", sizeBytes = 10, modifiedMs = 1)
            assertFalse("$name should not be image", item.isImage)
            assertTrue("$name should be video", item.isVideo)
        }
        for (name in others) {
            val item = ReceivedFileItem(name = name, path = "/sdcard/$name", sizeBytes = 10, modifiedMs = 1)
            assertFalse("$name should not be image", item.isImage)
            assertFalse("$name should not be video", item.isVideo)
        }
    }

    @Test
    fun transferStatesHaveNonEmptyUniqueLabels() {
        val labels = TransferState.entries.map { it.label }
        assertTrue(labels.all { it.isNotBlank() })
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun outgoingTransferGeneratesUniqueIds() {
        val a = OutgoingTransfer(displayName = "a.jpg", sizeBytes = 100, targetLabel = "Peer")
        val b = OutgoingTransfer(displayName = "a.jpg", sizeBytes = 100, targetLabel = "Peer")
        assertNotEquals(a.id, b.id)
        assertEquals(TransferState.QUEUED, a.state)
    }

    @Test
    fun formatFileSizeFormatsAllRanges() {
        assertEquals("0 Б", formatFileSize(-10L))
        assertEquals("0 Б", formatFileSize(0L))
        assertTrue(formatFileSize(512L).endsWith("КБ"))
        assertTrue(formatFileSize(1024L).startsWith("1") && formatFileSize(1024L).endsWith("КБ"))
        assertTrue(formatFileSize(1024L * 1024L).endsWith("МБ"))
        assertTrue(formatFileSize(1024L * 1024L * 1024L).endsWith("ГБ"))
    }
}
