package com.example.scheduledutil.help

import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

internal object ShellHelper {

    private const val TAG = "ShellHelper"

    fun canUseRoot(): Boolean = runSu("echo ok") == true

    fun runSu(command: String): Boolean {
        val attempts = listOf(
            arrayOf("su", "-c", command),
            arrayOf("/system/xbin/su", "-c", command),
            arrayOf("/system/bin/su", "-c", command),
            arrayOf("su", "0", "sh", "-c", command),
        )
        for (cmd in attempts) {
            if (runShell(cmd)) return true
        }
        return false
    }

    fun runSuOutput(command: String): String? {
        val attempts = listOf(
            arrayOf("su", "-c", command),
            arrayOf("/system/xbin/su", "-c", command),
            arrayOf("/system/bin/su", "-c", command),
            arrayOf("su", "0", "sh", "-c", command),
        )
        for (cmd in attempts) {
            val output = runShellOutput(cmd)
            if (output != null) return output
        }
        return null
    }

    private fun runShell(command: Array<String>): Boolean {
        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(command)
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false
            }
            process.exitValue() == 0
        } catch (e: Exception) {
            Log.w(TAG, "shell failed: ${command.joinToString(" ")}", e)
            false
        } finally {
            process?.let { drainQuietly(it) }
        }
    }

    private fun runShellOutput(command: Array<String>): String? {
        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(command)
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
        } catch (e: Exception) {
            Log.w(TAG, "shell output failed: ${command.joinToString(" ")}", e)
            null
        } finally {
            process?.let { drainQuietly(it) }
        }
    }

    private fun drainQuietly(process: Process) {
        try {
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
        } catch (_: Exception) {
        }
        if (process.isAlive) process.destroyForcibly()
    }
}
