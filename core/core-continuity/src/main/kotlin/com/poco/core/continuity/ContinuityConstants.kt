package com.poco.core.continuity

object ContinuityConstants {
    const val APPLE_COMPANY_ID = 0x004C

    const val TYPE_AIRDROP = 0x05
    const val TYPE_PROXIMITY_PAIRING = 0x07
    const val TYPE_AIRPLAY_TARGET = 0x09
    const val TYPE_INSTANT_HOTSPOT = 0x0C
    const val TYPE_NEARBY_ACTION = 0x0F
    const val TYPE_NEARBY_INFO = 0x10
    const val TYPE_FIND_MY = 0x12
}

fun ByteArray.toHexString(): String =
    joinToString(" ") { b -> (b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') }
