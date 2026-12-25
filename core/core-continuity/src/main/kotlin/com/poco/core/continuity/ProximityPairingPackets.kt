package com.poco.core.continuity

import java.security.SecureRandom
import kotlin.math.roundToInt

/**
 * Apple Continuity Proximity Pairing payload (Company ID 0x004C, Type 0x07, Len 0x19).
 */
object ProximityPairingPackets {
    private val random = SecureRandom()

    fun buildPayload(
        prefixByte: Byte,
        modelIdHigh: Byte,
        modelIdLow: Byte,
        statusByte: Byte,
        colorByte: Byte,
        leftBatteryPct: Int,
        rightBatteryPct: Int,
        caseBatteryPct: Int,
        caseCharging: Boolean,
        podsCharging: Boolean,
        caseByteOverride: Int?,
        lidCounter: Int,
        tailBytes: ByteArray? = null,
    ): ByteArray {
        val leftNibble = pctToNibble(leftBatteryPct)
        val rightNibble = pctToNibble(rightBatteryPct)
        val caseNibble = pctToNibble(caseBatteryPct)

        // Byte 6: left pod (high nibble) | right pod (low nibble)
        val podsBatteryByte = ((leftNibble shl 4) or rightNibble).toByte()

        // Byte 7: charging flags (high nibble: bit2=case, bit1=left, bit0=right) | case battery (low nibble)
        val chargeFlags = (if (caseCharging) 0x04 else 0x00) or
            (if (podsCharging) 0x02 or 0x01 else 0x00)
        val caseBatteryByte = caseByteOverride?.let { (it and 0xFF).toByte() }
            ?: (((chargeFlags and 0x07) shl 4) or caseNibble).toByte()

        val tail = if (tailBytes != null && tailBytes.size == 16) {
            tailBytes
        } else {
            ByteArray(16).also { random.nextBytes(it) }
        }

        return ByteArray(27).apply {
            this[0] = ContinuityConstants.TYPE_PROXIMITY_PAIRING.toByte()
            this[1] = 0x19
            this[2] = prefixByte
            this[3] = modelIdHigh
            this[4] = modelIdLow
            this[5] = statusByte
            this[6] = podsBatteryByte
            this[7] = caseBatteryByte
            this[8] = (lidCounter and 0xFF).toByte()
            this[9] = colorByte
            this[10] = 0x00
            tail.copyInto(this, destinationOffset = 11)
        }
    }

    private fun pctToNibble(pct: Int): Int =
        (pct.coerceIn(0, 100) / 10f).roundToInt().coerceIn(0, 10)
}
