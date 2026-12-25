package com.poco.airdrop

import java.util.UUID

enum class BleWakeState(val label: String) {
    OFF("Выкл"),
    ACTIVE_LOW_POWER("Активен (фон)"),
    ACTIVE_HIGH_POWER("Активен (поиск)"),
    NO_PERMISSION("Нет разрешения BLE"),
    BT_DISABLED("Bluetooth выключен"),
    UNSUPPORTED("BLE не поддерживается"),
    ERROR("Ошибка BLE"),
}

data class AwdlPeer(
    val mac: String,
    val ipv6: String = "",
    val uuidName: String = "",
    val rssi: Int? = null,
    val airDropName: String = "",
) {
    val displayTitle: String
        get() = airDropName.ifBlank { "Apple · ${mac.takeLast(8)}" }
}

enum class AmsduMode(val value: Int, val label: String) {
    OFF(0, "Выкл"),
    SINGLE(1, "x1 (wrap)"),
    MULTI(2, "x5 (турбо)"),
    ;

    companion object {
        fun fromInt(v: Int): AmsduMode = entries.firstOrNull { it.value == v } ?: OFF
    }
}

enum class TurboProfile(
    val id: String,
    val label: String,
    val phy: Int,
    val mcs: Int,
    val nss: Int,
    val bw: Int,
) {
    OFDM("ofdm", "OFDM (стаб.)", 0, 7, 1, 2),
    HT1("ht1", "HT MCS7 1×1", 2, 7, 1, 2),
    HT2("ht2", "HT MCS7 2×2", 2, 7, 2, 2),
    VHT2("vht2", "VHT MCS7 2×2", 3, 7, 2, 2),
    ;

    companion object {
        fun fromParams(phy: Int, nss: Int): TurboProfile = when {
            phy == 3 -> VHT2
            phy == 2 && nss == 2 -> HT2
            phy == 2 -> HT1
            else -> OFDM
        }
    }
}

data class AirDropKernelStatus(
    val sysfsPresent: Boolean = false,
    val enabled: Boolean = false,
    val ndiVdev: Int = 0,
    val freqMhz: Int = 0,
    val mac: String = "",
    val txAccepted: Long = 0,
    val txSubmitted: Long = 0,
    val txCompleted: Long = 0,
    val txDropped: Long = 0,
    val txPending: Long = 0,
    val txLastStatus: Int = 0,
    val rxFilterOk: String = "",
    val rateMbps: Int = 24,
    val phy: Int = 0,
    val mcs: Int = 7,
    val nss: Int = 1,
    val bw: Int = 2,
    val amsdu: Int = 0,
    val txAmsdu: Long = 0,
    val raw: String = "",
) {
    val channel: Int
        get() = when (freqMhz) {
            2437 -> 6
            5220 -> 44
            5745 -> 149
            else -> if (freqMhz > 0) freqMhz else 0
        }

    val turboProfile: TurboProfile
        get() = TurboProfile.fromParams(phy, nss)
}

data class SystemStatus(
    val rootAvailable: Boolean = true,
    val kernel: AirDropKernelStatus = AirDropKernelStatus(),
    val owlyBinaryPresent: Boolean = true,
    val standalonePid: String? = null,
    val receivePid: String? = null,
    val awdlIpv6: String = "",
    val wlanMode: Int = -1,
    val peers: List<AwdlPeer> = emptyList(),
    val liveLogTail: List<String> = emptyList(),
    val receiveLogTail: List<String> = emptyList(),
    val lastStatsLine: String = "",
    val senderByFile: Map<String, String> = emptyMap(),
    val discoveredPeerNames: Map<String, String> = emptyMap(),
    val error: String? = null,
) {
    val isRunning: Boolean
        get() = kernel.enabled && standalonePid != null && receivePid != null
}

data class ReceivedFileItem(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val sender: String? = null,
    val isLegacyInbox: Boolean = false,
    val isReadableDirect: Boolean = true,
) {
    val isImage: Boolean
        get() {
            val lower = name.lowercase()
            return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") ||
                lower.endsWith(".heic") || lower.endsWith(".gif")
        }

    val isVideo: Boolean
        get() {
            val lower = name.lowercase()
            return lower.endsWith(".mp4") || lower.endsWith(".mov") ||
                lower.endsWith(".mkv") || lower.endsWith(".m4v")
        }
}

enum class TransferState(val label: String) {
    QUEUED("В очереди"),
    PREPARING("Подготовка…"),
    SENDING("Отправка…"),
    SENT("Отправлено"),
    FAILED("Ошибка"),
}

data class OutgoingTransfer(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val sizeBytes: Long,
    val targetLabel: String,
    val isUrl: Boolean = false,
    val state: TransferState = TransferState.QUEUED,
    val detail: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
)

data class BrowseResponder(
    val raw: String,
    val mac: String = "",
    val name: String = "",
)

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 Б"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f КБ", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.2f МБ", mb)
    return String.format("%.2f ГБ", mb / 1024.0)
}
