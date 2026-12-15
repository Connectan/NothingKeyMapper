package com.connectan.nothingkeymapper

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.connectan.nothingkeymapper.data.PreferencesManager
import com.connectan.nothingkeymapper.model.AppInfo
import com.connectan.nothingkeymapper.model.KeyMapping
import com.connectan.nothingkeymapper.model.SpecialKey
import com.connectan.nothingkeymapper.model.KeyAction
import com.connectan.nothingkeymapper.priv.PrivilegedShell
import com.connectan.nothingkeymapper.priv.ShizukuState
import com.connectan.nothingkeymapper.priv.SystemController
import rikka.shizuku.Shizuku
import com.connectan.nothingkeymapper.service.KeyCaptureBus
import com.connectan.nothingkeymapper.util.AppUtils
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

enum class TapType { SINGLE, DOUBLE, LONG }

fun isAccessibilityServiceEnabled(context: Context): Boolean {
    if (KeyCaptureBus.isServiceConnected) return true
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
    return enabledServices.any {
        it.resolveInfo.serviceInfo.packageName == context.packageName
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { PreferencesManager(context) }

    var isServiceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var shizukuState by remember { mutableStateOf(PrivilegedShell.state()) }
    var shutterMuteEnabled by remember { mutableStateOf(prefs.isShutterMuteEnabled) }
    var mappings by remember { mutableStateOf(prefs.getKeyMappings()) }

    var showKeyCaptureDialog by remember { mutableStateOf(false) }
    var appPickerTarget by remember { mutableStateOf<Pair<String, TapType>?>(null) }
    val installedApps = remember { AppUtils.getLaunchableApps(context) }

    // 画面復帰時（設定画面から戻った時など）に権限状態を自動更新
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isServiceEnabled = isAccessibilityServiceEnabled(context)
                shizukuState = PrivilegedShell.state()
                SystemController.sync(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Shizuku の起動・停止・許可の結果をすぐ画面に反映する
    DisposableEffect(Unit) {
        val refresh = {
            shizukuState = PrivilegedShell.state()
            SystemController.sync(context)
        }
        val received = Shizuku.OnBinderReceivedListener { refresh() }
        val dead = Shizuku.OnBinderDeadListener { refresh() }
        val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        onDispose {
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permission)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nothing Key & Shutter", fontWeight = FontWeight.Bold) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showKeyCaptureDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "ボタンを追加")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                PermissionStatusCard(
                    isServiceEnabled = isServiceEnabled,
                    shizukuState = shizukuState,
                    onRefresh = {
                        isServiceEnabled = isAccessibilityServiceEnabled(context)
                        shizukuState = PrivilegedShell.state()
                        SystemController.sync(context)
                    },
                    onOpenAccessibility = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRequestShizuku = { Shizuku.requestPermission(1) },
                    onOpenShizuku = {
                        if (!AppUtils.launchApp(context, "moe.shizuku.privileged.api")) {
                            Toast.makeText(context, "Shizukuアプリが入っていません。Playストアから入れてください", Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }

            item {
                ShutterMuteCard(
                    enabled = shutterMuteEnabled,
                    status = SystemController.shutterStatus,
                    onToggle = {
                        shutterMuteEnabled = it
                        prefs.isShutterMuteEnabled = it
                        SystemController.sync(context)
                    }
                )
            }

            item {
                Text(
                    text = "ボタン割り当て (Essential Key / Glyph Matrix 等)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (mappings.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "右下の「+」ボタンから Essential Key や音量ボタンなどを登録してください。",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                items(mappings, key = { it.id }) { mapping ->
                    KeyMappingCard(
                        context = context,
                        mapping = mapping,
                        onToggle = { enabled ->
                            mappings = mappings.map {
                                if (it.id == mapping.id) it.copy(enabled = enabled) else it
                            }
                            prefs.saveKeyMappings(mappings)
                            SystemController.sync(context)
                        },
                        onDelete = {
                            mappings = mappings.filterNot { it.id == mapping.id }
                            prefs.saveKeyMappings(mappings)
                            SystemController.sync(context)
                        },
                        onPickApp = { tapType ->
                            appPickerTarget = mapping.id to tapType
                        }
                    )
                }
            }

            // カードがなくなっても復元の失敗は見えるようにする
            SpecialKey.entries
                .filter { key -> mappings.none { it.scanCode == key.scanCode } }
                .mapNotNull { key -> SystemController.suppressStatus[key.scanCode]?.takeIf { it.startsWith("⚠") }?.let { key to it } }
                .forEach { (key, status) ->
                    item { Text("${key.label} $status", color = MaterialTheme.colorScheme.error) }
                }

            item {
                Text(
                    "このアプリを削除する前に、Essential Key / Glyph Matrix の割り当てと消音をオフにしてください（元の状態に戻ります）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item { Spacer(modifier = Modifier.height(80.dp)) }
        }
    }

    if (showKeyCaptureDialog) {
        KeyCaptureDialog(
            isServiceEnabled = isServiceEnabled,
            onDismiss = {
                KeyCaptureBus.onKeyCaptured = null
                showKeyCaptureDialog = false
            },
            onKeyRegistered = { keyCode, scanCode, label ->
                val newMapping = KeyMapping(
                    id = UUID.randomUUID().toString(),
                    keyCode = keyCode,
                    scanCode = scanCode,
                    label = label
                )
                mappings = mappings.filterNot { it.keyCode == keyCode && it.scanCode == scanCode } + newMapping
                prefs.saveKeyMappings(mappings)
                SystemController.sync(context)
                showKeyCaptureDialog = false
            }
        )
    }

    appPickerTarget?.let { (mappingId, tapType) ->
        AppPickerDialog(
            apps = installedApps,
            onDismiss = { appPickerTarget = null },
            onSelect = { pkg ->
                mappings = mappings.map { m ->
                    if (m.id != mappingId) m
                    else when (tapType) {
                        TapType.SINGLE -> m.copy(singleTapPackage = pkg)
                        TapType.DOUBLE -> m.copy(doubleTapPackage = pkg)
                        TapType.LONG -> m.copy(longPressPackage = pkg)
                    }
                }
                prefs.saveKeyMappings(mappings)
                SystemController.sync(context)
                appPickerTarget = null
            }
        )
    }
}

@Composable
fun PermissionStatusCard(
    isServiceEnabled: Boolean,
    shizukuState: ShizukuState,
    onRefresh: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestShizuku: () -> Unit,
    onOpenShizuku: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("権限ステータス", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = onRefresh) { Text("再確認") }
            }

            StatusRow(
                ok = isServiceEnabled,
                text = if (isServiceEnabled) "ユーザー補助: 有効" else "ユーザー補助: 無効",
                button = "設定を開く",
                onClick = onOpenAccessibility
            )
            StatusRow(
                ok = shizukuState == ShizukuState.READY,
                text = when (shizukuState) {
                    ShizukuState.READY -> "Shizuku: 接続済み"
                    ShizukuState.NO_PERMISSION -> "Shizuku: 未許可"
                    ShizukuState.NOT_RUNNING -> "Shizuku: 停止中"
                },
                button = if (shizukuState == ShizukuState.NO_PERMISSION) "許可する" else "Shizukuを開く",
                onClick = if (shizukuState == ShizukuState.NO_PERMISSION) onRequestShizuku else onOpenShizuku
            )
            Text(
                "スマホを再起動したら、Shizukuを起動し直してください（シャッター消音に必要です）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun StatusRow(ok: Boolean, text: String, button: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        if (!ok) {
            Button(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
fun ShutterMuteCard(enabled: Boolean, status: String, onToggle: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("シャッター音 強制ミュート", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "シャッター音・録画開始音だけを消します（他の音量は変えません）",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun KeyMappingCard(
    context: Context,
    mapping: KeyMapping,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onPickApp: (TapType) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(mapping.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "KeyCode: ${mapping.keyCode} / ScanCode: ${mapping.scanCode}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = mapping.enabled, onCheckedChange = onToggle)
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "削除")
                    }
                }
            }

            SystemController.suppressStatus[mapping.scanCode]?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider()

            ActionRow("シングルタップ", AppUtils.getAppName(context, mapping.singleTapPackage)) {
                onPickApp(TapType.SINGLE)
            }
            ActionRow("ダブルタップ", AppUtils.getAppName(context, mapping.doubleTapPackage)) {
                onPickApp(TapType.DOUBLE)
            }
            ActionRow("長押し", AppUtils.getAppName(context, mapping.longPressPackage)) {
                onPickApp(TapType.LONG)
            }
        }
    }
}

@Composable
fun ActionRow(title: String, appName: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(
            appName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun KeyCaptureDialog(
    isServiceEnabled: Boolean,
    onDismiss: () -> Unit,
    onKeyRegistered: (keyCode: Int, scanCode: Int, label: String) -> Unit
) {
    var capturedKeyCode by remember { mutableStateOf<Int?>(null) }
    var capturedScanCode by remember { mutableStateOf<Int?>(null) }
    var label by remember { mutableStateOf("Essential Key") }

    DisposableEffect(isServiceEnabled) {
        if (isServiceEnabled) {
            KeyCaptureBus.onKeyCaptured = { keyCode, scanCode ->
                capturedKeyCode = keyCode
                capturedScanCode = scanCode
                val special = SpecialKey.from(scanCode)
                val name = KeyEvent.keyCodeToString(keyCode)
                if (special != null) {
                    label = special.label
                } else if (name != "KEYCODE_UNKNOWN") {
                    label = name.removePrefix("KEYCODE_")
                }
            }
        }
        onDispose {
            KeyCaptureBus.onKeyCaptured = null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ボタンを検出") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isServiceEnabled) {
                    Text(
                        "ユーザー補助サービスが無効なため自動検出できません。先にユーザー補助を有効にしてください。",
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (capturedKeyCode == null) {
                    Text("割り当てたい物理ボタン（Essential Key・Glyph Matrixボタンなど）を1回押してください...")
                } else {
                    Text("検出成功！ KeyCode: $capturedKeyCode, ScanCode: $capturedScanCode")
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("ボタン名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = capturedKeyCode != null,
                onClick = {
                    onKeyRegistered(
                        capturedKeyCode ?: 0,
                        capturedScanCode ?: 0,
                        label.ifBlank { "Custom Key" }
                    )
                }
            ) {
                Text("登録")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("キャンセル") }
        }
    )
}

@Composable
fun PickerHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
fun AppPickerDialog(
    apps: List<AppInfo>,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("割り当てる操作を選択") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                item {
                    ListItem(
                        headlineContent = { Text("未設定（なし）") },
                        modifier = Modifier.clickable { onSelect(null) }
                    )
                    HorizontalDivider()
                    PickerHeader("操作")
                }
                items(KeyAction.entries, key = { it.id }) { action ->
                    ListItem(
                        headlineContent = { Text(action.label) },
                        supportingContent = if (action.needsShizuku) {
                            { Text("Shizukuが必要", style = MaterialTheme.typography.bodySmall) }
                        } else null,
                        modifier = Modifier.clickable { onSelect(action.id) }
                    )
                }
                item {
                    HorizontalDivider()
                    PickerHeader("アプリを起動")
                }
                items(apps, key = { it.packageName }) { app ->
                    ListItem(
                        headlineContent = { Text(app.appName) },
                        supportingContent = { Text(app.packageName, style = MaterialTheme.typography.bodySmall) },
                        modifier = Modifier.clickable { onSelect(app.packageName) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}
