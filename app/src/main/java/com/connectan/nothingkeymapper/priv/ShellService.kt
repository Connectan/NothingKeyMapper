package com.connectan.nothingkeymapper.priv

import com.connectan.nothingkeymapper.IShellService
import kotlin.system.exitProcess

/** Shizuku が shell 権限の別プロセスとして起動するサービス。 */
class ShellService : IShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            "${process.waitFor()}\n$output"
        } catch (e: Exception) {
            "-1\n${e.message}"
        }
    }
}
