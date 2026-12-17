package com.connectan.nothingkeymapper.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.Toast
import com.connectan.nothingkeymapper.data.PreferencesManager
import com.connectan.nothingkeymapper.model.KeyAction
import com.connectan.nothingkeymapper.priv.PrivilegedShell
import com.connectan.nothingkeymapper.priv.SystemController
import com.connectan.nothingkeymapper.util.AppUtils
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 割り当てられた値（アプリのパッケージ名か KeyAction の id）を実行する。 */
class ActionRunner(private val service: AccessibilityService) {

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cameraBusy = AtomicBoolean(false)

    private val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = service.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private var torchOn = false
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId()) torchOn = enabled
        }
    }

    init {
        cameraManager.registerTorchCallback(torchCallback, handler)
    }

    fun release() {
        cameraManager.unregisterTorchCallback(torchCallback)
        executor.shutdown()
    }

    fun run(value: String?) {
        if (value.isNullOrBlank()) return
        val action = KeyAction.from(value)
        if (action == null) {
            AppUtils.launchApp(service, value)
            return
        }
        when (action) {
            KeyAction.SHUTTER -> camera(shutterScript())
            KeyAction.VIDEO -> camera(videoScript())
            KeyAction.SCREENSHOT -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            KeyAction.FLASHLIGHT -> toggleTorch()
            KeyAction.PLAY_PAUSE -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            KeyAction.NEXT_TRACK -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            KeyAction.PREVIOUS_TRACK -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            KeyAction.RINGER -> cycleRinger()
            KeyAction.HOME -> global(AccessibilityService.GLOBAL_ACTION_HOME)
            KeyAction.BACK -> global(AccessibilityService.GLOBAL_ACTION_BACK)
            KeyAction.RECENTS -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            KeyAction.NOTIFICATIONS -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            KeyAction.QUICK_SETTINGS -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            KeyAction.LOCK -> global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }
    }

    private fun global(action: Int) {
        service.performGlobalAction(action)
    }

    private fun toast(message: String) {
        handler.post { Toast.makeText(service, message, Toast.LENGTH_SHORT).show() }
    }

    private fun camera(script: String) {
        // 起動待ちの間の連打は無視する
        if (!cameraBusy.compareAndSet(false, true)) return
        executor.execute {
            try {
                val result = PrivilegedShell.exec(service, script)
                when {
                    result == null -> toast("Shizukuが起動していません")
                    !result.ok -> toast("カメラを操作できませんでした")
                }
            } finally {
                cameraBusy.set(false)
            }
        }
    }

    private fun mediaKey(keyCode: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun torchCameraId(): String? = cameraManager.cameraIdList.firstOrNull { id ->
        val info = cameraManager.getCameraCharacteristics(id)
        info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
            info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
    }

    private fun toggleTorch() {
        try {
            torchCameraId()?.let { cameraManager.setTorchMode(it, !torchOn) }
        } catch (e: Exception) {
            toast("ライトを使用できません（カメラ使用中）")
        }
    }

    private fun cycleRinger() {
        val next = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> "VIBRATE" to "バイブ"
            AudioManager.RINGER_MODE_VIBRATE -> "SILENT" to "サイレント"
            else -> "NORMAL" to "通常"
        }
        executor.execute {
            val result = PrivilegedShell.exec(service, "cmd audio set-ringer-mode ${next.first}")
            toast(if (result?.ok == true) "マナーモード: ${next.second}" else "Shizukuが起動していません")
        }
    }

    private fun muteGuard() = if (PreferencesManager(service).isShutterMuteEnabled) "ensure_mute; " else ""

    private fun shutterScript() = SystemController.shellLib(service) +
        "if ! focused; then " + open("STILL_IMAGE_CAMERA") + "wait_focus 1.2; fi; " +
        muteGuard() + "shoot_photo"

    private fun videoScript() = SystemController.shellLib(service) +
        // 録画中 → 停止
        "if cam_rec; then " +
        "if ! focused; then am start -a android.media.action.VIDEO_CAMERA -p \$CAM >/dev/null 2>&1; wait_focus 0.5; fi; " +
        muteGuard() + "stop_video; " +
        // 停止中 → 動画モードで開き直して開始
        "else " + open("VIDEO_CAMERA") + "wait_focus 1.2; " +
        muteGuard() + "start_video; fi"

    // CLEAR_TASK で開き直さないと、前回のモードのまま前面に出る
    private fun open(mode: String) =
        "am start -f 0x10008000 -a android.media.action.$mode -p \$CAM >/dev/null 2>&1; "
}
