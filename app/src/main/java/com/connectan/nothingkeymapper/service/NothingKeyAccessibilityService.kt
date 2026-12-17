package com.connectan.nothingkeymapper.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.connectan.nothingkeymapper.data.PreferencesManager
import com.connectan.nothingkeymapper.model.KeyMapping
import com.connectan.nothingkeymapper.priv.SystemController
import rikka.shizuku.Shizuku

object KeyCaptureBus {
    var onKeyCaptured: ((keyCode: Int, scanCode: Int) -> Unit)? = null
    var isServiceConnected: Boolean = false
}

class NothingKeyAccessibilityService : AccessibilityService() {

    private lateinit var prefs: PreferencesManager
    private lateinit var audioManager: AudioManager
    private lateinit var actions: ActionRunner
    private val handler = Handler(Looper.getMainLooper())

    // キー判定用状態
    private val pendingSingleTapRunnables = mutableMapOf<String, Runnable>()
    private val pendingLongPressRunnables = mutableMapOf<String, Runnable>()
    private val longPressTriggered = mutableSetOf<String>()
    private var capturedScanCode: Int? = null

    private val reapplyShutter = Runnable { SystemController.syncShutterOnly(this) }

    // マナーモード切替・イヤホン接続で消音が解除されるので、少し待ってかけ直す
    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = scheduleShutterReapply()
    }
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = scheduleShutterReapply()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = scheduleShutterReapply()
    }

    // 再起動後に Shizuku が起動されたら、設定をまとめて反映する
    private val binderListener = Shizuku.OnBinderReceivedListener { SystemController.sync(this) }

    companion object {
        private const val LONG_PRESS_TIMEOUT_MS = 500L
    }

    private fun scheduleShutterReapply(delayMs: Long = 800L) {
        handler.removeCallbacks(reapplyShutter)
        handler.postDelayed(reapplyShutter, delayMs)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = PreferencesManager(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        actions = ActionRunner(this)
        KeyCaptureBus.isServiceConnected = true
        registerReceiver(ringerReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        SystemController.sync(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in prefs.cameraPackages) scheduleShutterReapply(300L)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // キー検出モード中ならUIに通知してイベントを消費
        val captureCallback = KeyCaptureBus.onKeyCaptured
        if (captureCallback != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                KeyCaptureBus.onKeyCaptured = null
                capturedScanCode = event.scanCode
                handler.post {
                    captureCallback(event.keyCode, event.scanCode)
                }
            }
            return true
        }
        if (capturedScanCode == event.scanCode && event.action == KeyEvent.ACTION_UP) {
            capturedScanCode = null
            return true
        }

        val mapping = findMapping(event) ?: return super.onKeyEvent(event)
        val keyId = mapping.id

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    longPressTriggered.remove(keyId)
                    if (!mapping.longPressPackage.isNullOrBlank()) {
                        val lpRunnable = Runnable {
                            longPressTriggered.add(keyId)
                            pendingSingleTapRunnables.remove(keyId)?.let { handler.removeCallbacks(it) }
                            actions.run(mapping.longPressPackage)
                        }
                        pendingLongPressRunnables[keyId] = lpRunnable
                        handler.postDelayed(lpRunnable, LONG_PRESS_TIMEOUT_MS)
                    }
                }
                return true
            }

            KeyEvent.ACTION_UP -> {
                pendingLongPressRunnables.remove(keyId)?.let { handler.removeCallbacks(it) }
                if (longPressTriggered.remove(keyId)) {
                    return true
                }

                val hasDoubleTap = !mapping.doubleTapPackage.isNullOrBlank()
                val existingSingle = pendingSingleTapRunnables.remove(keyId)

                if (existingSingle != null) {
                    // 2回目のタップ -> ダブルタップ発火
                    handler.removeCallbacks(existingSingle)
                    actions.run(mapping.doubleTapPackage)
                } else if (hasDoubleTap) {
                    // ダブルタップが設定されている場合は待機
                    val singleRunnable = Runnable {
                        pendingSingleTapRunnables.remove(keyId)
                        actions.run(mapping.singleTapPackage)
                    }
                    pendingSingleTapRunnables[keyId] = singleRunnable
                    handler.postDelayed(singleRunnable, prefs.doubleTapTimeoutMs)
                } else {
                    // ダブルタップ未設定なら即座にシングルタップ発火
                    actions.run(mapping.singleTapPackage)
                }
                return true
            }
        }

        return super.onKeyEvent(event)
    }

    private fun findMapping(event: KeyEvent): KeyMapping? {
        return prefs.getKeyMappings().firstOrNull { m ->
            // 割り当てが1つもないキーは素通しして、元の動作のままにする
            if (!m.enabled || !m.hasAction) return@firstOrNull false
            if (m.keyCode != 0) {
                m.keyCode == event.keyCode
            } else {
                m.scanCode != 0 && m.scanCode == event.scanCode
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        KeyCaptureBus.isServiceConnected = false
        handler.removeCallbacksAndMessages(null)
        if (::actions.isInitialized) actions.release()
        Shizuku.removeBinderReceivedListener(binderListener)
        if (::audioManager.isInitialized) {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            runCatching { unregisterReceiver(ringerReceiver) }
        }
    }
}
