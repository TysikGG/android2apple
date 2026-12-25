package com.poco.airdrop

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object HistoryStore {
    private const val PREFS = "poco_airdrop_prefs"
    private const val KEY_OUTGOING = "outgoing_history"
    private const val KEY_PEER_NAMES = "peer_names"
    private const val MAX_ITEMS = 40

    fun loadOutgoing(context: Context): List<OutgoingTransfer> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_OUTGOING, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        OutgoingTransfer(
                            id = o.optString("id"),
                            displayName = o.optString("displayName"),
                            sizeBytes = o.optLong("sizeBytes"),
                            targetLabel = o.optString("targetLabel"),
                            isUrl = o.optBoolean("isUrl"),
                            state = runCatching { TransferState.valueOf(o.optString("state")) }
                                .getOrDefault(TransferState.FAILED),
                            detail = o.optString("detail"),
                            timestampMs = o.optLong("timestampMs"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveOutgoing(context: Context, items: List<OutgoingTransfer>) {
        val arr = JSONArray()
        items.take(MAX_ITEMS).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("displayName", item.displayName)
                    put("sizeBytes", item.sizeBytes)
                    put("targetLabel", item.targetLabel)
                    put("isUrl", item.isUrl)
                    put("state", item.state.name)
                    put("detail", item.detail)
                    put("timestampMs", item.timestampMs)
                },
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_OUTGOING, arr.toString())
            .apply()
    }

    fun loadPeerNames(context: Context): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PEER_NAMES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().lowercase()
                    val v = obj.optString(k).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun savePeerNames(context: Context, names: Map<String, String>) {
        val obj = JSONObject()
        names.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                obj.put(k.lowercase(), v.trim())
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PEER_NAMES, obj.toString())
            .apply()
    }
}
