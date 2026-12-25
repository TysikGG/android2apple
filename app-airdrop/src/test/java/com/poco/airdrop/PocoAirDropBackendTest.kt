package com.poco.airdrop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PocoAirDropBackendTest {
    @Test
    fun cleanAppleNameUnescapesUnicodeAndNormalizesSpaces() {
        assertEquals("Test Device", PocoAirDropBackend.cleanAppleName("Test\\u{00A0}Device"))
        assertEquals("Test Device", PocoAirDropBackend.cleanAppleName("Test\\u{202F}Device"))
        assertEquals("Test  Device", PocoAirDropBackend.cleanAppleName("  Test\u00A0\u202FDevice  "))
        assertEquals("Привет", PocoAirDropBackend.cleanAppleName("\\u{041F}\\u{0440}\\u{0438}\\u{0432}\\u{0435}\\u{0442}"))
        assertEquals("", PocoAirDropBackend.cleanAppleName("   "))
    }

    @Test
    fun macFromLinkLocalIpv6ConvertsValidEui64Addresses() {
        assertEquals("02:11:22:33:44:55", PocoAirDropBackend.macFromLinkLocalIpv6("fe80::0011:22ff:fe33:4455"))
        assertEquals("02:11:22:33:44:55", PocoAirDropBackend.macFromLinkLocalIpv6("FE80::0011:22FF:FE33:4455%awdl0"))
        assertEquals("02:11:22:33:44:55", PocoAirDropBackend.macFromLinkLocalIpv6("fe80::11:22ff:fe33:4455/64"))
        assertEquals("00:aa:bb:cc:dd:ee", PocoAirDropBackend.macFromLinkLocalIpv6("fe80::02aa:bbff:fecc:ddee"))
    }

    @Test
    fun macFromLinkLocalIpv6RejectsInvalidInputs() {
        val invalid = listOf(
            "",
            "2001:db8::1",
            "fe80::1",
            "fe80::0011:2233:4455:6677", // not EUI-64 (missing ff:fe)
            "fe80::0011:22ff:fe33",      // too few groups
            "fe80::zzzz:22ff:fe33:4455", // invalid hex
            "not-an-ip",
        )
        for (input in invalid) {
            assertNull("expected null for '$input'", PocoAirDropBackend.macFromLinkLocalIpv6(input))
        }
    }

    @Test
    fun extractPeerNamesFromTextParsesSendingToAndSeenByPatterns() {
        val log = """
            sending to "Peer\u{00A0}Alpha" at [fe80::0011:22ff:fe33:4455%awdl0]:8770
            noise line
            seen by [fe80::02aa:bbff:fecc:ddee%awdl0]
            "Peer Beta" ("DeviceModel") wants to send:
            "Orphan Sender" ("Model") wants to send:
        """.trimIndent()

        val names = PocoAirDropBackend.extractPeerNamesFromText(log)
        assertEquals(2, names.size)
        assertEquals("Peer Alpha", names["02:11:22:33:44:55"])
        assertEquals("Peer Beta", names["00:aa:bb:cc:dd:ee"])
    }

    @Test
    fun extractPeerNamesFromTextHandlesEmptyInput() {
        assertTrue(PocoAirDropBackend.extractPeerNamesFromText("").isEmpty())
    }

    @Test
    fun splitSectionsGroupsLinesByMarker() {
        val stdout = """
            ignored preamble
            ===SYSFS===
            PRESENT=1
            RATE=24
            ===OWLY===
            1
            ===EMPTY===
        """.trimIndent()

        val sections = PocoAirDropBackend.splitSections(stdout)
        assertEquals(listOf("PRESENT=1", "RATE=24"), sections["SYSFS"])
        assertEquals(listOf("1"), sections["OWLY"])
        assertEquals(emptyList<String>(), sections["EMPTY"])
    }

    @Test
    fun parseKernelStatusReturnsAbsentWhenPresentFlagMissing() {
        val absent = PocoAirDropBackend.parseKernelStatus(listOf("PRESENT=0"))
        assertFalse(absent.sysfsPresent)
        assertFalse(absent.enabled)
    }

    @Test
    fun parseKernelStatusParsesAllFieldsCorrectly() {
        val lines = listOf(
            "PRESENT=1",
            "enabled=1 ndi_vdev=2 freq=5220 mac=02:00:00:00:00:01 tx_acc=100 tx_sub=98 tx_cmp=97 tx_drop=2 tx_pend=1 tx_st=0 rx_flt=ok tx_amsdu=12",
            "RATE=54",
            "PHY=3",
            "MCS=7",
            "NSS=2",
            "BW=2",
            "AMSDU=2",
        )
        val status = PocoAirDropBackend.parseKernelStatus(lines)
        assertTrue(status.sysfsPresent)
        assertTrue(status.enabled)
        assertEquals(2, status.ndiVdev)
        assertEquals(5220, status.freqMhz)
        assertEquals(44, status.channel)
        assertEquals("02:00:00:00:00:01", status.mac)
        assertEquals(100L, status.txAccepted)
        assertEquals(98L, status.txSubmitted)
        assertEquals(97L, status.txCompleted)
        assertEquals(2L, status.txDropped)
        assertEquals(1L, status.txPending)
        assertEquals(0, status.txLastStatus)
        assertEquals("ok", status.rxFilterOk)
        assertEquals(54, status.rateMbps)
        assertEquals(3, status.phy)
        assertEquals(7, status.mcs)
        assertEquals(2, status.nss)
        assertEquals(2, status.bw)
        assertEquals(2, status.amsdu)
        assertEquals(12L, status.txAmsdu)
        assertEquals(TurboProfile.VHT2, status.turboProfile)
    }

    @Test
    fun parseSendersFromReceiveLogMapsFilesToSenders() {
        val lines = listOf(
            "\"Sender One\" (\"ModelA\") wants to send:",
            "/sdcard/Download/AirDrop/photo_1.jpg",
            "/data/local/tmp/awdl/inbox/clip.mov",
            "\"Sender Two\" (\"ModelB\") wants to send:",
            "/sdcard/Download/AirDrop/doc.pdf",
        )
        val map = PocoAirDropBackend.parseSendersFromReceiveLog(lines)
        assertEquals("Sender One (ModelA)", map["photo_1.jpg"])
        assertEquals("Sender One (ModelA)", map["clip.mov"])
        assertEquals("Sender Two (ModelB)", map["doc.pdf"])
    }

    @Test
    fun shellQuoteMatchesSingleQuoteEscaping() {
        assertEquals("'hello'\\''world'", PocoAirDropBackend.shellQuote("hello'world"))
    }
}
