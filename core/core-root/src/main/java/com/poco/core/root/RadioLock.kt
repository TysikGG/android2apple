package com.poco.core.root

/**
 * Cross-process radio coordination helper for WCN3990 (surya) so separate APKs
 * (e.g. app-airdrop and app-proximity) do not toggle wlan0 or hit the BT HAL simultaneously.
 */
object RadioLock {
    const val LOCK_FILE = "/data/local/tmp/poco_wcn3990.lock"

    fun wrapWithFlock(command: String, timeoutSec: Int = 10): String {
        val quotedCmd = RootShell.shellQuote(command)
        return "if command -v flock >/dev/null 2>&1; then " +
            "flock -w $timeoutSec $LOCK_FILE sh -c $quotedCmd; " +
            "else sh -c $quotedCmd; fi"
    }
}
