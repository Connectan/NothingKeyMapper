package com.connectan.nothingkeymapper.data

import android.content.Context
import android.content.SharedPreferences
import com.connectan.nothingkeymapper.model.KeyMapping
import org.json.JSONArray
import org.json.JSONObject

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("nothing_key_mapper_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SHUTTER_MUTE_ENABLED = "shutter_mute_enabled"
        private const val KEY_CAMERA_PACKAGES = "camera_packages"
        private const val KEY_MAPPINGS = "key_mappings"
        private const val KEY_DOUBLE_TAP_TIMEOUT = "double_tap_timeout_ms"

        val DEFAULT_CAMERA_PACKAGES = setOf(
            "com.nothing.camera",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera"
        )
    }

    var isShutterMuteEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUTTER_MUTE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SHUTTER_MUTE_ENABLED, value).apply()

    var cameraPackages: Set<String>
        get() = prefs.getStringSet(KEY_CAMERA_PACKAGES, DEFAULT_CAMERA_PACKAGES)
            ?: DEFAULT_CAMERA_PACKAGES
        set(value) = prefs.edit().putStringSet(KEY_CAMERA_PACKAGES, value).apply()

    /** 元の機能を止める前の状態（キーごと）。null なら何も変更していない。 */
    fun getSuppressBackup(scanCode: Int): String? = prefs.getString("suppress_backup_$scanCode", null)

    fun setSuppressBackup(scanCode: Int, value: String?) =
        prefs.edit().putString("suppress_backup_$scanCode", value).apply()

    var shutterApplied: Boolean
        get() = prefs.getBoolean("shutter_applied", false)
        set(value) = prefs.edit().putBoolean("shutter_applied", value).apply()

    var doubleTapTimeoutMs: Long
        get() = prefs.getLong(KEY_DOUBLE_TAP_TIMEOUT, 350L)
        set(value) = prefs.edit().putLong(KEY_DOUBLE_TAP_TIMEOUT, value).apply()

    fun getKeyMappings(): List<KeyMapping> {
        val jsonStr = prefs.getString(KEY_MAPPINGS, null) ?: return emptyList()
        return try {
            val array = JSONArray(jsonStr)
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                KeyMapping(
                    id = obj.getString("id"),
                    keyCode = obj.getInt("keyCode"),
                    scanCode = obj.optInt("scanCode", 0),
                    label = obj.getString("label"),
                    singleTapPackage = obj.optString("singleTapPackage").ifEmpty { null },
                    doubleTapPackage = obj.optString("doubleTapPackage").ifEmpty { null },
                    longPressPackage = obj.optString("longPressPackage").ifEmpty { null },
                    enabled = obj.optBoolean("enabled", true)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveKeyMappings(mappings: List<KeyMapping>) {
        val array = JSONArray()
        mappings.forEach { m ->
            val obj = JSONObject().apply {
                put("id", m.id)
                put("keyCode", m.keyCode)
                put("scanCode", m.scanCode)
                put("label", m.label)
                put("singleTapPackage", m.singleTapPackage ?: "")
                put("doubleTapPackage", m.doubleTapPackage ?: "")
                put("longPressPackage", m.longPressPackage ?: "")
                put("enabled", m.enabled)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_MAPPINGS, array.toString()).apply()
    }
}
