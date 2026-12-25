package com.poco.core.root

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object AssetBinaryInstaller {
    private const val TAG = "AssetBinaryInstaller"
    private val readyPaths = ConcurrentHashMap.newKeySet<String>()

    fun ensureInstalled(
        context: Context,
        assetName: String,
        remotePath: String,
        chmodMode: String = "755",
    ): Boolean {
        if (readyPaths.contains(remotePath)) return true
        return runCatching {
            val tmp = File(context.cacheDir, assetName)
            context.assets.open(assetName).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            val cmd = "cp -f ${RootShell.shellQuote(tmp.absolutePath)} ${RootShell.shellQuote(remotePath)} && " +
                "chmod $chmodMode ${RootShell.shellQuote(remotePath)}"
            val res = RootShell.runRootBlocking(cmd, timeoutSec = 20L)
            if (res.code == 0) {
                readyPaths.add(remotePath)
                true
            } else {
                Log.w(TAG, "Failed to install $remotePath rc=${res.code} err=${res.stderr}")
                false
            }
        }.getOrElse { e ->
            Log.e(TAG, "ensureInstalled($assetName -> $remotePath) failed", e)
            false
        }
    }

    fun invalidate(remotePath: String) {
        readyPaths.remove(remotePath)
    }
}
