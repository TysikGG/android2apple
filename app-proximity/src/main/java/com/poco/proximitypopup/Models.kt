package com.poco.proximitypopup

enum class DeviceCategory(val label: String) {
    AIRPODS("AirPods"),
    BEATS("Beats"),
}

enum class ProximityDeviceModel(
    val id: String,
    val label: String,
    val category: DeviceCategory,
    val modelIdHigh: Byte,
    val modelIdLow: Byte,
    val defaultColor: Byte = 0x00,
) {
    // AirPods
    AIRPODS_1("ap1", "AirPods 1", DeviceCategory.AIRPODS, 0x02, 0x20, 0x00),
    AIRPODS_2("ap2", "AirPods 2", DeviceCategory.AIRPODS, 0x0F, 0x20, 0x00),
    AIRPODS_3("ap3", "AirPods 3", DeviceCategory.AIRPODS, 0x13, 0x20, 0x00),
    AIRPODS_4("ap4", "AirPods 4", DeviceCategory.AIRPODS, 0x19, 0x20, 0x00),
    AIRPODS_4_ANC("ap4_anc", "AirPods 4 ANC", DeviceCategory.AIRPODS, 0x1B, 0x20, 0x00),
    AIRPODS_PRO("pro1", "AirPods Pro", DeviceCategory.AIRPODS, 0x0E, 0x20, 0x00),
    AIRPODS_PRO_2_LIGHTNING("pro2_lightning", "AirPods Pro 2 (Lightning)", DeviceCategory.AIRPODS, 0x14, 0x20, 0x00),
    AIRPODS_PRO_2_USBC("pro2_usbc", "AirPods Pro 2 (USB-C)", DeviceCategory.AIRPODS, 0x24, 0x20, 0x00),
    AIRPODS_PRO_3("pro3", "AirPods Pro 3", DeviceCategory.AIRPODS, 0x27, 0x20, 0x00),
    AIRPODS_MAX("max", "AirPods Max (Lightning)", DeviceCategory.AIRPODS, 0x0A, 0x20, 0x00),
    AIRPODS_MAX_USBC("max_usbc", "AirPods Max (USB-C)", DeviceCategory.AIRPODS, 0x1F, 0x20, 0x00),

    // Beats & Powerbeats
    BEATS_SOLO_3("beats_solo3", "Beats Solo 3", DeviceCategory.BEATS, 0x06, 0x20, 0x01),
    BEATS_SOLO_4("beats_solo4", "Beats Solo 4", DeviceCategory.BEATS, 0x25, 0x20, 0x01),
    BEATS_SOLO_PRO("beats_solopro", "Beats Solo Pro", DeviceCategory.BEATS, 0x0C, 0x20, 0x01),
    BEATS_SOLO_BUDS("beats_solobuds", "Beats Solo Buds", DeviceCategory.BEATS, 0x26, 0x20, 0x01),
    BEATS_STUDIO_3("beats_studio3", "Beats Studio 3", DeviceCategory.BEATS, 0x09, 0x20, 0x01),
    BEATS_STUDIO_PRO("beats_studiopro", "Beats Studio Pro", DeviceCategory.BEATS, 0x17, 0x20, 0x01),
    BEATS_STUDIO_BUDS("beats_studio", "Beats Studio Buds", DeviceCategory.BEATS, 0x11, 0x20, 0x01),
    BEATS_STUDIO_BUDS_PLUS("beats_studio_plus", "Beats Studio Buds+", DeviceCategory.BEATS, 0x16, 0x20, 0x01),
    BEATS_FIT_PRO("beats_fit", "Beats Fit Pro", DeviceCategory.BEATS, 0x12, 0x20, 0x01),
    BEATS_FLEX("beats_flex", "Beats Flex", DeviceCategory.BEATS, 0x10, 0x20, 0x01),
    BEATS_X("beats_x", "BeatsX", DeviceCategory.BEATS, 0x05, 0x20, 0x01),
    POWERBEATS_3("powerbeats3", "Powerbeats 3", DeviceCategory.BEATS, 0x03, 0x20, 0x01),
    POWERBEATS_4("powerbeats4", "Powerbeats 4", DeviceCategory.BEATS, 0x0D, 0x20, 0x01),
    POWERBEATS_PRO("powerbeats_pro", "Powerbeats Pro", DeviceCategory.BEATS, 0x0B, 0x20, 0x01),
    ;

    companion object {
        fun fromId(id: String?): ProximityDeviceModel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AIRPODS_PRO
    }
}

enum class NearbyActionModel(
    val id: String,
    val label: String,
    val actionByte: Byte,
    val flagsByte: Byte = 0xC0.toByte(),
) {
    APPLE_TV_SETUP("atv_setup", "Apple TV · Настройка", 0x01),
    TRANSFER_NUMBER("transfer_num", "Перенос номера", 0x02),
    APPLE_TV_EARLY("atv_early", "Apple TV · Модалка (0x03)", 0x03),
    MOBILE_BACKUP("mobile_backup", "Перенос / Бэкап", 0x04),
    WATCH_SETUP("watch_setup", "Apple Watch · Настройка", 0x05),
    APPLE_TV_PAIR("atv_pair", "Apple TV · Пара", 0x06),
    INTERNET_RELAY("internet_relay", "Internet Relay (0x07)", 0x07),
    WIFI_PASSWORD("wifi_pass", "Пароль Wi-Fi", 0x08),
    IOS_SETUP("ios_setup", "Новый iPhone · Настройка", 0x09),
    REPAIR("repair", "Повторная настройка", 0x0A),
    HOMEPOD_SETUP("homepod_setup", "HomePod · Настройка", 0x0B),
    APPLE_PAY("apple_pay", "Apple Pay", 0x0C),
    HOMEKIT_SETUP("homekit_setup", "HomeKit · Настройка", 0x0D),
    DEVTOOLS_PAIR("devtools_pair", "Xcode · DevTools (0x0E)", 0x0E),
    ICLOUD_SIGNIN("icloud", "Вход в iCloud (0x0F)", 0x0F),
    ENDED_CALL("ended_call", "Звонок завершён (0x10)", 0x10),
    DD_PING("dd_ping", "DD Ping (0x11)", 0x11),
    DD_PONG("dd_pong", "DD Pong (0x12)", 0x12),
    AUTOFILL("autofill", "Автозаполнение (0x13)", 0x13),
    APPLE_ID_CONFIRM("apple_id", "Подтвердить Apple ID (0x14)", 0x14),
    REMOTE_MGMT("remote_mgmt", "Remote Mgmt (0x15)", 0x15),
    AUTOFILL_PONG("autofill_pong", "AutoFill Pong (0x16)", 0x16),
    SOFTWARE_UPDATE("sw_update", "Обновление ПО (0x17)", 0x17),
    APPLE_TV_COLOR("atv_color", "Apple TV · Баланс цвета", 0x1E),
    APPLE_TV_NEW_USER("atv_user", "Apple TV · Новый юзер", 0x20),
    SHARE_AUDIO("share_audio", "Поделиться аудио", 0x21),
    COMPANION_AUTH("companion_auth", "Companion Auth (0x22)", 0x22),
    VISION_PRO_SETUP("vision_pro", "Vision Pro / Ремонт", 0x24),
    APPLE_TV_NETWORK("atv_net", "Apple TV · Сеть", 0x27),
    REMOTE_PAIRING("remote_pair", "Remote Pairing (0x29)", 0x29),
    APPLE_TV_HOMEKIT("atv_homekit", "Apple TV · HomeKit", 0x2B),
    FIELD_DIAG("field_diag", "Field Diagnostics (0x2C)", 0x2C),
    APPLE_ID_SIGNIN_EXT("apple_id_2f", "Apple ID Sign-In (0x2F)", 0x2F),
    MAC_MIGRATE("mac_migrate", "Mac · Миграция (0x30)", 0x30),
    ;

    companion object {
        fun fromId(id: String?): NearbyActionModel? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class ContinuityBeaconModel(
    val id: String,
    val label: String,
    val payload: ByteArray,
    val connectable: Boolean = true,
) {
    FIND_MY_UNPAIRED(
        "findmy_unpaired",
        "Find My · AirTag (0x12)",
        byteArrayOf(0x12, 0x02, 0x00, 0x00),
        connectable = false,
    ),
    FIND_MY_LOST(
        "findmy_lost",
        "Find My · Маяк (0x12)",
        byteArrayOf(
            0x12, 0x19, 0x10,
            0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte(), 0x99.toByte(), 0xAA.toByte(), 0xBB.toByte(),
            0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(), 0x12, 0x34, 0x56, 0x78, 0x9A.toByte(), 0xBC.toByte(),
            0xDE.toByte(), 0x01, 0x00,
        ),
        connectable = false,
    ),
    AIRDROP_BEACON(
        "airdrop",
        "AirDrop (0x05)",
        byteArrayOf(
            0x05, 0x12,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x01, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte(), 0x00,
        ),
        connectable = false,
    ),
    AIRPLAY_TARGET(
        "airplay",
        "AirPlay Target (0x09)",
        byteArrayOf(0x09, 0x06, 0x03, 0x00, 0xC0.toByte(), 0xA8.toByte(), 0x01, 0x01),
        connectable = true,
    ),
    INSTANT_HOTSPOT(
        "hotspot",
        "Instant Hotspot (0x0C)",
        byteArrayOf(
            0x0C, 0x0E, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05,
            0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D,
        ),
        connectable = true,
    ),
    NEARBY_INFO(
        "nearby_info",
        "Nearby Info (0x10)",
        byteArrayOf(0x10, 0x05, 0x01, 0x18, 0x00, 0x00, 0x00),
        connectable = true,
    ),
    ;

    companion object {
        fun fromId(id: String?): ContinuityBeaconModel? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class DeviceColorPreset(
    val label: String,
    val byteValue: Byte,
    val swatchHex: Long,
) {
    WHITE("Белый", 0x00, 0xFFF2F2F7),
    BLACK("Чёрный", 0x01, 0xFF2C2C2E),
    RED("Красный", 0x02, 0xFFFF453A),
    BLUE("Синий", 0x03, 0xFF0A84FF),
    PINK("Розовый", 0x04, 0xFFFF375F),
    GREEN("Зелёный", 0x05, 0xFF30D158),
    SILVER("Серебро", 0x0F, 0xFFAEAEB2),
}

enum class ProximityPopupState(val label: String) {
    IDLE("Готово"),
    BROADCASTING("Отправка…"),
    NO_PERMISSION("Нет разрешения BLE"),
    BT_DISABLED("Bluetooth выключен"),
    UNSUPPORTED("AdvertisingSet не поддерживается"),
    ERROR("Ошибка BLE"),
}

data class ProximityBurstConfig(
    val model: ProximityDeviceModel = ProximityDeviceModel.AIRPODS_PRO,
    val colorByte: Byte = 0x00,
    val leftBatteryPct: Int = 100,
    val rightBatteryPct: Int = 100,
    val caseBatteryPct: Int = 100,
    val caseCharging: Boolean = true,
    val podsCharging: Boolean = true,
    val durationMs: Long = 5000L,
    val prefixByte: Byte = 0x07,
    val statusByte: Byte = 0x75,
    val caseByteOverride: Int? = 0x30,
)
