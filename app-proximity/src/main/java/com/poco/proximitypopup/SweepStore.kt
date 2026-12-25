package com.poco.proximitypopup

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

enum class SweepSpace(
    val id: String,
    val title: String,
    val subtitle: String,
    val total: Int,
) {
    NEARBY_0F_ACTION(
        id = "0f_action",
        title = "0x0F Action (256)",
        subtitle = "flags=0xC0, action=0x00..0xFF",
        total = 256,
    ),
    NEARBY_0F_FLAGS_X_ACTION(
        id = "0f_flags_action",
        title = "0x0F Flags×Act (2048)",
        subtitle = "8 флагов (C0,C1,80,40,20,10,04,00) × 0x00..0xFF",
        total = 8 * 256,
    ),
    NEARBY_0F_ALL_16BIT(
        id = "0f_all16",
        title = "0x0F ВСЕ 16 бит (65536)",
        subtitle = "flags=0x00..0xFF × action=0x00..0xFF",
        total = 65536,
    ),
    AUDIO_07_MODELS(
        id = "07_models",
        title = "0x07 Модели xx20 (256)",
        subtitle = "modelHi=0x00..0xFF, modelLo=0x20 (все наушники Apple)",
        total = 256,
    ),
    AUDIO_07_STATUS(
        id = "07_status",
        title = "0x07 Status (256)",
        subtitle = "status=0x00..0xFF (AirPods Pro 0x0E20)",
        total = 256,
    ),
    AUDIO_07_PREFIX(
        id = "07_prefix",
        title = "0x07 Prefix (256)",
        subtitle = "prefix=0x00..0xFF (AirPods Pro 0x0E20)",
        total = 256,
    ),
    TOP_LEVEL_TYPE(
        id = "top_type",
        title = "Тип 0x00..0xFF (256)",
        subtitle = "Верхнеуровневый байт Continuity TT 05 C0 01 ...",
        total = 256,
    ),
    ;

    companion object {
        val KEY_FLAGS = intArrayOf(0xC0, 0xC1, 0x80, 0x40, 0x20, 0x10, 0x04, 0x00)

        fun fromId(id: String?): SweepSpace =
            entries.firstOrNull { it.id == id } ?: NEARBY_0F_ACTION
    }
}

data class SweepCandidate(
    val space: SweepSpace,
    val index: Int,
    val label: String,
    val payload: ByteArray,
    val connectable: Boolean,
    val previewHex: String,
)

data class SweepHit(
    val number: Int,
    val spaceId: String,
    val index: Int,
    val label: String,
    val payloadHex: String,
    val connectable: Boolean,
    val timestampMs: Long,
)

data class SpaceProgress(
    val index: Int = 0,
    val yesCount: Int = 0,
    val noCount: Int = 0,
)

object SweepStore {
    private const val PREFS_NAME = "sweep_progress_v1"
    private const val KEY_ACTIVE_SPACE = "active_space"
    private const val KEY_HITS = "hits_json"
    private const val KEY_NEXT_HIT_NUM = "next_hit_num"

    private val random = SecureRandom()

    fun buildCandidate(space: SweepSpace, rawIndex: Int): SweepCandidate {
        val idx = rawIndex.coerceIn(0, space.total - 1)
        val tag = ByteArray(3).also { random.nextBytes(it) }
        return when (space) {
            SweepSpace.NEARBY_0F_ACTION -> {
                val flags = 0xC0
                val action = idx and 0xFF
                val payload = byteArrayOf(
                    0x0F, 0x05, flags.toByte(), action.toByte(),
                    tag[0], tag[1], tag[2],
                    0x10, 0x02, 0x0B, 0x0C,
                )
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x0F act=0x${action.hex2()} (flags=0xC0)",
                    payload = payload,
                    connectable = true,
                    previewHex = "4C 00 0F 05 C0 ${action.hex2()} XX YY ZZ 10 02 0B 0C",
                )
            }

            SweepSpace.NEARBY_0F_FLAGS_X_ACTION -> {
                val flags = SweepSpace.KEY_FLAGS[(idx / 256).coerceIn(0, SweepSpace.KEY_FLAGS.lastIndex)]
                val action = idx % 256
                val payload = byteArrayOf(
                    0x0F, 0x05, flags.toByte(), action.toByte(),
                    tag[0], tag[1], tag[2],
                    0x10, 0x02, 0x0B, 0x0C,
                )
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x0F fl=0x${flags.hex2()} act=0x${action.hex2()}",
                    payload = payload,
                    connectable = true,
                    previewHex = "4C 00 0F 05 ${flags.hex2()} ${action.hex2()} XX YY ZZ 10 02 0B 0C",
                )
            }

            SweepSpace.NEARBY_0F_ALL_16BIT -> {
                val flags = (idx shr 8) and 0xFF
                val action = idx and 0xFF
                val payload = byteArrayOf(
                    0x0F, 0x05, flags.toByte(), action.toByte(),
                    tag[0], tag[1], tag[2],
                    0x10, 0x02, 0x0B, 0x0C,
                )
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x0F fl=0x${flags.hex2()} act=0x${action.hex2()}",
                    payload = payload,
                    connectable = true,
                    previewHex = "4C 00 0F 05 ${flags.hex2()} ${action.hex2()} XX YY ZZ 10 02 0B 0C",
                )
            }

            SweepSpace.AUDIO_07_MODELS -> {
                val hi = idx and 0xFF
                val payload = build07(prefix = 0x07, modelHi = hi, modelLo = 0x20, status = 0x75)
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x07 model=0x${hi.hex2()}20",
                    payload = payload,
                    connectable = false,
                    previewHex = "4C 00 07 19 07 ${hi.hex2()} 20 75 AA 30 01 00 00 [16 rnd]",
                )
            }

            SweepSpace.AUDIO_07_STATUS -> {
                val status = idx and 0xFF
                val payload = build07(prefix = 0x07, modelHi = 0x0E, modelLo = 0x20, status = status)
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x07 status=0x${status.hex2()} (0x0E20)",
                    payload = payload,
                    connectable = false,
                    previewHex = "4C 00 07 19 07 0E 20 ${status.hex2()} AA 30 01 00 00 [16 rnd]",
                )
            }

            SweepSpace.AUDIO_07_PREFIX -> {
                val prefix = idx and 0xFF
                val payload = build07(prefix = prefix, modelHi = 0x0E, modelLo = 0x20, status = 0x75)
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "0x07 prefix=0x${prefix.hex2()} (0x0E20)",
                    payload = payload,
                    connectable = false,
                    previewHex = "4C 00 07 19 ${prefix.hex2()} 0E 20 75 AA 30 01 00 00 [16 rnd]",
                )
            }

            SweepSpace.TOP_LEVEL_TYPE -> {
                val type = idx and 0xFF
                val payload = byteArrayOf(
                    type.toByte(), 0x05, 0xC0.toByte(), 0x01,
                    tag[0], tag[1], tag[2],
                )
                SweepCandidate(
                    space = space,
                    index = idx,
                    label = "TYPE=0x${type.hex2()} (05 C0 01)",
                    payload = payload,
                    connectable = true,
                    previewHex = "4C 00 ${type.hex2()} 05 C0 01 XX YY ZZ",
                )
            }
        }
    }

    private fun build07(prefix: Int, modelHi: Int, modelLo: Int, status: Int): ByteArray {
        val tail = ByteArray(16).also { random.nextBytes(it) }
        return ByteArray(27).apply {
            this[0] = 0x07
            this[1] = 0x19
            this[2] = (prefix and 0xFF).toByte()
            this[3] = (modelHi and 0xFF).toByte()
            this[4] = (modelLo and 0xFF).toByte()
            this[5] = (status and 0xFF).toByte()
            this[6] = 0xAA.toByte()
            this[7] = 0x30
            this[8] = 0x01
            this[9] = 0x00
            this[10] = 0x00
            tail.copyInto(this, destinationOffset = 11)
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadActiveSpace(context: Context): SweepSpace =
        SweepSpace.fromId(prefs(context).getString(KEY_ACTIVE_SPACE, null))

    fun saveActiveSpace(context: Context, space: SweepSpace) {
        prefs(context).edit().putString(KEY_ACTIVE_SPACE, space.id).apply()
    }

    fun loadProgress(context: Context, space: SweepSpace): SpaceProgress {
        val p = prefs(context)
        return SpaceProgress(
            index = p.getInt("${space.id}_idx", 0).coerceIn(0, space.total - 1),
            yesCount = p.getInt("${space.id}_yes", 0),
            noCount = p.getInt("${space.id}_no", 0),
        )
    }

    fun saveProgress(context: Context, space: SweepSpace, progress: SpaceProgress) {
        prefs(context).edit()
            .putInt("${space.id}_idx", progress.index.coerceIn(0, space.total - 1))
            .putInt("${space.id}_yes", progress.yesCount)
            .putInt("${space.id}_no", progress.noCount)
            .apply()
    }

    fun loadHits(context: Context): List<SweepHit> {
        val raw = prefs(context).getString(KEY_HITS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SweepHit(
                            number = o.getInt("num"),
                            spaceId = o.getString("space"),
                            index = o.getInt("idx"),
                            label = o.getString("label"),
                            payloadHex = o.getString("hex"),
                            connectable = o.optBoolean("conn", true),
                            timestampMs = o.optLong("ts", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addHit(context: Context, candidate: SweepCandidate): List<SweepHit> {
        val p = prefs(context)
        val num = p.getInt(KEY_NEXT_HIT_NUM, 1)
        val current = loadHits(context).toMutableList()
        val hit = SweepHit(
            number = num,
            spaceId = candidate.space.id,
            index = candidate.index,
            label = candidate.label,
            payloadHex = candidate.payload.joinToString(" ") { (it.toInt() and 0xFF).hex2() },
            connectable = candidate.connectable,
            timestampMs = System.currentTimeMillis(),
        )
        current.add(0, hit)
        saveHitsInternal(p, current, num + 1)
        return current
    }

    fun clearHits(context: Context) {
        prefs(context).edit()
            .remove(KEY_HITS)
            .putInt(KEY_NEXT_HIT_NUM, 1)
            .apply()
    }

    private fun saveHitsInternal(p: android.content.SharedPreferences, hits: List<SweepHit>, nextNum: Int) {
        val arr = JSONArray()
        hits.forEach { h ->
            arr.put(
                JSONObject().apply {
                    put("num", h.number)
                    put("space", h.spaceId)
                    put("idx", h.index)
                    put("label", h.label)
                    put("hex", h.payloadHex)
                    put("conn", h.connectable)
                    put("ts", h.timestampMs)
                },
            )
        }
        p.edit()
            .putString(KEY_HITS, arr.toString())
            .putInt(KEY_NEXT_HIT_NUM, nextNum)
            .apply()
    }

    private fun Int.hex2(): String = (this and 0xFF).toString(16).uppercase().padStart(2, '0')
}
