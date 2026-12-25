package com.poco.core.continuity

/**
 * Builds legacy 31-byte-capped BLE AD payloads containing Manufacturer Specific Data (0xFF)
 * and optional Flags (0x01) / Tx Power Level (0x0A) structures.
 */
object AdDataBuilder {
    fun buildAdData(
        companyId: Int,
        payload: ByteArray,
        includeTxPowerAd: Boolean = false,
        txPowerDbm: Int = 14,
        includeFlagsAd: Boolean = false,
    ): ByteArray {
        val mfgLen = 1 + 2 + payload.size // 0xFF + companyId(2 LE) + payload
        val extraFlags = if (includeFlagsAd && (mfgLen + 1 + 3) <= 31) 3 else 0
        val extraTx = if (includeTxPowerAd && (mfgLen + 1 + extraFlags + 3) <= 31) 3 else 0
        val out = ByteArray(extraFlags + extraTx + 1 + mfgLen)
        var pos = 0
        if (extraFlags > 0) {
            out[pos++] = 0x02
            out[pos++] = 0x01 // Flags
            out[pos++] = 0x02 // LE General Discoverable
        }
        if (extraTx > 0) {
            out[pos++] = 0x02
            out[pos++] = 0x0A // Tx Power Level
            out[pos++] = txPowerDbm.toByte()
        }
        out[pos++] = mfgLen.toByte()
        out[pos++] = 0xFF.toByte()
        out[pos++] = (companyId and 0xFF).toByte()
        out[pos++] = ((companyId shr 8) and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = pos)
        return out
    }
}
