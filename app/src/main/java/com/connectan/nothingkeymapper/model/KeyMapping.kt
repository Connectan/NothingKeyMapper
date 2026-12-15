package com.connectan.nothingkeymapper.model

/** Nothing Phone の Essential Key のスキャンコード。 */
const val ESSENTIAL_SCAN_CODE = 250

data class KeyMapping(
    val id: String,
    val keyCode: Int,
    val scanCode: Int,
    val label: String,
    val singleTapPackage: String? = null,
    val doubleTapPackage: String? = null,
    val longPressPackage: String? = null,
    val enabled: Boolean = true
) {
    val hasAction: Boolean
        get() = !singleTapPackage.isNullOrBlank() ||
            !doubleTapPackage.isNullOrBlank() ||
            !longPressPackage.isNullOrBlank()
}

data class AppInfo(
    val packageName: String,
    val appName: String
)
