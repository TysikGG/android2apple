package com.poco.proximitypopup

import com.poco.core.continuity.AdDataBuilder
import com.poco.core.continuity.ContinuityConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SweepStoreTest {
    @Test
    fun sweepSpaceFromIdMapsAllSpacesAndFallsBack() {
        for (space in SweepSpace.entries) {
            assertEquals(space, SweepSpace.fromId(space.id))
            assertTrue(space.title.isNotBlank())
            assertTrue(space.subtitle.isNotBlank())
            assertTrue(space.total > 0)
        }
        assertEquals(SweepSpace.NEARBY_0F_ACTION, SweepSpace.fromId(null))
        assertEquals(SweepSpace.NEARBY_0F_ACTION, SweepSpace.fromId("unknown"))
    }

    @Test
    fun exhaustiveNearby0fActionAll256Candidates() {
        for (i in 0 until SweepSpace.NEARBY_0F_ACTION.total) {
            val c = SweepStore.buildCandidate(SweepSpace.NEARBY_0F_ACTION, i)
            assertEquals(i, c.index)
            assertEquals(11, c.payload.size)
            assertEquals(0x0F.toByte(), c.payload[0])
            assertEquals(0x05.toByte(), c.payload[1])
            assertEquals(0xC0.toByte(), c.payload[2])
            assertEquals((i and 0xFF).toByte(), c.payload[3])
            assertTrue(c.connectable)
            assertTrue(c.previewHex.isNotBlank())
            assertTrue(AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, c.payload).size <= 31)
        }
    }

    @Test
    fun exhaustiveNearby0fFlagsByActionAll2048Candidates() {
        val total = SweepSpace.NEARBY_0F_FLAGS_X_ACTION.total
        assertEquals(8 * 256, total)
        for (i in 0 until total) {
            val c = SweepStore.buildCandidate(SweepSpace.NEARBY_0F_FLAGS_X_ACTION, i)
            val expectedFlag = SweepSpace.KEY_FLAGS[i / 256].toByte()
            val expectedAct = (i % 256).toByte()
            assertEquals(i, c.index)
            assertEquals(11, c.payload.size)
            assertEquals(expectedFlag, c.payload[2])
            assertEquals(expectedAct, c.payload[3])
            assertTrue(c.connectable)
        }
    }

    @Test
    fun nearby0fAll16BitCoversBoundaryAndDistributedIndices() {
        val indices = mutableListOf(0, 1, 255, 256, 0x7FFF, 0x8000, 0xC009, 0xFFFE, 0xFFFF)
        for (hi in 0..255 step 17) {
            indices.add((hi shl 8) or (hi xor 0x5A))
        }
        for (i in indices) {
            val c = SweepStore.buildCandidate(SweepSpace.NEARBY_0F_ALL_16BIT, i)
            assertEquals(i, c.index)
            assertEquals(11, c.payload.size)
            assertEquals(((i shr 8) and 0xFF).toByte(), c.payload[2])
            assertEquals((i and 0xFF).toByte(), c.payload[3])
            assertTrue(c.connectable)
            assertTrue(AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, c.payload).size <= 31)
        }
    }

    @Test
    fun exhaustiveAudio07ModelsAll256Candidates() {
        for (i in 0 until 256) {
            val c = SweepStore.buildCandidate(SweepSpace.AUDIO_07_MODELS, i)
            assertEquals(27, c.payload.size)
            assertEquals(0x07.toByte(), c.payload[0])
            assertEquals(0x19.toByte(), c.payload[1])
            assertEquals(0x07.toByte(), c.payload[2])
            assertEquals(i.toByte(), c.payload[3])
            assertEquals(0x20.toByte(), c.payload[4])
            assertEquals(0x75.toByte(), c.payload[5])
            assertFalse(c.connectable)
            assertEquals(31, AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, c.payload).size)
        }
    }

    @Test
    fun exhaustiveAudio07StatusAll256Candidates() {
        for (i in 0 until 256) {
            val c = SweepStore.buildCandidate(SweepSpace.AUDIO_07_STATUS, i)
            assertEquals(27, c.payload.size)
            assertEquals(0x0E.toByte(), c.payload[3])
            assertEquals(0x20.toByte(), c.payload[4])
            assertEquals(i.toByte(), c.payload[5])
            assertFalse(c.connectable)
        }
    }

    @Test
    fun exhaustiveAudio07PrefixAll256Candidates() {
        for (i in 0 until 256) {
            val c = SweepStore.buildCandidate(SweepSpace.AUDIO_07_PREFIX, i)
            assertEquals(27, c.payload.size)
            assertEquals(i.toByte(), c.payload[2])
            assertEquals(0x0E.toByte(), c.payload[3])
            assertEquals(0x20.toByte(), c.payload[4])
            assertFalse(c.connectable)
        }
    }

    @Test
    fun exhaustiveTopLevelTypeAll256Candidates() {
        for (i in 0 until 256) {
            val c = SweepStore.buildCandidate(SweepSpace.TOP_LEVEL_TYPE, i)
            assertEquals(7, c.payload.size)
            assertEquals(i.toByte(), c.payload[0])
            assertEquals(0x05.toByte(), c.payload[1])
            assertEquals(0xC0.toByte(), c.payload[2])
            assertEquals(0x01.toByte(), c.payload[3])
            assertTrue(c.connectable)
            assertTrue(AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, c.payload).size <= 31)
        }
    }

    @Test
    fun outOfRangeIndicesAreClampedToSpaceBounds() {
        for (space in SweepSpace.entries) {
            assertEquals(0, SweepStore.buildCandidate(space, -100).index)
            assertEquals(0, SweepStore.buildCandidate(space, -1).index)
            assertEquals(space.total - 1, SweepStore.buildCandidate(space, space.total).index)
            assertEquals(space.total - 1, SweepStore.buildCandidate(space, space.total + 9999).index)
        }
    }
}
