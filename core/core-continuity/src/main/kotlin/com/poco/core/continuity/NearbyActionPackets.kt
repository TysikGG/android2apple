package com.poco.core.continuity

import java.security.SecureRandom

/**
 * Apple Continuity Nearby Action payload (Company ID 0x004C, Type 0x0F, Len 0x05).
 */
object NearbyActionPackets {
    private val random = SecureRandom()

    fun buildPayload(
        flagsByte: Byte,
        actionByte: Byte,
        tagBytes: ByteArray? = null,
    ): ByteArray {
        val tag = if (tagBytes != null && tagBytes.size >= 3) {
            tagBytes
        } else {
            ByteArray(3).also { random.nextBytes(it) }
        }
        return byteArrayOf(
            ContinuityConstants.TYPE_NEARBY_ACTION.toByte(),
            0x05,
            flagsByte,
            actionByte,
            tag[0], tag[1], tag[2],
            0x10, 0x02, 0x0B, 0x0C,
        )
    }
}
