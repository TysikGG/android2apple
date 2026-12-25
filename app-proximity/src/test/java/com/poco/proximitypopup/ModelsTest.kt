package com.poco.proximitypopup

import com.poco.core.continuity.AdDataBuilder
import com.poco.core.continuity.ContinuityConstants
import com.poco.core.continuity.ProximityPairingPackets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun proximityDeviceModelsHaveUniqueIdsAndValidCategories() {
        val models = ProximityDeviceModel.entries
        assertEquals(25, models.size)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertTrue(models.all { it.label.isNotBlank() })
        assertEquals(11, models.count { it.category == DeviceCategory.AIRPODS })
        assertEquals(14, models.count { it.category == DeviceCategory.BEATS })
        assertTrue(models.all { it.modelIdLow == 0x20.toByte() })
    }

    @Test
    fun proximityDeviceModelFromIdIsCaseInsensitiveWithFallback() {
        for (model in ProximityDeviceModel.entries) {
            assertEquals(model, ProximityDeviceModel.fromId(model.id))
            assertEquals(model, ProximityDeviceModel.fromId(model.id.uppercase()))
        }
        assertEquals(ProximityDeviceModel.AIRPODS_PRO, ProximityDeviceModel.fromId(null))
        assertEquals(ProximityDeviceModel.AIRPODS_PRO, ProximityDeviceModel.fromId(""))
        assertEquals(ProximityDeviceModel.AIRPODS_PRO, ProximityDeviceModel.fromId("unknown_id"))
    }

    @Test
    fun nearbyActionModelsHaveUniqueIdsAndActionBytes() {
        val actions = NearbyActionModel.entries
        assertEquals(actions.size, actions.map { it.id }.toSet().size)
        assertEquals(actions.size, actions.map { it.actionByte }.toSet().size)
        assertTrue(actions.all { it.label.isNotBlank() })

        for (action in actions) {
            assertEquals(action, NearbyActionModel.fromId(action.id))
            assertEquals(action, NearbyActionModel.fromId(action.id.uppercase()))
        }
        assertNull(NearbyActionModel.fromId(null))
        assertNull(NearbyActionModel.fromId("does_not_exist"))
    }

    @Test
    fun continuityBeaconsHaveValidTlvLengthsAndFitInLegacyAd() {
        val beacons = ContinuityBeaconModel.entries
        assertEquals(beacons.size, beacons.map { it.id }.toSet().size)
        for (beacon in beacons) {
            assertTrue("${beacon.id} label must be non-blank", beacon.label.isNotBlank())
            assertTrue("${beacon.id} payload must have >= 2 bytes", beacon.payload.size >= 2)
            assertEquals(
                "${beacon.id} TLV length byte mismatch",
                beacon.payload.size - 2,
                beacon.payload[1].toInt() and 0xFF,
            )
            val ad = AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, beacon.payload)
            assertTrue("${beacon.id} AD frame exceeds 31 bytes (${ad.size})", ad.size <= 31)
            assertNotNull(ContinuityBeaconModel.fromId(beacon.id))
            assertEquals(beacon, ContinuityBeaconModel.fromId(beacon.id.uppercase()))
        }
        assertNull(ContinuityBeaconModel.fromId("nope"))
    }

    @Test
    fun deviceColorPresetsHaveUniqueBytesAndOpaqueAlpha() {
        val colors = DeviceColorPreset.entries
        assertEquals(colors.size, colors.map { it.byteValue }.toSet().size)
        assertTrue(colors.all { it.label.isNotBlank() })
        assertTrue(colors.all { ((it.swatchHex shr 24) and 0xFFL) == 0xFFL })
    }

    @Test
    fun proximityPopupStatesHaveNonEmptyUniqueLabels() {
        val labels = ProximityPopupState.entries.map { it.label }
        assertTrue(labels.all { it.isNotBlank() })
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun defaultBurstConfigProducesValid31ByteAdFrame() {
        val cfg = ProximityBurstConfig()
        val payload = ProximityPairingPackets.buildPayload(
            prefixByte = cfg.prefixByte,
            modelIdHigh = cfg.model.modelIdHigh,
            modelIdLow = cfg.model.modelIdLow,
            statusByte = cfg.statusByte,
            colorByte = cfg.colorByte,
            leftBatteryPct = cfg.leftBatteryPct,
            rightBatteryPct = cfg.rightBatteryPct,
            caseBatteryPct = cfg.caseBatteryPct,
            caseCharging = cfg.caseCharging,
            podsCharging = cfg.podsCharging,
            caseByteOverride = cfg.caseByteOverride,
            lidCounter = 1,
        )
        assertEquals(27, payload.size)
        val ad = AdDataBuilder.buildAdData(ContinuityConstants.APPLE_COMPANY_ID, payload)
        assertEquals(31, ad.size)
    }
}
