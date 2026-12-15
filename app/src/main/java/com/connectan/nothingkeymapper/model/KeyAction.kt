package com.connectan.nothingkeymapper.model

/** アプリ起動以外の割り当て。パッケージ名の代わりに id をそのまま保存する。 */
enum class KeyAction(val id: String, val label: String, val needsShizuku: Boolean = false) {
    SHUTTER("action:shutter", "写真を撮る（シャッター）", true),
    VIDEO("action:video", "動画を撮影（開始／停止）", true),
    SCREENSHOT("action:screenshot", "スクリーンショット"),
    FLASHLIGHT("action:flashlight", "ライトのオン／オフ"),
    PLAY_PAUSE("action:play_pause", "音楽の再生／一時停止"),
    NEXT_TRACK("action:next", "次の曲"),
    PREVIOUS_TRACK("action:previous", "前の曲"),
    RINGER("action:ringer", "マナーモード切替", true),
    HOME("action:home", "ホームへ戻る"),
    BACK("action:back", "戻る"),
    RECENTS("action:recents", "最近使ったアプリ"),
    NOTIFICATIONS("action:notifications", "通知パネル"),
    QUICK_SETTINGS("action:quick_settings", "クイック設定"),
    LOCK("action:lock", "画面をロック");

    companion object {
        fun from(id: String?) = entries.firstOrNull { it.id == id }
    }
}
