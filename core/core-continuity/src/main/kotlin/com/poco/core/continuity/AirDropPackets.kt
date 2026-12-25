package com.poco.core.continuity

import java.security.SecureRandom

/**
 * Apple Continuity AirDrop BLE wake-up payloads (Company ID 0x004C, Type 0x05, Len 0x12).
 */
object AirDropPackets {
    private val random = SecureRandom()

    /** Modern Apple Continuity AirDrop v3 (iOS 17-26 / macOS): 05 12 | 40 <tag:3> | 00*4 | 03 | <hashes:8> | 00 */
    fun buildV3(tagBytes: ByteArray? = null): ByteArray {
        val tag = if (tagBytes != null && tagBytes.size >= 3) {
            tagBytes
        } else {
            ByteArray(3).also { random.nextBytes(it) }
        }
        return byteArrayOf(
            0x05, 0x12,
            0x40, tag[0], tag[1], tag[2],
            0x00, 0x00, 0x00, 0x00,
            0x03,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00,
        )
    }

    /** Continuity AirDrop v2 shape: 05 12 | 00*8 | 02 | <hashes:8> | 00 */
    fun buildV2(): ByteArray = byteArrayOf(
        0x05, 0x12,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x02,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00,
    )

    /** Legacy Continuity AirDrop v1 fallback: 05 12 | 00*8 | 01 | <hashes:8> | 00 */
    fun buildV1(): ByteArray = byteArrayOf(
        0x05, 0x12,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x01,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00,
    )
}
