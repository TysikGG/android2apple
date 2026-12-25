package com.poco.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class ExecResult(
    val code: Int,
    val stdout: String,
    val stderr: String,
)

object RootShell {
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    suspend fun runRoot(command: String, timeoutSec: Long = 60L): ExecResult = withContext(Dispatchers.IO) {
        try {
            val proc = ProcessBuilder("su", "-c", command).start()
            val stdoutBuf = StringBuilder()
            val stderrBuf = StringBuilder()
            val tOut = Thread {
                runCatching { stdoutBuf.append(proc.inputStream.bufferedReader().use { it.readText() }) }
            }
            val tErr = Thread {
                runCatching { stderrBuf.append(proc.errorStream.bufferedReader().use { it.readText() }) }
            }
            tOut.start()
            tErr.start()
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@withContext ExecResult(-2, stdoutBuf.toString().trim(), "Таймаут команды ($timeoutSec с)")
            }
            tOut.join(2000)
            tErr.join(2000)
            ExecResult(proc.exitValue(), stdoutBuf.toString().trim(), stderrBuf.toString().trim())
        } catch (e: Exception) {
            ExecResult(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }

    fun runRootBlocking(command: String, timeoutSec: Long = 30L): ExecResult {
        return try {
            val proc = ProcessBuilder("su", "-c", command).start()
            val stdoutBuf = StringBuilder()
            val stderrBuf = StringBuilder()
            val tOut = Thread {
                runCatching { stdoutBuf.append(proc.inputStream.bufferedReader().use { it.readText() }) }
            }
            val tErr = Thread {
                runCatching { stderrBuf.append(proc.errorStream.bufferedReader().use { it.readText() }) }
            }
            tOut.start()
            tErr.start()
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return ExecResult(-2, stdoutBuf.toString().trim(), "Таймаут команды ($timeoutSec с)")
            }
            tOut.join(2000)
            tErr.join(2000)
            ExecResult(proc.exitValue(), stdoutBuf.toString().trim(), stderrBuf.toString().trim())
        } catch (e: Exception) {
            ExecResult(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }
}
