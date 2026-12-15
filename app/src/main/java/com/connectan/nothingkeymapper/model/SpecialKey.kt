package com.connectan.nothingkeymapper.model

/** 本体側にも機能があるキー。割り当てている間は、その元の機能を止める。 */
data class SettingSpec(val namespace: String, val key: String, val offValue: String)

enum class SpecialKey(
    val scanCode: Int,
    val label: String,
    val packages: List<String> = emptyList(),
    val settings: List<SettingSpec> = emptyList()
) {
    ESSENTIAL(
        scanCode = 250,
        label = "Essential Key",
        packages = listOf("com.nothing.ntessentialspace", "com.nothing.ntessentialrecorder"),
        settings = listOf(
            SettingSpec("secure", "nt_essential_voice_action_double_click", "0"),
            SettingSpec("secure", "nt_essential_voice_action_hold", "0")
        )
    ),

    /** 背面の Glyph Matrix ボタン。Glyph トイの有効／無効スイッチで止める。 */
    GLYPH_MATRIX(
        scanCode = 251,
        label = "Glyph Matrix",
        settings = listOf(SettingSpec("system", "led_effect_glyph_toys_enable", "0"))
    );

    companion object {
        fun from(scanCode: Int) = entries.firstOrNull { it.scanCode == scanCode }
    }
}
