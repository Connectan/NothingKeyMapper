package com.connectan.nothingkeymapper.priv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.connectan.nothingkeymapper.data.PreferencesManager
import com.connectan.nothingkeymapper.model.ESSENTIAL_SCAN_CODE
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * 保存されている設定に合わせて端末の状態を揃える。
 * 何度呼んでも同じ結果になるので、状況が変わるたびに sync() すればよい。
 */
object SystemController {
    private val ESSENTIAL_PACKAGES = listOf(
        "com.nothing.ntessentialspace",
        "com.nothing.ntessentialrecorder"
    )
    private val ESSENTIAL_SETTINGS = listOf(
        "nt_essential_voice_action_double_click",
        "nt_essential_voice_action_hold"
    )

    private val executor = Executors.newSingleThreadExecutor()

    var essentialStatus by mutableStateOf("")
        private set
    var shutterStatus by mutableStateOf("")
        private set

    fun sync(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val prefs = PreferencesManager(app)
            essentialStatus = syncEssential(app, prefs)
            shutterStatus = syncShutter(app, prefs)
        }
    }

    fun syncShutterOnly(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val prefs = PreferencesManager(app)
            if (prefs.isShutterMuteEnabled) shutterStatus = syncShutter(app, prefs)
        }
    }

    /** Essential Key に何か1つでも割り当てがあれば、元の機能を止める。 */
    private fun essentialWanted(prefs: PreferencesManager) =
        prefs.getKeyMappings().any { it.enabled && it.hasAction && it.scanCode == ESSENTIAL_SCAN_CODE }

    private fun syncEssential(context: Context, prefs: PreferencesManager): String {
        val wanted = essentialWanted(prefs)
        val backup = prefs.essentialBackup?.let { JSONObject(it) }
        if (!wanted && backup == null) return "元の機能: 有効（割り当てなし）"

        if (PrivilegedShell.state() != ShizukuState.READY) {
            return when {
                wanted && backup != null -> "元の機能: 無効化中"
                wanted -> "⚠ 元の機能がまだ有効です。Shizukuを起動してください"
                else -> "⚠ 元の機能を戻せていません。Shizukuを起動してください"
            }
        }
        return if (wanted) disableEssential(context, prefs, backup) else restoreEssential(context, prefs, backup!!)
    }

    private fun disableEssential(context: Context, prefs: PreferencesManager, backup: JSONObject?): String {
        if (backup == null) {
            // 変更する前に設定値を保存する。
            // パッケージは戻すときに必ず有効化する（以前の試行で無効のまま残っていても本来の状態に戻す）。
            val json = JSONObject()
            ESSENTIAL_SETTINGS.forEach { key ->
                val value = PrivilegedShell.exec(context, "settings get secure $key")?.takeIf { it.ok }
                    ?: return "⚠ 状態を読み取れませんでした"
                json.put(key, value.output.trim())
            }
            prefs.essentialBackup = json.toString()
        }

        val commands = ESSENTIAL_PACKAGES.map { "pm disable-user --user 0 $it" } +
            ESSENTIAL_SETTINGS.map { "settings put secure $it 0" }
        val results = commands.map { PrivilegedShell.exec(context, it) }
        return if (results.all { it?.ok == true }) "元の機能: 無効化中" else
            "⚠ 一部を無効化できませんでした: " + results.firstOrNull { it?.ok != true }?.output?.trim().orEmpty()
    }

    private fun restoreEssential(context: Context, prefs: PreferencesManager, backup: JSONObject): String {
        val commands = ESSENTIAL_PACKAGES.map { "pm enable $it" }.toMutableList()
        ESSENTIAL_SETTINGS.forEach { key ->
            val value = backup.optString(key, "null")
            commands += if (value == "null" || value.toIntOrNull() == null) {
                "settings delete secure $key"
            } else {
                "settings put secure $key $value"
            }
        }
        val results = commands.map { PrivilegedShell.exec(context, it) }
        if (results.any { it?.ok != true }) return "⚠ 元の機能を戻せませんでした。もう一度お試しください"
        prefs.essentialBackup = null
        return "元の機能: 有効（復元しました）"
    }

    /**
     * 日本版の強制シャッター音は AUDIO_STREAM_ENFORCED_AUDIBLE で鳴る。
     * 通常の音量操作は効かないため、音量グループのミュートを使う。
     * マナーモード切替などで解除されるので、そのたびに UNMUTE → MUTE でかけ直す。
     */
    private fun syncShutter(context: Context, prefs: PreferencesManager): String {
        val wanted = prefs.isShutterMuteEnabled
        if (!wanted && !prefs.shutterApplied) return "オフ"
        if (PrivilegedShell.state() != ShizukuState.READY) {
            return if (wanted) "⚠ 消音できません。Shizukuを起動してください" else "⚠ 音を戻せていません。Shizukuを起動してください"
        }

        val findGroup = "G=\$(dumpsys media.audio_policy | grep -m1 -o -- '-AUDIO_STREAM_ENFORCED_AUDIBLE (id: [0-9]*' | grep -o '[0-9]*\$'); [ -n \"\$G\" ] || exit 2; "
        if (!wanted) {
            val result = PrivilegedShell.exec(
                context,
                findGroup + "cmd audio adj-group-volume \$G UNMUTE && cmd audio set-group-volume \$G \$(cmd audio get-max-volume 7 | grep -o '[0-9]*\$')"
            )
            if (result?.ok != true) return "⚠ 音を戻せませんでした"
            prefs.shutterApplied = false
            return "オフ"
        }

        prefs.shutterApplied = true
        val result = PrivilegedShell.exec(
            context,
            findGroup + "cmd audio adj-group-volume \$G UNMUTE >/dev/null && cmd audio adj-group-volume \$G MUTE >/dev/null && sleep 0.3 && " +
                "dumpsys media.audio_policy | grep -A14 -- \"-AUDIO_STREAM_ENFORCED_AUDIBLE (id: \$G)\" | grep -E 'true|false'"
        )
        if (result?.ok != true) return "⚠ 消音に失敗しました"
        // 0002 はスピーカー。イヤホン接続中は別の出力先になるため、0 の出力先があるかで判定する。
        return if (Regex(": 00\\b").containsMatchIn(result.output)) "消音中" else "⚠ 消音できていない可能性があります"
    }
}
