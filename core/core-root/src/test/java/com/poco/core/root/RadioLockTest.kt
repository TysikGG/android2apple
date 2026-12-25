package com.poco.core.root

import org.junit.Assert.assertTrue
import org.junit.Test

class RadioLockTest {
    @Test
    fun lockFileLivesInDataLocalTmp() {
        assertTrue(RadioLock.LOCK_FILE.startsWith("/data/local/tmp/"))
        assertTrue(RadioLock.LOCK_FILE.endsWith(".lock"))
    }

    @Test
    fun wrapWithFlockIncludesLockFileTimeoutAndFallback() {
        val wrapped = RadioLock.wrapWithFlock("echo hello", timeoutSec = 7)
        assertTrue(wrapped.contains("command -v flock"))
        assertTrue(wrapped.contains("flock -w 7 ${RadioLock.LOCK_FILE} sh -c 'echo hello'"))
        assertTrue(wrapped.contains("else sh -c 'echo hello'; fi"))
    }

    @Test
    fun wrapWithFlockSafelyQuotesCommandsWithSingleQuotesAndPipes() {
        val cmd = "printf 'hi' | grep hi && echo \$HOME"
        val wrapped = RadioLock.wrapWithFlock(cmd, timeoutSec = 10)
        val quoted = RootShell.shellQuote(cmd)
        assertTrue(wrapped.contains("flock -w 10 ${RadioLock.LOCK_FILE} sh -c $quoted"))
        assertTrue(wrapped.contains("else sh -c $quoted; fi"))
    }
}
