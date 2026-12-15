package com.connectan.nothingkeymapper.priv

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.connectan.nothingkeymapper.IShellService
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class ShizukuState { NOT_RUNNING, NO_PERMISSION, READY }

data class ShellResult(val code: Int, val output: String) {
    val ok get() = code == 0
}

object PrivilegedShell {
    private const val SERVICE_VERSION = 1

    @Volatile
    private var service: IShellService? = null

    @Volatile
    private var latch = CountDownLatch(1)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                service = IShellService.Stub.asInterface(binder)
            }
            latch.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    fun state(): ShizukuState = try {
        when {
            !Shizuku.pingBinder() -> ShizukuState.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuState.NO_PERMISSION
            else -> ShizukuState.READY
        }
    } catch (e: Exception) {
        ShizukuState.NOT_RUNNING
    }

    /** メインスレッドから呼ばないこと（接続完了をメインスレッドで受け取るため）。 */
    @Synchronized
    fun exec(context: Context, command: String): ShellResult? {
        if (state() != ShizukuState.READY) return null
        return try {
            val shell = service?.takeIf { it.asBinder().pingBinder() } ?: bind(context) ?: return null
            val raw = shell.exec(command)
            ShellResult(raw.substringBefore('\n').toIntOrNull() ?: -1, raw.substringAfter('\n'))
        } catch (e: Exception) {
            service = null
            null
        }
    }

    private fun bind(context: Context): IShellService? {
        latch = CountDownLatch(1)
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        ).daemon(false).processNameSuffix("shell").version(SERVICE_VERSION)
        Shizuku.bindUserService(args, connection)
        latch.await(10, TimeUnit.SECONDS)
        return service
    }
}
