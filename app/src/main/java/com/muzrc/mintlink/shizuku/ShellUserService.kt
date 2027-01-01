package com.muzrc.mintlink.shizuku

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

@Keep
class ShellUserService : IShellUserService.Stub {

    @Keep
    constructor() : super()

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : super()

    override fun destroy() {
        exitProcess(0)
    }

    override fun runShell(command: String?): String {
        val cmd = command?.trim().orEmpty()
        if (cmd.isEmpty()) return ""
        return try {
            val process = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readText().take(16384)
            }
            val finished = process.waitFor(20, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return "ERR: Timeout (20s)"
            }
            output
        } catch (e: Exception) {
            "ERR: ${e.message ?: "Shell failure"}"
        }
    }

    override fun installApkFd(pfd: ParcelFileDescriptor?, sizeBytes: Long): String {
        if (pfd == null || sizeBytes <= 0L) {
            return "ERR: Fail APK tidak sah"
        }
        return try {
            val process = ProcessBuilder("pm", "install", "-r", "-S", sizeBytes.toString())
                .redirectErrorStream(true)
                .start()

            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                process.outputStream.use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            val output = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readText().trim()
            }
            val finished = process.waitFor(120, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return "ERR: Pemasangan tamat had masa"
            }

            val exitCode = process.exitValue()
            if (exitCode == 0 && output.contains("Success", ignoreCase = true)) {
                "OK"
            } else {
                "ERR: ${output.ifBlank { "exit $exitCode" }}"
            }
        } catch (e: Exception) {
            runCatching { pfd.close() }
            "ERR: ${e.message ?: "Silent install gagal"}"
        }
    }
}
