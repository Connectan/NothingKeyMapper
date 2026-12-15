package com.connectan.nothingkeymapper.priv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.connectan.nothingkeymapper.data.PreferencesManager
import com.connectan.nothingkeymapper.model.SpecialKey
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * 保存されている設定に合わせて端末の状態を揃える。
 * 何度呼んでも同じ結果になるので、状況が変わるたびに sync() すればよい。
 */
object SystemController {
    private val executor = Executors.newSingleThreadExecutor()

    /** スキャンコードごとの「元の機能」の状態表示 */
    val suppressStatus = mutableStateMapOf<Int, String>()
    var shutterStatus by mutableStateOf("")
        private set

    fun sync(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val prefs = PreferencesManager(app)
            SpecialKey.entries.forEach { suppressStatus[it.scanCode] = syncSuppression(app, prefs, it) }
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

    /** そのキーに何か1つでも割り当てがあれば、元の機能を止める。 */
    private fun wanted(prefs: PreferencesManager, key: SpecialKey) =
        prefs.getKeyMappings().any { it.enabled && it.hasAction && it.scanCode == key.scanCode }

    private fun syncSuppression(context: Context, prefs: PreferencesManager, key: SpecialKey): String {
        val wanted = wanted(prefs, key)
        val backup = prefs.getSuppressBackup(key.scanCode)?.let { JSONObject(it) }
        if (!wanted && backup == null) return "元の機能: 有効（割り当てなし）"

        if (PrivilegedShell.state() != ShizukuState.READY) {
            return when {
                wanted && backup != null -> "元の機能: 無効化中"
                wanted -> "⚠ 元の機能がまだ有効です。Shizukuを起動してください"
                else -> "⚠ 元の機能を戻せていません。Shizukuを起動してください"
            }
        }
        return if (wanted) disable(context, prefs, key, backup) else restore(context, prefs, key, backup!!)
    }

    private fun disable(context: Context, prefs: PreferencesManager, key: SpecialKey, backup: JSONObject?): String {
        if (backup == null) {
            // 変更する前に設定値を保存する。未設定なら "null"。
            // パッケージは戻すときに必ず有効化する（以前の試行で無効のまま残っていても本来の状態に戻す）。
            val json = JSONObject()
            key.settings.forEach { spec ->
                val value = PrivilegedShell.exec(context, "settings get ${spec.namespace} ${spec.key}")?.takeIf { it.ok }
                    ?: return "⚠ 状態を読み取れませんでした"
                json.put("${spec.namespace}/${spec.key}", value.output.trim())
            }
            prefs.setSuppressBackup(key.scanCode, json.toString())
        }

        val commands = key.packages.map { "pm disable-user --user 0 $it" } +
            key.settings.map { "settings put ${it.namespace} ${it.key} ${it.offValue}" }
        val results = commands.map { PrivilegedShell.exec(context, it) }
        return if (results.all { it?.ok == true }) "元の機能: 無効化中" else
            "⚠ 一部を無効化できませんでした: " + results.firstOrNull { it?.ok != true }?.output?.trim().orEmpty()
    }

    private fun restore(context: Context, prefs: PreferencesManager, key: SpecialKey, backup: JSONObject): String {
        val commands = key.packages.map { "pm enable $it" }.toMutableList()
        key.settings.forEach { spec ->
            val value = backup.optString("${spec.namespace}/${spec.key}", "null")
            commands += if (value == "null") {
                "settings delete ${spec.namespace} ${spec.key}"
            } else {
                "settings put ${spec.namespace} ${spec.key} $value"
            }
        }
        val results = commands.map { PrivilegedShell.exec(context, it) }
        if (results.any { it?.ok != true }) return "⚠ 元の機能を戻せませんでした。もう一度お試しください"
        prefs.setSuppressBackup(key.scanCode, null)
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
