package com.x3turbospace.app.core.shizuku

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import com.x3turbospace.app.IShellUserService
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class ShellUserService : IShellUserService.Stub {

    @Keep
    constructor()

    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context)

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    override fun execShell(command: String): Bundle {
        val result = Bundle()
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(false)
                .start()

            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val outThread = Thread {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (stdoutBuilder.length < MAX_OUTPUT_CHARS) {
                            stdoutBuilder.append(line).append('\n')
                        }
                    }
                }
            }
            val errThread = Thread {
                process.errorStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (stderrBuilder.length < MAX_OUTPUT_CHARS) {
                            stderrBuilder.append(line).append('\n')
                        }
                    }
                }
            }

            outThread.start()
            errThread.start()

            val finished = process.waitFor(COMMAND_TIMEOUT_SEC, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
            }

            outThread.join(1000)
            errThread.join(1000)

            val exitCode = if (finished) process.exitValue() else -1
            result.putInt(KEY_EXIT_CODE, exitCode)
            result.putString(KEY_STDOUT, stdoutBuilder.toString().trimEnd())
            result.putString(
                KEY_STDERR,
                if (finished) stderrBuilder.toString().trimEnd() else "TIMEOUT (${COMMAND_TIMEOUT_SEC}s)"
            )
            result
        } catch (t: Throwable) {
            process?.destroyForcibly()
            result.putInt(KEY_EXIT_CODE, -2)
            result.putString(KEY_STDOUT, "")
            result.putString(KEY_STDERR, t.message ?: "Shell execution error")
            result
        }
    }

    override fun readThermalZones(): String {
        val thermalDir = File("/sys/class/thermal")
        val zones = thermalDir.listFiles { file ->
            file.isDirectory && file.name.startsWith("thermal_zone")
        } ?: return ""

        val sb = StringBuilder()
        zones.sortedBy {
            it.name.removePrefix("thermal_zone").toIntOrNull() ?: Int.MAX_VALUE
        }.forEach { zone ->
            val typeFile = File(zone, "type")
            val tempFile = File(zone, "temp")
            if (typeFile.canRead() && tempFile.canRead()) {
                val type = runCatching { typeFile.readText().trim() }.getOrNull()
                val rawTemp = runCatching { tempFile.readText().trim() }.getOrNull()
                if (!type.isNullOrEmpty() && !rawTemp.isNullOrEmpty()) {
                    sb.append(zone.name)
                        .append('|')
                        .append(type)
                        .append('|')
                        .append(rawTemp)
                        .append('\n')
                }
            }
        }
        return sb.toString().trimEnd()
    }

    override fun readSurfaceFlingerLatency(layerHint: String): String {
        val targetLayer = if (layerHint.isNotBlank()) {
            val listRes = execShell("dumpsys SurfaceFlinger --list")
            val stdout = listRes.getString(KEY_STDOUT).orEmpty()
            val matched = stdout.lineSequence()
                .map { it.trim() }
                .filter { it.contains(layerHint, ignoreCase = true) && !it.startsWith("Sprite") }
                .lastOrNull()
            matched.orEmpty()
        } else {
            ""
        }

        val cmd = if (targetLayer.isNotBlank()) {
            val escaped = targetLayer.replace("'", "'\\''")
            "dumpsys SurfaceFlinger --latency '$escaped' 2>/dev/null || dumpsys SurfaceFlinger --latency 2>/dev/null"
        } else {
            "dumpsys SurfaceFlinger --latency 2>/dev/null"
        }

        val latencyRes = execShell(cmd)
        val out = latencyRes.getString(KEY_STDOUT).orEmpty()
        return "$targetLayer\n---\n$out"
    }

    companion object {
        const val KEY_EXIT_CODE = "exit_code"
        const val KEY_STDOUT = "stdout"
        const val KEY_STDERR = "stderr"
        private const val COMMAND_TIMEOUT_SEC = 12L
        private const val MAX_OUTPUT_CHARS = 65536
    }
}
