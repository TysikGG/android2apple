package com.poco.airdrop

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.OpenableColumns
import com.poco.core.root.ExecResult
import com.poco.core.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PocoAirDropBackend {
    const val DOWNLOAD_DIR = "/sdcard/Download/AirDrop"
    const val LEGACY_INBOX_DIR = "/data/local/tmp/awdl/inbox"
    const val OUTBOX_DIR = "/data/local/tmp/awdl/outbox"
    const val HOME_DIR = "/data/local/tmp/awdl/home"
    const val LIVE_LOG = "/data/local/tmp/awdl/live.log"
    const val RECEIVE_LOG = "/data/local/tmp/awdl/receive.log"
    const val PEERS_FILE = "/data/local/tmp/awdl/peers.txt"
    const val OWLY_BIN = "/data/local/tmp/owly"
    const val DEFAULT_DEVICE_NAME = "POCO-X3-NFC"

    private const val SYSFS_BASE = "/sys/module/wlan/parameters"
    private val scannedPaths = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val PEER_REGEX = Regex(
        """([0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5})\s+\(([^,]+),\s*name="([^"]*)",\s*rssi=Some\((-?\d+)\)\)""",
    )
    private val SENDER_REGEX = Regex("""^"([^"]+)"\s+\("([^"]+)"\)\s+wants to send:""")
    private val SENDING_TO_REGEX = Regex("""sending to\s+"([^"]+)"\s+at\s+\[(fe80::[0-9a-fA-F:]+)""")
    private val SEEN_BY_IPV6_REGEX = Regex("""seen by\s+\[(fe80::[0-9a-fA-F:]+)""")
    private val QUOTED_NAME_REGEX = Regex(""""([^"]+)"""")
    private val IPV6_REGEX = Regex("""inet6\s+(fe80::[0-9a-fA-F:]+/\d+)""")
    private val IPV6_ANY_REGEX = Regex("""(fe80::[0-9a-fA-F:]+)""")
    private val MAC_REGEX = Regex("""([0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5})""")
    private val UNICODE_ESCAPE_REGEX = Regex("""\\u\{([0-9a-fA-F]+)\}""")

    fun cleanAppleName(raw: String): String {
        val unescaped = UNICODE_ESCAPE_REGEX.replace(raw) { m ->
            val cp = m.groupValues[1].toIntOrNull(16) ?: return@replace m.value
            if (cp == 0x00A0 || cp == 0x202F) " " else String(Character.toChars(cp))
        }
        return unescaped.replace('\u00A0', ' ').replace('\u202F', ' ').trim()
    }

    /**
     * Converts an EUI-64 link-local IPv6 address (e.g. fe80::0011:22ff:fe33:4455)
     * back to its Ethernet MAC address (02:11:22:33:44:55).
     */
    fun macFromLinkLocalIpv6(ipv6: String): String? {
        val clean = ipv6.substringBefore('%').substringBefore('/').lowercase().trim()
        if (!clean.startsWith("fe80::")) return null
        val tail = clean.removePrefix("fe80::")
        val groups = tail.split(":").filter { it.isNotEmpty() }
        if (groups.size != 4) return null
        val words = groups.map { it.padStart(4, '0').toIntOrNull(16) ?: return null }
        val bytes = intArrayOf(
            (words[0] shr 8) and 0xFF,
            words[0] and 0xFF,
            (words[1] shr 8) and 0xFF,
            words[1] and 0xFF,
            (words[2] shr 8) and 0xFF,
            words[2] and 0xFF,
            (words[3] shr 8) and 0xFF,
            words[3] and 0xFF,
        )
        if (bytes[3] != 0xFF || bytes[4] != 0xFE) return null
        val b0 = bytes[0] xor 0x02
        return String.format(
            "%02x:%02x:%02x:%02x:%02x:%02x",
            b0, bytes[1], bytes[2], bytes[5], bytes[6], bytes[7],
        )
    }

    fun extractPeerNamesFromText(text: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        var lastSeenMac: String? = null
        for (line in text.lines()) {
            SENDING_TO_REGEX.find(line)?.let { m ->
                val name = cleanAppleName(m.groupValues[1])
                val mac = macFromLinkLocalIpv6(m.groupValues[2])
                if (mac != null && name.isNotEmpty()) out[mac] = name
            }
            SEEN_BY_IPV6_REGEX.find(line)?.let { m ->
                lastSeenMac = macFromLinkLocalIpv6(m.groupValues[1])
            }
            SENDER_REGEX.find(line)?.let { m ->
                val name = cleanAppleName(m.groupValues[1])
                val mac = lastSeenMac
                if (mac != null && name.isNotEmpty()) out[mac] = name
                lastSeenMac = null
            }
        }
        return out
    }

    fun shellQuote(value: String): String = RootShell.shellQuote(value)

    suspend fun runRoot(command: String, timeoutSec: Long = 60L): ExecResult =
        RootShell.runRoot(command, timeoutSec)

    suspend fun fetchStatus(): SystemStatus = withContext(Dispatchers.IO) {
        val script = """
            echo "===SYSFS==="
            if [ -r $SYSFS_BASE/awdl_status ]; then
              echo "PRESENT=1"
              cat $SYSFS_BASE/awdl_status
              echo "RATE=$(cat $SYSFS_BASE/awdl_rate_mbps 2>/dev/null || echo 0)"
              echo "PHY=$(cat $SYSFS_BASE/awdl_phy 2>/dev/null || echo 0)"
              echo "MCS=$(cat $SYSFS_BASE/awdl_mcs 2>/dev/null || echo 7)"
              echo "NSS=$(cat $SYSFS_BASE/awdl_nss 2>/dev/null || echo 1)"
              echo "BW=$(cat $SYSFS_BASE/awdl_bw 2>/dev/null || echo 2)"
              echo "AMSDU=$(cat $SYSFS_BASE/awdl_amsdu 2>/dev/null || echo 0)"
              echo "CON_MODE=$(cat $SYSFS_BASE/con_mode 2>/dev/null || echo -1)"
            else
              echo "PRESENT=0"
            fi
            echo "===OWLY==="
            [ -x $OWLY_BIN ] && echo "1" || echo "0"
            echo "===PIDS==="
            ps -A -o PID,ARGS 2>/dev/null | grep "[o]wly " || true
            echo "===IP==="
            ip -6 addr show awdl0 2>/dev/null || true
            echo "===PEERS==="
            cat $PEERS_FILE 2>/dev/null || true
            echo "===LIVE==="
            tail -n 16 $LIVE_LOG 2>/dev/null || true
            echo "===RECEIVE==="
            tail -n 80 $RECEIVE_LOG 2>/dev/null || true
        """.trimIndent()

        val res = runRoot(script)
        if (res.code == -1) {
            return@withContext SystemStatus(rootAvailable = false, error = "Нет доступа к root (su): ${res.stderr}")
        }

        val sections = splitSections(res.stdout)
        val kernel = parseKernelStatus(sections["SYSFS"].orEmpty())
        val wlanMode = sections["SYSFS"].orEmpty()
            .firstOrNull { it.startsWith("CON_MODE=") }
            ?.substringAfter("=")?.toIntOrNull() ?: -1

        val owlyOk = sections["OWLY"]?.firstOrNull()?.trim() == "1"

        var standalonePid: String? = null
        var receivePid: String? = null
        for (line in sections["PIDS"].orEmpty()) {
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) continue
            if (parts[1].contains("standalone")) standalonePid = parts[0]
            if (parts[1].contains("receive")) receivePid = parts[0]
        }

        val ipv6 = sections["IP"].orEmpty()
            .firstNotNullOfOrNull { IPV6_REGEX.find(it)?.groupValues?.get(1) }
            .orEmpty()

        val liveLines = sections["LIVE"].orEmpty().filter { it.isNotBlank() }
        val recvLines = sections["RECEIVE"].orEmpty().filter { it.isNotBlank() }
        val lastStats = liveLines.lastOrNull { it.contains("STATS ") }.orEmpty()

        val peersByMac = linkedMapOf<String, AwdlPeer>()
        for (mac in sections["PEERS"].orEmpty()) {
            val clean = mac.trim().lowercase()
            if (clean.matches(Regex("[0-9a-f]{2}(?::[0-9a-f]{2}){5}"))) {
                peersByMac[clean] = AwdlPeer(mac = clean)
            }
        }
        val lastPeersLine = liveLines.lastOrNull { it.startsWith("peers:") }.orEmpty()
        for (m in PEER_REGEX.findAll(lastPeersLine)) {
            val mac = m.groupValues[1].lowercase()
            peersByMac[mac] = AwdlPeer(
                mac = mac,
                ipv6 = m.groupValues[2].trim(),
                uuidName = m.groupValues[3].trim(),
                rssi = m.groupValues[4].toIntOrNull(),
            )
        }

        val senderMap = parseSendersFromReceiveLog(recvLines)
        val discoveredNames = extractPeerNamesFromText(recvLines.joinToString("\n"))

        SystemStatus(
            rootAvailable = true,
            kernel = kernel,
            owlyBinaryPresent = owlyOk,
            standalonePid = standalonePid,
            receivePid = receivePid,
            awdlIpv6 = ipv6,
            wlanMode = wlanMode,
            peers = peersByMac.values.sortedByDescending { it.rssi ?: -999 },
            liveLogTail = liveLines.takeLast(8),
            receiveLogTail = recvLines.takeLast(12),
            lastStatsLine = lastStats,
            senderByFile = senderMap,
            discoveredPeerNames = discoveredNames,
        )
    }

    suspend fun startAirDrop(
        channel: Int,
        rateMbps: Int,
        deviceName: String = DEFAULT_DEVICE_NAME,
    ): ExecResult {
        val freq = if (channel == 44) 5220 else 2437
        val safeName = shellQuote(deviceName.ifBlank { DEFAULT_DEVICE_NAME })
        val script = """
            set -e
            if [ ! -r $SYSFS_BASE/awdl_status ]; then
              echo "AWDL_KERNEL_MISSING"
              exit 2
            fi
            if [ ! -x $OWLY_BIN ]; then
              echo "OWLY_MISSING"
              exit 3
            fi
            if [ ! -d /sys/class/net/wlan0 ]; then
              echo 0 > $SYSFS_BASE/con_mode 2>/dev/null || true
              sleep 2
              svc wifi enable 2>/dev/null || true
              for i in 1 2 3 4 5 6; do
                [ -d /sys/class/net/wlan0 ] && break
                sleep 1
              done
            fi
            if [ ! -d /sys/class/net/wlan0 ]; then
              echo "WLAN0_MISSING"
              exit 4
            fi
            mkdir -p $DOWNLOAD_DIR $HOME_DIR $OUTBOX_DIR
            chmod 775 $DOWNLOAD_DIR 2>/dev/null || true

            if pidof owly >/dev/null 2>&1; then
              killall owly 2>/dev/null || true
              sleep 0.5
            fi

            if [ "$(cat $SYSFS_BASE/con_mode 2>/dev/null)" != "4" ]; then
              svc wifi disable 2>/dev/null || true
              sleep 0.5
              echo 4 > $SYSFS_BASE/con_mode
              for i in 1 2 3 4 5 6 7 8 9 10; do
                [ -d /sys/class/net/wlan0 ] && break
                sleep 0.2
              done
            fi

            ip link set wlan0 up
            iw dev wlan0 set freq $freq 2>/dev/null || true

            if [ "$(cat $SYSFS_BASE/awdl_enable 2>/dev/null)" != "1" ]; then
              WLAN_MAC=$(cat /sys/class/net/wlan0/address)
              echo "${'$'}WLAN_MAC" > $SYSFS_BASE/awdl_mac
              echo "$freq" > $SYSFS_BASE/awdl_freq
              echo "$rateMbps" > $SYSFS_BASE/awdl_rate_mbps
              echo 7 > $SYSFS_BASE/awdl_attempts 2>/dev/null || true
              echo 128 > $SYSFS_BASE/awdl_tx_capacity 2>/dev/null || true
              echo 1 > $SYSFS_BASE/awdl_enable
              sleep 0.4
            else
              echo "$freq" > $SYSFS_BASE/awdl_freq 2>/dev/null || true
              echo "$rateMbps" > $SYSFS_BASE/awdl_rate_mbps 2>/dev/null || true
              echo 7 > $SYSFS_BASE/awdl_attempts 2>/dev/null || true
              echo 128 > $SYSFS_BASE/awdl_tx_capacity 2>/dev/null || true
            fi

            : > $LIVE_LOG
            nohup $OWLY_BIN standalone --monitor wlan0 --tap awdl0 --channel $channel --name $safeName --presence share --peers-file $PEERS_FILE </dev/null >>$LIVE_LOG 2>&1 &
            for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25; do
              if [ -d /sys/class/net/awdl0 ] && ip -6 rule show | grep -q "lookup 250"; then
                break
              fi
              sleep 0.2
            done

            nohup env HOME=$HOME_DIR XDG_CONFIG_HOME=$HOME_DIR XDG_DATA_HOME=$HOME_DIR \
              $OWLY_BIN receive --iface awdl0 --dir $DOWNLOAD_DIR --name $safeName --accept </dev/null >>$RECEIVE_LOG 2>&1 &
            cat $SYSFS_BASE/awdl_status
        """.trimIndent()
        return runRoot(script, timeoutSec = 25L)
    }

    suspend fun stopAirDrop(): ExecResult {
        val script = """
            if pidof owly >/dev/null 2>&1; then
              killall owly 2>/dev/null || true
              sleep 0.5
            fi
            if [ "$(cat $SYSFS_BASE/awdl_enable 2>/dev/null)" = "1" ]; then
              echo 0 > $SYSFS_BASE/awdl_enable 2>/dev/null || true
              sleep 1
            fi
            ip link set wlan0 down 2>/dev/null || true
            if [ "$(cat $SYSFS_BASE/con_mode 2>/dev/null)" != "0" ]; then
              echo 0 > $SYSFS_BASE/con_mode 2>/dev/null || true
              sleep 0.5
            fi
            svc wifi enable 2>/dev/null || true
            echo "STOPPED"
        """.trimIndent()
        return runRoot(script, timeoutSec = 20L)
    }

    suspend fun setRateMbps(rateMbps: Int): ExecResult =
        runRoot("echo $rateMbps > $SYSFS_BASE/awdl_rate_mbps && cat $SYSFS_BASE/awdl_rate_mbps")

    suspend fun setAmsduMode(mode: AmsduMode): ExecResult {
        val script = """
            if [ -w $SYSFS_BASE/awdl_amsdu ]; then
              echo ${mode.value} > $SYSFS_BASE/awdl_amsdu
              echo "OK amsdu=${mode.value}"
            else
              echo "AMSDU_UNSUPPORTED"
              exit 2
            fi
        """.trimIndent()
        return runRoot(script, timeoutSec = 10L)
    }

    suspend fun setTurboProfile(profile: TurboProfile): ExecResult {
        val script = """
            if [ -w $SYSFS_BASE/awdl_phy ]; then
              echo ${profile.phy} > $SYSFS_BASE/awdl_phy
              echo ${profile.mcs} > $SYSFS_BASE/awdl_mcs
              echo ${profile.nss} > $SYSFS_BASE/awdl_nss
              echo ${profile.bw} > $SYSFS_BASE/awdl_bw
              echo "OK phy=${profile.phy} mcs=${profile.mcs} nss=${profile.nss} bw=${profile.bw}"
            else
              echo "TURBO_UNSUPPORTED"
              exit 2
            fi
        """.trimIndent()
        return runRoot(script, timeoutSec = 10L)
    }

    /**
     * Temporarily drops wlan0 (without touching con_mode or awdl_enable — zero SSR risk)
     * so WCN3990's shared 2.4 GHz radio lets BLE Continuity wake packets go out on air.
     */
    suspend fun pauseWlanForBleWake(): ExecResult =
        runRoot(
            """
            for p in $(pidof owly 2>/dev/null); do
              cmd=$(tr '\0' ' ' < "/proc/${'$'}p/cmdline" 2>/dev/null || true)
              case "${'$'}cmd" in
                *" send "*) ;;
                *) kill "${'$'}p" 2>/dev/null || true ;;
              esac
            done
            sleep 0.4
            ip link set wlan0 down 2>/dev/null || true
            """.trimIndent(),
            timeoutSec = 10L,
        )

    /**
     * Brings wlan0 back up on the same monitor/NDI session and restarts owly standalone + receive.
     */
    suspend fun resumeWlanAfterBleWake(
        channel: Int,
        rateMbps: Int,
        deviceName: String = DEFAULT_DEVICE_NAME,
    ): ExecResult {
        val freq = if (channel == 44) 5220 else 2437
        val safeName = shellQuote(deviceName.ifBlank { DEFAULT_DEVICE_NAME })
        val script = """
            set -e
            mkdir -p $DOWNLOAD_DIR $HOME_DIR $OUTBOX_DIR
            ip link set wlan0 up
            iw dev wlan0 set freq $freq 2>/dev/null || true
            echo "$freq" > $SYSFS_BASE/awdl_freq 2>/dev/null || true
            echo "$rateMbps" > $SYSFS_BASE/awdl_rate_mbps 2>/dev/null || true
            echo 7 > $SYSFS_BASE/awdl_attempts 2>/dev/null || true
            echo 128 > $SYSFS_BASE/awdl_tx_capacity 2>/dev/null || true
            echo 1 > $SYSFS_BASE/awdl_enable 2>/dev/null || true
            sleep 0.3
            : > $LIVE_LOG
            nohup $OWLY_BIN standalone --monitor wlan0 --tap awdl0 --channel $channel --name $safeName --presence share --peers-file $PEERS_FILE </dev/null >>$LIVE_LOG 2>&1 &
            for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30; do
              if [ -d /sys/class/net/awdl0 ] && ip -6 rule show | grep -q "lookup 250" && [ -s $PEERS_FILE ]; then
                break
              fi
              sleep 0.2
            done
            if [ ! -d /sys/class/net/awdl0 ]; then
              echo "AWDL0_NOT_READY"
              exit 5
            fi
            sleep 0.4
            nohup env HOME=$HOME_DIR XDG_CONFIG_HOME=$HOME_DIR XDG_DATA_HOME=$HOME_DIR \
              $OWLY_BIN receive --iface awdl0 --dir $DOWNLOAD_DIR --name $safeName --accept </dev/null >>$RECEIVE_LOG 2>&1 &
            cat $SYSFS_BASE/awdl_status
        """.trimIndent()
        return runRoot(script, timeoutSec = 20L)
    }

    suspend fun listReceivedFiles(
        context: Context,
        senderByFile: Map<String, String>,
    ): List<ReceivedFileItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<ReceivedFileItem>()
        val seenPaths = mutableSetOf<String>()

        val directDir = File(DOWNLOAD_DIR)
        if (directDir.isDirectory && directDir.canRead()) {
            directDir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.startsWith(".")) {
                    seenPaths.add(f.absolutePath)
                    items.add(
                        ReceivedFileItem(
                            name = f.name,
                            path = f.absolutePath,
                            sizeBytes = f.length(),
                            modifiedMs = f.lastModified(),
                            sender = senderByFile[f.name],
                            isLegacyInbox = false,
                            isReadableDirect = true,
                        ),
                    )
                }
            }
        }

        // Root listing catches both Download/AirDrop (if permission missing) and legacy /data/local/tmp/awdl/inbox
        val script = """
            for d in $DOWNLOAD_DIR $LEGACY_INBOX_DIR; do
              [ -d "${'$'}d" ] || continue
              for f in "${'$'}d"/*; do
                [ -f "${'$'}f" ] || continue
                SZ=$(stat -c %s "${'$'}f" 2>/dev/null || echo 0)
                MT=$(stat -c %Y "${'$'}f" 2>/dev/null || echo 0)
                echo "${'$'}d|${'$'}SZ|${'$'}MT|${'$'}(basename "${'$'}f")"
              done
            done
        """.trimIndent()
        val res = runRoot(script)
        for (line in res.stdout.lines()) {
            val parts = line.split("|", limit = 4)
            if (parts.size < 4) continue
            val dir = parts[0]
            val size = parts[1].toLongOrNull() ?: 0L
            val mtime = (parts[2].toLongOrNull() ?: 0L) * 1000L
            val name = parts[3]
            val fullPath = "$dir/$name"
            if (name.startsWith(".") || fullPath in seenPaths) continue
            val isLegacy = dir == LEGACY_INBOX_DIR
            items.add(
                ReceivedFileItem(
                    name = name,
                    path = fullPath,
                    sizeBytes = size,
                    modifiedMs = mtime,
                    sender = senderByFile[name],
                    isLegacyInbox = isLegacy,
                    isReadableDirect = !isLegacy && File(fullPath).canRead(),
                ),
            )
        }

        // Trigger MediaScanner only for newly discovered Download/AirDrop files
        val newScanPaths = items
            .filter { !it.isLegacyInbox }
            .map { "${it.path}|${it.sizeBytes}|${it.modifiedMs}" to it.path }
            .filter { (key, _) -> scannedPaths.add(key) }
            .map { (_, path) -> path }
            .toTypedArray()
        if (newScanPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, newScanPaths, null, null)
            }
        }

        items.sortedByDescending { it.modifiedMs }
    }

    suspend fun copyLegacyToDownloads(context: Context): ExecResult {
        val script = """
            mkdir -p $DOWNLOAD_DIR
            for f in $LEGACY_INBOX_DIR/*; do
              [ -f "${'$'}f" ] || continue
              BASE=$(basename "${'$'}f")
              if [ ! -f "$DOWNLOAD_DIR/${'$'}BASE" ]; then
                cp "${'$'}f" "$DOWNLOAD_DIR/${'$'}BASE"
                chmod 664 "$DOWNLOAD_DIR/${'$'}BASE" 2>/dev/null || true
              fi
            done
            ls -la $DOWNLOAD_DIR
        """.trimIndent()
        val res = runRoot(script)
        val dir = File(DOWNLOAD_DIR)
        val paths = dir.listFiles()?.filter { it.isFile }?.map { it.absolutePath }?.toTypedArray()
        if (!paths.isNullOrEmpty()) {
            runCatching { MediaScannerConnection.scanFile(context, paths, null, null) }
        }
        return res
    }

    suspend fun scanNewFile(context: Context, path: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            }
        }
    }

    suspend fun browseReceivers(seconds: Int = 6): Pair<List<BrowseResponder>, String> {
        val cmd = "env HOME=$HOME_DIR XDG_CONFIG_HOME=$HOME_DIR XDG_DATA_HOME=$HOME_DIR " +
            "$OWLY_BIN browse --iface awdl0 --name $DEFAULT_DEVICE_NAME --seconds $seconds --no-ble 2>&1"
        val res = runRoot(cmd)
        val found = res.stdout.lines()
            .map { it.trim() }
            .filter {
                it.isNotBlank() &&
                    !it.startsWith("trying AWDL", ignoreCase = true) &&
                    !it.startsWith("waiting", ignoreCase = true) &&
                    !it.contains("not advertising over Bluetooth", ignoreCase = true)
            }
            .map { line ->
                val mac = MAC_REGEX.find(line)?.groupValues?.get(1)?.lowercase()
                    ?: IPV6_ANY_REGEX.find(line)?.groupValues?.get(1)?.let { macFromLinkLocalIpv6(it) }
                    ?: ""
                val quotedName = QUOTED_NAME_REGEX.find(line)?.groupValues?.get(1)?.let { cleanAppleName(it) }.orEmpty()
                BrowseResponder(raw = line, mac = mac, name = quotedName.ifBlank { line })
            }
        return found to res.stdout.ifBlank { res.stderr }
    }

    suspend fun stageUriToOutbox(context: Context, uri: Uri): Pair<String, Long>? =
        withContext(Dispatchers.IO) {
            val origName = queryDisplayName(context, uri) ?: "file_${System.currentTimeMillis()}"
            val safeName = origName.replace(Regex("[^a-zA-Z0-9._() -]"), "_").trim().ifBlank {
                "file_${System.currentTimeMillis()}"
            }
            val cacheFile = File(context.cacheDir, "outbox_$safeName")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(cacheFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
            } catch (_: Exception) {
                return@withContext null
            }

            val size = cacheFile.length()
            val targetPath = "$OUTBOX_DIR/$safeName"
            val copyCmd = "mkdir -p $OUTBOX_DIR && cp ${shellQuote(cacheFile.absolutePath)} ${shellQuote(targetPath)} && chmod 644 ${shellQuote(targetPath)}"
            val res = runRoot(copyCmd)
            cacheFile.delete()
            if (res.code == 0) targetPath to size else null
        }

    suspend fun sendFiles(
        paths: List<String>,
        targetMac: String?,
        seconds: Int = 30,
        deviceName: String = DEFAULT_DEVICE_NAME,
    ): ExecResult {
        val macFlag = if (!targetMac.isNullOrBlank()) " --mac ${shellQuote(targetMac)}" else ""
        val fileArgs = paths.joinToString(" ") { shellQuote(it) }
        val cmd = "env HOME=$HOME_DIR XDG_CONFIG_HOME=$HOME_DIR XDG_DATA_HOME=$HOME_DIR " +
            "$OWLY_BIN send --iface awdl0 --name ${shellQuote(deviceName)} --seconds $seconds --no-ble$macFlag $fileArgs 2>&1"
        return runRoot(cmd, timeoutSec = 180L)
    }

    suspend fun sendUrl(
        url: String,
        targetMac: String?,
        seconds: Int = 30,
        deviceName: String = DEFAULT_DEVICE_NAME,
    ): ExecResult {
        val macFlag = if (!targetMac.isNullOrBlank()) " --mac ${shellQuote(targetMac)}" else ""
        val cmd = "env HOME=$HOME_DIR XDG_CONFIG_HOME=$HOME_DIR XDG_DATA_HOME=$HOME_DIR " +
            "$OWLY_BIN send --iface awdl0 --name ${shellQuote(deviceName)} --seconds $seconds --no-ble$macFlag --url ${shellQuote(url)} 2>&1"
        return runRoot(cmd)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    internal fun splitSections(stdout: String): Map<String, List<String>> {
        val map = mutableMapOf<String, MutableList<String>>()
        var current = ""
        for (line in stdout.lines()) {
            if (line.startsWith("===") && line.endsWith("===")) {
                current = line.removePrefix("===").removeSuffix("===")
                map.getOrPut(current) { mutableListOf() }
            } else if (current.isNotEmpty()) {
                map.getOrPut(current) { mutableListOf() }.add(line)
            }
        }
        return map
    }

    internal fun parseKernelStatus(lines: List<String>): AirDropKernelStatus {
        if (lines.none { it.trim() == "PRESENT=1" }) return AirDropKernelStatus(sysfsPresent = false)
        val raw = lines.firstOrNull { it.startsWith("enabled=") }.orEmpty()
        val kv = mutableMapOf<String, String>()
        for (token in raw.split(" ")) {
            val idx = token.indexOf('=')
            if (idx > 0) kv[token.substring(0, idx)] = token.substring(idx + 1)
        }
        val rate = lines.firstOrNull { it.startsWith("RATE=") }?.substringAfter("=")?.toIntOrNull() ?: 24
        val phy = lines.firstOrNull { it.startsWith("PHY=") }?.substringAfter("=")?.toIntOrNull() ?: 0
        val mcs = lines.firstOrNull { it.startsWith("MCS=") }?.substringAfter("=")?.toIntOrNull() ?: 7
        val nss = lines.firstOrNull { it.startsWith("NSS=") }?.substringAfter("=")?.toIntOrNull() ?: 1
        val bw = lines.firstOrNull { it.startsWith("BW=") }?.substringAfter("=")?.toIntOrNull() ?: 2
        val amsdu = lines.firstOrNull { it.startsWith("AMSDU=") }?.substringAfter("=")?.toIntOrNull() ?: 0
        return AirDropKernelStatus(
            sysfsPresent = true,
            enabled = kv["enabled"] == "1",
            ndiVdev = kv["ndi_vdev"]?.toIntOrNull() ?: 0,
            freqMhz = kv["freq"]?.toIntOrNull() ?: 0,
            mac = kv["mac"].orEmpty(),
            txAccepted = kv["tx_acc"]?.toLongOrNull() ?: 0L,
            txSubmitted = kv["tx_sub"]?.toLongOrNull() ?: 0L,
            txCompleted = kv["tx_cmp"]?.toLongOrNull() ?: 0L,
            txDropped = kv["tx_drop"]?.toLongOrNull() ?: 0L,
            txPending = kv["tx_pend"]?.toLongOrNull() ?: 0L,
            txLastStatus = kv["tx_st"]?.toIntOrNull() ?: 0,
            rxFilterOk = kv["rx_flt"].orEmpty(),
            rateMbps = rate,
            phy = phy,
            mcs = mcs,
            nss = nss,
            bw = bw,
            amsdu = amsdu,
            txAmsdu = kv["tx_amsdu"]?.toLongOrNull() ?: 0L,
            raw = raw,
        )
    }

    internal fun parseSendersFromReceiveLog(lines: List<String>): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var lastSender: String? = null
        for (line in lines) {
            val sm = SENDER_REGEX.find(line)
            if (sm != null) {
                lastSender = "${sm.groupValues[1]} (${sm.groupValues[2]})"
                continue
            }
            if (line.startsWith("/sdcard/") || line.startsWith("/data/local/tmp/")) {
                val fileName = line.substringAfterLast('/').trim()
                if (fileName.isNotEmpty() && lastSender != null) {
                    map[fileName] = lastSender
                }
            }
        }
        return map
    }
}
