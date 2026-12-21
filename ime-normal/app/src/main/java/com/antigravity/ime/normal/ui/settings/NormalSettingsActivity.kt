package com.antigravity.ime.normal.ui.settings

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.ime.normal.core.AppIconManager
import com.antigravity.ime.normal.core.AppIconPreset
import com.antigravity.ime.normal.core.AutoInputMode
import com.antigravity.ime.normal.core.BackgroundType
import com.antigravity.ime.normal.core.GridCellRole
import com.antigravity.ime.normal.core.GridHitTester
import com.antigravity.ime.normal.core.Key1Mode
import com.antigravity.ime.normal.core.NormalPrefs
import com.antigravity.ime.normal.core.NormalPrefsSnapshot
import com.antigravity.ime.normal.core.SpecialCharConfig
import com.antigravity.ime.normal.data.CustomDictEntryEntity
import com.antigravity.ime.normal.data.ImeDataRepository
import com.antigravity.ime.normal.data.ImportExportManager
import com.antigravity.ime.normal.data.KaomojiCategory
import com.antigravity.ime.normal.data.KaomojiPresetCatalog
import com.antigravity.ime.normal.data.TextCategoryEntity
import com.antigravity.ime.normal.data.TextPoolItemEntity
import com.antigravity.ime.normal.data.WordPos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class NormalSettingsActivity : ComponentActivity() {

    private lateinit var prefs: NormalPrefs
    private lateinit var repository: ImeDataRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = NormalPrefs(this)
        repository = ImeDataRepository.getInstance(this)

        setContent {
            ComeTypeTheme {
                NormalSettingsScreen(prefs = prefs, repository = repository)
            }
        }
    }
}

@Composable
private fun ComeTypeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = Color(0xFF60A5FA),
            onPrimary = Color(0xFF0B1120),
            primaryContainer = Color(0xFF1E3A5F),
            onPrimaryContainer = Color(0xFFDBEAFE),
            secondary = Color(0xFF94A3B8),
            background = Color(0xFF0F1117),
            onBackground = Color(0xFFF1F5F9),
            surface = Color(0xFF181C26),
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = Color(0xFF232938),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF334155),
            outlineVariant = Color(0xFF2A3142)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF2563EB),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDBEAFE),
            onPrimaryContainer = Color(0xFF1E3A8A),
            secondary = Color(0xFF475569),
            background = Color(0xFFF6F7FB),
            onBackground = Color(0xFF0F172A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFEEF2F7),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
            outlineVariant = Color(0xFFE2E8F0)
        )
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

@Composable
private fun SettingsSectionCard(
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!title.isNullOrEmpty()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

@Composable
private fun StatusPill(label: String, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NormalSettingsScreen(
    prefs: NormalPrefs,
    repository: ImeDataRepository
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf(prefs.snapshot()) }

    fun refreshSnap() {
        snap = prefs.snapshot()
    }

    fun showMsg(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val tabs = listOf("ホーム・Auto", "キー配置", "定型文", "日本語・辞書", "見た目")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("C₀meType", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                StatusPill("LTS", highlighted = true)
                            }
                            Text(
                                "プロファイル: ${snap.activeProfileName}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }

            when (selectedTab) {
                0 -> BasicAndSpecialCharsTab(
                    snap = snap,
                    prefs = prefs,
                    onPrefsChanged = ::refreshSnap
                )
                1 -> PerKeyTextTab(
                    snap = snap,
                    prefs = prefs,
                    onPrefsChanged = ::refreshSnap,
                    onMessage = ::showMsg
                )
                2 -> TextPoolTab(
                    snap = snap,
                    prefs = prefs,
                    repository = repository,
                    onPrefsChanged = ::refreshSnap,
                    onMessage = ::showMsg
                )
                3 -> MozcAndDictTab(
                    snap = snap,
                    prefs = prefs,
                    repository = repository,
                    onPrefsChanged = ::refreshSnap,
                    onMessage = ::showMsg
                )
                4 -> BackgroundAndAppearanceTab(
                    snap = snap,
                    prefs = prefs,
                    onPrefsChanged = ::refreshSnap,
                    onMessage = ::showMsg
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasicAndSpecialCharsTab(
    snap: NormalPrefsSnapshot,
    prefs: NormalPrefs,
    onPrefsChanged: () -> Unit
) {
    val context = LocalContext.current
    var testText by remember { mutableStateOf("") }
    var customNl by remember(snap.customNewlineSpec) { mutableStateOf(snap.customNewlineSpec) }
    var customWs by remember(snap.customWhitespaceSpec) { mutableStateOf(snap.customWhitespaceSpec) }
    var autoFixed by remember(snap.autoFixedText) { mutableStateOf(snap.autoFixedText) }
    var autoLines by remember(snap.autoCustomRandomLines) { mutableStateOf(snap.autoCustomRandomLines.joinToString("\n")) }
    var showAutoKaomojiPicker by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var showComeTypeLicenseDialog by remember { mutableStateOf(false) }
    var showCreateProfileDialog by remember { mutableStateOf(false) }
    var showRenameProfileDialog by remember { mutableStateOf(false) }
    var profileNameInput by remember { mutableStateOf("") }

    val imeEnabled = remember(snap) {
        runCatching {
            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.any { it.packageName == context.packageName }
        }.getOrDefault(false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsSectionCard(
            title = if (imeEnabled) "キーボードは有効です" else "まずはキーボードを有効にしましょう",
            subtitle = if (imeEnabled) {
                "下の「2. 切替」から C₀meType または C₀meType Auto を選んで使えます"
            } else {
                "端末の設定で C₀meType を ON にしてから切り替えてください"
            }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                ) {
                    Text("1. 有効化", fontSize = 13.sp)
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    }
                ) {
                    Text("2. 切替", fontSize = 13.sp)
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    label = if (snap.jpInputLayout == "flick12") "配列: 12キーフリック" else "配列: QWERTY",
                    highlighted = true
                )
                StatusPill(
                    label = if (snap.showNumberRow) "数字行: ON" else "数字行: OFF"
                )
                StatusPill(
                    label = if (snap.autoSendEnabled) "自動送信: ON" else "自動送信: OFF",
                    highlighted = snap.autoSendEnabled
                )
                StatusPill(
                    label = when (snap.oneHandedMode) {
                        "left" -> "片手: 左寄せ"
                        "right" -> "片手: 右寄せ"
                        else -> "片手: 標準"
                    }
                )
            }
        }

        SettingsSectionCard(
            title = "プロファイル切替・管理（${snap.profiles.size}/${NormalPrefs.MAX_PROFILES}件）",
            subtitle = "キー配置・個別テキスト・背景・特殊文字・自動入力設定をプロファイルごとに保存して切り替えられます"
        ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            snap.profiles.forEach { profile ->
                FilterChip(
                    selected = profile.id == snap.activeProfileId,
                    onClick = {
                        prefs.switchProfile(profile.id)
                        onPrefsChanged()
                    },
                    label = { Text(profile.name) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                enabled = snap.profiles.size < NormalPrefs.MAX_PROFILES,
                onClick = {
                    profileNameInput = "プロファイル ${snap.profiles.size + 1}"
                    showCreateProfileDialog = true
                }
            ) {
                Text("複製して新規作成")
            }
            OutlinedButton(
                onClick = {
                    profileNameInput = snap.activeProfileName
                    showRenameProfileDialog = true
                }
            ) {
                Text("名前変更")
            }
            OutlinedButton(
                enabled = snap.profiles.size > 1,
                onClick = {
                    prefs.deleteProfile(snap.activeProfileId)
                    onPrefsChanged()
                }
            ) {
                Text("削除")
            }
        }
        }

        SettingsSectionCard(title = "入力動作・特殊文字") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("超高速描画モード", fontWeight = FontWeight.Bold)
                Text(
                    "RGB565事前焼き付け描画・不透明ベタ塗り・背景動画/画像バイパスで描画負荷を最小化",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = snap.ultraFastRenderMode,
                onCheckedChange = {
                    prefs.setUltraFastRenderMode(it)
                    onPrefsChanged()
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("クリップボード履歴バーを有効にする", fontWeight = FontWeight.Bold)
                Text(
                    "コピー履歴をツールバー📋から即貼り付け・ピン留め（パスワード等機密クリップは除外）",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = snap.clipboardHistoryEnabled,
                onCheckedChange = {
                    prefs.setClipboardHistoryEnabled(it)
                    onPrefsChanged()
                }
            )
        }
        OutlinedButton(onClick = {
            com.antigravity.ime.normal.core.ClipboardHistoryStore(context).clearUnpinned()
        }) {
            Text("クリップボード未ピン履歴を消去")
        }

        HorizontalDivider()
        Text("キー「1」の動作モード", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = snap.key1Mode == Key1Mode.FIXED,
                onClick = {
                    prefs.setKey1Mode(Key1Mode.FIXED)
                    onPrefsChanged()
                }
            )
            Text("固定テキスト")
            Spacer(Modifier.width(16.dp))
            RadioButton(
                selected = snap.key1Mode == Key1Mode.SELECTED_RANDOM,
                onClick = {
                    prefs.setKey1Mode(Key1Mode.SELECTED_RANDOM)
                    onPrefsChanged()
                }
            )
            Text("選択ランダム")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("ランダム抽選で連続重複を避ける")
            Switch(
                checked = snap.avoidConsecutiveDuplicate,
                onCheckedChange = {
                    prefs.setAvoidConsecutiveDuplicate(it)
                    onPrefsChanged()
                }
            )
        }

        HorizontalDivider()
        Text("Enterキー（特殊改行・\\n不使用）", style = MaterialTheme.typography.titleMedium)
        Text(
            "誤送信防止のためEnterでは送信せず、変換確定または以下の特殊改行のみを出力します。",
            style = MaterialTheme.typography.bodySmall
        )
        SpecialCharConfig.NewlinePreset.entries.forEach { preset ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        prefs.setNewlinePreset(preset.id)
                        onPrefsChanged()
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = snap.newlinePresetId == preset.id,
                    onClick = {
                        prefs.setNewlinePreset(preset.id)
                        onPrefsChanged()
                    }
                )
                Text(preset.label)
            }
        }
        if (snap.newlinePresetId == SpecialCharConfig.NewlinePreset.CUSTOM.id) {
            OutlinedTextField(
                value = customNl,
                onValueChange = {
                    customNl = it
                    prefs.setCustomNewlineSpec(it)
                    onPrefsChanged()
                },
                label = { Text("カスタム改行 (例: \\u2029, U+0020U+200CU+2029 / \\nは自動除外)") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("検索欄のみEnterで検索実行を許可")
            Switch(
                checked = snap.allowSearchAction,
                onCheckedChange = {
                    prefs.setAllowSearchAction(it)
                    onPrefsChanged()
                }
            )
        }

        HorizontalDivider()
        Text("Spaceキー（特殊空白）", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpecialCharConfig.WhitespacePreset.entries.forEach { preset ->
                FilterChip(
                    selected = snap.whitespacePresetId == preset.id,
                    onClick = {
                        prefs.setWhitespacePreset(preset.id)
                        onPrefsChanged()
                    },
                    label = { Text(preset.label) }
                )
            }
        }
        if (snap.whitespacePresetId == SpecialCharConfig.WhitespacePreset.CUSTOM.id) {
            OutlinedTextField(
                value = customWs,
                onValueChange = {
                    customWs = it
                    prefs.setCustomWhitespaceSpec(it)
                    onPrefsChanged()
                },
                label = { Text("カスタム空白 (例: U+0020U+200C または \\u3000)") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        HorizontalDivider()
        Text("自動入力キーボード設定（開いた瞬間に自動入力）", style = MaterialTheme.typography.titleMedium)
        Text(
            "IME切替で『C₀meType Auto』を選ぶと、開いた瞬間に自動入力します。",
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AutoInputMode.entries.forEach { mode ->
                FilterChip(
                    selected = snap.autoInputMode == mode,
                    onClick = {
                        prefs.setAutoInputMode(mode)
                        onPrefsChanged()
                    },
                    label = { Text(mode.label, fontSize = 11.sp) }
                )
            }
        }
        if (snap.autoInputMode == AutoInputMode.FIXED) {
            OutlinedTextField(
                value = autoFixed,
                onValueChange = {
                    autoFixed = it
                    prefs.setAutoFixedText(it)
                    onPrefsChanged()
                },
                label = { Text("自動入力する指定メッセージ（空欄ならテキストプールの固定項目）") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { showAutoKaomojiPicker = true }) {
                Text("顔文字プリセットから挿入")
            }
        } else if (snap.autoInputMode == AutoInputMode.CUSTOM_RANDOM) {
            OutlinedTextField(
                value = autoLines,
                onValueChange = {
                    autoLines = it
                    prefs.setAutoCustomRandomLines(it.split('\n', '\r').filter { l -> l.isNotEmpty() })
                    onPrefsChanged()
                },
                label = { Text("専用ランダム候補（1行につき1メッセージ）") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { showAutoKaomojiPicker = true }) {
                Text("顔文字プリセットから行追加")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("キーボード描写を減らす（最速モード）", fontWeight = FontWeight.Bold)
                Text(
                    "ONにすると C₀meType Auto のキーや背景を表示・再描画せず、入力欄を開いた瞬間に最速で自動入力します",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = snap.autoReduceKeyboardRender,
                onCheckedChange = {
                    prefs.setAutoReduceKeyboardRender(it)
                    onPrefsChanged()
                }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("自動送信（IMF 経由で送信シグナルを送る）", fontWeight = FontWeight.Bold)
                Text(
                    "自動入力の直後に InputConnection（IMF）経由で送信アクション（IME_ACTION_SEND / Enter）を自動送信します",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = snap.autoSendEnabled,
                onCheckedChange = {
                    prefs.setAutoSendEnabled(it)
                    onPrefsChanged()
                }
            )
        }
        if (snap.autoSendEnabled) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0 to "0ms（最速）", 50 to "50ms", 100 to "100ms", 200 to "200ms").forEach { (ms, label) ->
                    if (snap.autoSendDelayMs == ms) {
                        Button(onClick = {
                            prefs.setAutoSendDelayMs(ms)
                            onPrefsChanged()
                        }) { Text(label, fontSize = 12.sp) }
                    } else {
                        OutlinedButton(onClick = {
                            prefs.setAutoSendDelayMs(ms)
                            onPrefsChanged()
                        }) { Text(label, fontSize = 12.sp) }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text("自動送信アプリフィルター", fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                com.antigravity.ime.normal.core.AutoSendFilterMode.entries.forEach { mode ->
                    if (snap.autoSendFilterMode == mode) {
                        Button(onClick = {
                            prefs.setAutoSendFilterMode(mode)
                            onPrefsChanged()
                        }) { Text(mode.label, fontSize = 12.sp) }
                    } else {
                        OutlinedButton(onClick = {
                            prefs.setAutoSendFilterMode(mode)
                            onPrefsChanged()
                        }) { Text(mode.label, fontSize = 12.sp) }
                    }
                }
            }

            if (snap.autoSendFilterMode != com.antigravity.ime.normal.core.AutoSendFilterMode.ALL) {
                var showAppPicker by remember { mutableStateOf(false) }
                var manualPkg by remember { mutableStateOf("") }
                var appSearch by remember { mutableStateOf("") }
                val configured = snap.autoSendFilterPackages

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(onClick = { showAppPicker = true }) {
                        Text("インストール済みアプリから選択", fontSize = 12.sp)
                    }
                    if (snap.lastAutoPackageName.isNotEmpty() && snap.lastAutoPackageName !in configured) {
                        OutlinedButton(onClick = {
                            prefs.setAutoSendFilterPackages(configured + snap.lastAutoPackageName)
                            onPrefsChanged()
                            android.widget.Toast.makeText(
                                context,
                                "追加しました: ${snap.lastAutoPackageName}",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }) {
                            Text("直前のアプリを追加: ${snap.lastAutoPackageName}", fontSize = 11.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = manualPkg,
                        onValueChange = { manualPkg = it },
                        label = { Text("パッケージ名を手動追加") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = {
                        val clean = manualPkg.trim()
                        if (clean.isNotEmpty()) {
                            prefs.setAutoSendFilterPackages(configured + clean)
                            manualPkg = ""
                            onPrefsChanged()
                        }
                    }) { Text("追加") }
                }

                if (configured.isEmpty()) {
                    Text(
                        if (snap.autoSendFilterMode == com.antigravity.ime.normal.core.AutoSendFilterMode.ALLOWLIST) {
                            "登録なし（現在は自動送信されません）"
                        } else {
                            "除外アプリなし（すべてのアプリで自動送信）"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    configured.forEach { pkg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(pkg, modifier = Modifier.weight(1f), fontSize = 12.sp)
                            OutlinedButton(onClick = {
                                prefs.setAutoSendFilterPackages(configured.filter { it != pkg })
                                onPrefsChanged()
                            }) { Text("削除", fontSize = 11.sp) }
                        }
                    }
                }

                if (showAppPicker) {
                    val installedApps = remember {
                        val pm = context.packageManager
                        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        pm.queryIntentActivities(q, 0)
                            .mapNotNull { ri ->
                                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                                if (pkg == context.packageName) return@mapNotNull null
                                val label = ri.loadLabel(pm)?.toString()?.ifBlank { pkg } ?: pkg
                                pkg to label
                            }
                            .distinctBy { it.first }
                            .sortedBy { it.second.lowercase() }
                    }
                    var tempSelected by remember(showAppPicker) {
                        mutableStateOf(configured.toSet())
                    }
                    AlertDialog(
                        onDismissRequest = { showAppPicker = false },
                        title = { Text("自動送信フィルター対象アプリ") },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth().height(340.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = appSearch,
                                    onValueChange = { appSearch = it },
                                    label = { Text("アプリ名・パッケージ検索") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val filtered = installedApps.filter { (pkg, label) ->
                                    appSearch.isBlank() ||
                                        label.contains(appSearch, ignoreCase = true) ||
                                        pkg.contains(appSearch, ignoreCase = true)
                                }
                                Column(
                                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                                ) {
                                    filtered.forEach { (pkg, label) ->
                                        val checked = pkg in tempSelected
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                tempSelected = if (checked) tempSelected - pkg else tempSelected + pkg
                                            }.padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = { on ->
                                                    tempSelected = if (on) tempSelected + pkg else tempSelected - pkg
                                                }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                                Text(pkg, fontSize = 10.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = {
                                prefs.setAutoSendFilterPackages(tempSelected.toList())
                                showAppPicker = false
                                onPrefsChanged()
                            }) { Text("保存") }
                        },
                        dismissButton = {
                            OutlinedButton(onClick = { showAppPicker = false }) { Text("キャンセル") }
                        }
                    )
                }
            }
        }
        }

        SettingsSectionCard(
            title = "入力テスト欄 (${testText.length} 文字)",
            subtitle = "実際のキーボード操作・予測変換・特殊文字をここで試せます"
        ) {
            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                label = { Text("ここでキー1/2・Mozc・特殊空白/改行をテスト") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { testText = "" }) {
                Text("テスト欄をクリア")
            }
        }

        SettingsSectionCard(title = "アプリ情報・ライセンス") {
            Text(
                "アプリ名: C₀meType\n作成者: NormC₀lor\nライセンス: All Rights Reserved（AI学習・再配布・二次配布の一切を禁止）\nサードパーティ: Mozc License (BSD 3-Clause) / SudachiDict (Apache-2.0)",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { showComeTypeLicenseDialog = true }
                ) {
                    Text("C₀meTypeライセンス")
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { showLicenseDialog = true }
                ) {
                    Text("Mozcライセンス全文")
                }
            }
        }
    }

    if (showCreateProfileDialog) {
        AlertDialog(
            onDismissRequest = { showCreateProfileDialog = false },
            title = { Text("新規プロファイル作成") },
            text = {
                OutlinedTextField(
                    value = profileNameInput,
                    onValueChange = { profileNameInput = it },
                    label = { Text("プロファイル名") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val created = prefs.createProfile(profileNameInput, cloneCurrent = true)
                    if (created != null) onPrefsChanged()
                    showCreateProfileDialog = false
                }) { Text("作成") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateProfileDialog = false }) { Text("キャンセル") }
            }
        )
    }

    if (showRenameProfileDialog) {
        AlertDialog(
            onDismissRequest = { showRenameProfileDialog = false },
            title = { Text("プロファイル名を変更") },
            text = {
                OutlinedTextField(
                    value = profileNameInput,
                    onValueChange = { profileNameInput = it },
                    label = { Text("新しいプロファイル名") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.renameProfile(snap.activeProfileId, profileNameInput)
                    onPrefsChanged()
                    showRenameProfileDialog = false
                }) { Text("変更") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameProfileDialog = false }) { Text("キャンセル") }
            }
        )
    }

    if (showComeTypeLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showComeTypeLicenseDialog = false },
            title = { Text("C₀meType License (All Rights Reserved)") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(COMETYPE_LICENSE_TEXT, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showComeTypeLicenseDialog = false }) {
                    Text("閉じる")
                }
            }
        )
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Mozc License (BSD 3-Clause)") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(MOZC_LICENSE_TEXT, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text("閉じる")
                }
            }
        )
    }

    if (showAutoKaomojiPicker) {
        KaomojiPresetPickerDialog(
            title = "自動入力用テキストに顔文字プリセットを挿入",
            onSelect = { kaomoji ->
                if (snap.autoInputMode == AutoInputMode.FIXED) {
                    autoFixed = kaomoji
                    prefs.setAutoFixedText(kaomoji)
                } else {
                    autoLines = if (autoLines.isBlank()) kaomoji else "$autoLines\n$kaomoji"
                    prefs.setAutoCustomRandomLines(autoLines.split('\n', '\r').filter { l -> l.isNotEmpty() })
                }
                onPrefsChanged()
                showAutoKaomojiPicker = false
            },
            onDismiss = { showAutoKaomojiPicker = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextPoolTab(
    snap: NormalPrefsSnapshot,
    prefs: NormalPrefs,
    repository: ImeDataRepository,
    onPrefsChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by repository.observeCategories().collectAsState(initial = emptyList())
    val items by repository.observePoolItems().collectAsState(initial = emptyList())

    var selectedCatId by remember { mutableStateOf<Long?>(null) }
    var newCategoryName by remember { mutableStateOf("") }
    var newItemText by remember { mutableStateOf("") }
    var newItemKey1Random by remember { mutableStateOf(true) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var bulkText by remember { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<TextPoolItemEntity?>(null) }
    var showSimejiPicker by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = withContext(Dispatchers.IO) { repository.exportPoolJson(snap.fixedItemId) }
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            onMessage("テキストプールをJSONエクスポートしました")
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                }
                val newFixed = withContext(Dispatchers.IO) { repository.importPoolJson(json, replaceExisting = false) }
                if (newFixed != null) {
                    prefs.setFixedItemId(newFixed)
                    onPrefsChanged()
                }
                onMessage("JSONをインポートしました")
            } catch (e: Exception) {
                onMessage("インポート失敗: ${e.message}")
            }
        }
    }

    val visibleItems = remember(items, selectedCatId) {
        if (selectedCatId == null) items else items.filter { it.categoryId == selectedCatId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = newCategoryName,
                onValueChange = { newCategoryName = it },
                label = { Text("新規カテゴリ名") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                val n = newCategoryName
                newCategoryName = ""
                scope.launch { repository.addCategory(n) }
            }) { Text("追加") }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = selectedCatId == null,
                onClick = { selectedCatId = null },
                label = { Text("すべて (${items.size})") }
            )
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCatId == cat.id,
                    onClick = { selectedCatId = cat.id },
                    label = { Text(cat.name) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newItemText,
                onValueChange = { newItemText = it },
                label = { Text("追加テキスト") },
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                val t = newItemText
                if (t.isNotEmpty()) {
                    newItemText = ""
                    scope.launch {
                        val id = repository.addPoolItem(selectedCatId, t, newItemKey1Random)
                        if (snap.fixedItemId <= 0L) {
                            prefs.setFixedItemId(id)
                            onPrefsChanged()
                        }
                    }
                }
            }) { Text("登録") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = newItemKey1Random, onCheckedChange = { newItemKey1Random = it })
            Text("キー1選択乱", modifier = Modifier.weight(1f), fontSize = 12.sp)
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                onClick = { showSimejiPicker = true }
            ) { Text("顔文字プリセット", fontSize = 11.sp) }
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                onClick = { showBulkDialog = true }
            ) { Text("一括", fontSize = 11.sp) }
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                onClick = { exportLauncher.launch("cometype_pool.json") }
            ) { Text("書出", fontSize = 11.sp) }
            OutlinedButton(
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
            ) { Text("読込", fontSize = 11.sp) }
        }

        HorizontalDivider()

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(visibleItems, key = { it.id }) { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = snap.fixedItemId == item.id,
                        onClick = {
                            prefs.setFixedItemId(item.id)
                            onPrefsChanged()
                        }
                    )
                    Checkbox(
                        checked = item.isSelectedForKey1Random,
                        onCheckedChange = { checked ->
                            scope.launch {
                                repository.updatePoolItem(item.copy(isSelectedForKey1Random = checked))
                            }
                        }
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { editingItem = item }
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(item.text, maxLines = 2)
                        Text(
                            text = buildString {
                                if (snap.fixedItemId == item.id) append("[固定] ")
                                if (item.isSelectedForKey1Random) append("[選択乱] ")
                                append("[全乱]")
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(onClick = {
                        scope.launch { repository.deletePoolItem(item) }
                    }) { Text("削除") }
                }
                HorizontalDivider()
            }
        }
    }

    if (showBulkDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDialog = false },
            title = { Text("改行区切りテキストで一括追加") },
            text = {
                OutlinedTextField(
                    value = bulkText,
                    onValueChange = { bulkText = it },
                    label = { Text("1行につき1アイテムとして登録") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = ImportExportManager.parseBulkLines(bulkText, selectedCatId, newItemKey1Random)
                    bulkText = ""
                    showBulkDialog = false
                    scope.launch {
                        repository.addBulkPoolItems(parsed)
                        onMessage("${parsed.size} 件を追加しました")
                    }
                }) { Text("追加") }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDialog = false }) { Text("キャンセル") }
            }
        )
    }

    editingItem?.let { target ->
        var editVal by remember(target.id) { mutableStateOf(target.text) }
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("テキスト編集") },
            text = {
                OutlinedTextField(
                    value = editVal,
                    onValueChange = { editVal = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    editingItem = null
                    if (editVal.isNotEmpty()) {
                        scope.launch { repository.updatePoolItem(target.copy(text = editVal)) }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) { Text("キャンセル") }
            }
        )
    }

    if (showSimejiPicker) {
        KaomojiPresetPickerDialog(
            title = "顔文字プリセットからテキストプールへ追加",
            batchButtonLabel = "表示中の顔をまとめてプール登録",
            onSelect = { kaomoji ->
                showSimejiPicker = false
                scope.launch {
                    val id = repository.addPoolItem(selectedCatId, kaomoji, newItemKey1Random)
                    if (snap.fixedItemId <= 0L) {
                        prefs.setFixedItemId(id)
                        onPrefsChanged()
                    }
                    onMessage("プールへ追加しました: $kaomoji")
                }
            },
            onBatchSelect = { catName, batchItems ->
                showSimejiPicker = false
                scope.launch {
                    val entities = batchItems.map {
                        TextPoolItemEntity(
                            categoryId = selectedCatId,
                            text = it,
                            isSelectedForKey1Random = newItemKey1Random
                        )
                    }
                    repository.addBulkPoolItems(entities)
                    onMessage("「${catName}」から ${entities.size} 件をプールへ登録しました")
                }
            },
            onDismiss = { showSimejiPicker = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MozcAndDictTab(
    snap: NormalPrefsSnapshot,
    prefs: NormalPrefs,
    repository: ImeDataRepository,
    onPrefsChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by repository.observeCustomDict().collectAsState(initial = emptyList())

    var searchQuery by remember { mutableStateOf("") }
    var sortByReading by remember { mutableStateOf(true) }
    var newReading by remember { mutableStateOf("") }
    var newWord by remember { mutableStateOf("") }
    var newPos by remember { mutableStateOf(WordPos.NOUN) }
    var posMenuExpanded by remember { mutableStateOf(false) }
    var extraDicts by remember { mutableStateOf(repository.listExtraDicts()) }

    val extraDictLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onMessage("固有名詞・拡張辞書を読み込み中...")
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "固有名詞辞書"
            val result = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    repository.installExtraDict(fileName, stream)
                }
            }
            extraDicts = repository.listExtraDicts()
            if (result != null && result.entryCount > 0) {
                onMessage("「${result.meta?.name}」(${result.detectedFormat}) ${result.entryCount}語を追加しました")
            } else {
                onMessage("有効な辞書データが見つかりませんでした")
            }
        }
    }

    val exportTsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/tab-separated-values")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val tsv = withContext(Dispatchers.IO) { repository.exportCustomDictTsv() }
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(tsv.toByteArray(Charsets.UTF_8)) }
            }
            onMessage("カスタム辞書をTSVエクスポートしました")
        }
    }

    val importTsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val tsv = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
            }
            val added = withContext(Dispatchers.IO) { repository.importCustomDictTsv(tsv) }
            onMessage("$added 件の辞書エントリをインポートしました")
        }
    }

    val sudachiFullLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onMessage("SudachiDict Full を読み込み中...")
            val count = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    repository.installSudachiFullFromStream(stream)
                } ?: 0
            }
            onPrefsChanged()
            if (count > 0) {
                onMessage("SudachiDict Full を導入しました（+$count 語）")
            } else {
                onMessage("有効な辞書データが見つかりませんでした")
            }
        }
    }

    val filtered = remember(entries, searchQuery, sortByReading) {
        val q = searchQuery.trim()
        val list = if (q.isEmpty()) entries else {
            entries.filter {
                it.reading.contains(q, ignoreCase = true) || it.word.contains(q, ignoreCase = true)
            }
        }
        if (sortByReading) list.sortedBy { it.reading } else list.sortedBy { it.word }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("日本語キーボード配列", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("qwerty" to "QWERTY（ローマ字）", "flick12" to "12キー フリック").forEach { (id, label) ->
                if (snap.jpInputLayout == id) {
                    Button(onClick = {
                        prefs.setJpInputLayout(id)
                        onPrefsChanged()
                    }) { Text(label, fontSize = 12.sp) }
                } else {
                    OutlinedButton(onClick = {
                        prefs.setJpInputLayout(id)
                        onPrefsChanged()
                    }) { Text(label, fontSize = 12.sp) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("QWERTY に数字行を表示（1〜0）")
            Switch(
                checked = snap.showNumberRow,
                onCheckedChange = {
                    prefs.setShowNumberRow(it)
                    onPrefsChanged()
                }
            )
        }
        Text("片手モード", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("off" to "標準", "left" to "左寄せ", "right" to "右寄せ").forEach { (id, label) ->
                if (snap.oneHandedMode == id) {
                    Button(onClick = {
                        prefs.setOneHandedMode(id)
                        onPrefsChanged()
                    }) { Text(label, fontSize = 12.sp) }
                } else {
                    OutlinedButton(onClick = {
                        prefs.setOneHandedMode(id)
                        onPrefsChanged()
                    }) { Text(label, fontSize = 12.sp) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("英語モードでスペース2回押し → \". \"")
            Switch(
                checked = snap.autoSpacePeriodEn,
                onCheckedChange = {
                    prefs.setAutoSpacePeriodEn(it)
                    onPrefsChanged()
                }
            )
        }
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("変換学習履歴を有効にする")
            Switch(
                checked = snap.learningEnabled,
                onCheckedChange = {
                    prefs.setLearningEnabled(it)
                    repository.mozcBackend.setLearningEnabled(it)
                    onPrefsChanged()
                }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                repository.clearHistoryFromSettings()
                onMessage("Mozc学習履歴を全消去しました")
            }) { Text("学習履歴を全消去") }
            OutlinedButton(onClick = { exportTsvLauncher.launch("mozc_user_dict.tsv") }) { Text("TSV書出") }
            OutlinedButton(onClick = { importTsvLauncher.launch(arrayOf("text/*", "*/*")) }) {
                Text("外部辞書読込 (Gboard/MS-IME/SKK)")
            }
        }

        HorizontalDivider()
        Text("SudachiDict 辞書エディション（Core / Full）", fontWeight = FontWeight.Bold)
        Text(
            if (snap.sudachiDictTier == com.antigravity.ime.normal.core.SudachiDictTier.FULL) {
                "現在: SudachiDict Full（拡張辞書有効: +${snap.sudachiFullEntryCount}語）"
            } else {
                "現在: SudachiDict Core（標準内蔵）"
            },
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { sudachiFullLauncher.launch(arrayOf("*/*")) }) {
                Text("SudachiDict Full を導入 (.tsv.gz / .tsv)", fontSize = 12.sp)
            }
            OutlinedButton(onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/normclor/ComeType/releases"))
                context.startActivity(intent)
            }) {
                Text("GitHub Releases から Full 辞書を取得", fontSize = 12.sp)
            }
            OutlinedButton(
                enabled = snap.sudachiDictTier == com.antigravity.ime.normal.core.SudachiDictTier.FULL,
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { repository.revertToSudachiCore() }
                        onPrefsChanged()
                        onMessage("SudachiDict Core（標準）に戻しました")
                    }
                }
            ) {
                Text("Core に戻す", fontSize = 12.sp)
            }
        }

        HorizontalDivider()
        Text("固有名詞・拡張辞書マネージャー（多様な辞書形式に対応）", fontWeight = FontWeight.Bold)
        Text(
            "NEologd / SudachiDict CSV / UniDic / SKK-JISYO（EUC-JP対応）/ Mozc OSS / Gboard(.zip) / MS-IME(UTF-16) / ATOK / macOS(.plist) / 郵便番号CSV（KEN_ALL）を読み込めます（.gz / .zip / Shift_JIS / EUC-JP 自動判別）",
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { extraDictLauncher.launch(arrayOf("*/*")) }) {
                Text("拡張辞書を導入 (.tsv.gz / .zip / .csv / .tsv / .plist / SKK)", fontSize = 12.sp)
            }
            OutlinedButton(onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/normclor/ComeType/releases"))
                context.startActivity(intent)
            }) {
                Text("GitHub Releases から公式拡張辞書（NEologd / SKK 等）を取得", fontSize = 12.sp)
            }
        }
        extraDicts.forEach { dict ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(dict.name, fontWeight = FontWeight.Medium)
                    Text(
                        "${dict.format} / ${dict.entryCount}語",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = dict.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            extraDicts = withContext(Dispatchers.IO) {
                                repository.toggleExtraDict(dict.id, enabled)
                            }
                        }
                    }
                )
                OutlinedButton(
                    modifier = Modifier.padding(start = 6.dp),
                    onClick = {
                        scope.launch {
                            extraDicts = withContext(Dispatchers.IO) {
                                repository.deleteExtraDict(dict.id)
                            }
                            onMessage("「${dict.name}」を削除しました")
                        }
                    }
                ) {
                    Text("削除", fontSize = 12.sp)
                }
            }
        }

        HorizontalDivider()
        Text("予測変換・辞書拡張ツール（ワンタップ追加）", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "配信・コメ職パック" to DICT_PACK_STREAMING,
                "SNS・スラングパック" to DICT_PACK_SNS,
                "記号・装飾パック" to DICT_PACK_SYMBOLS,
                "挨拶・定型パック" to DICT_PACK_GREETINGS
            ).forEach { (label, tsvPack) ->
                OutlinedButton(onClick = {
                    scope.launch {
                        val added = withContext(Dispatchers.IO) { repository.importCustomDictTsv(tsvPack) }
                        onMessage("「$label」から $added 件を追加しました")
                    }
                }) {
                    Text(label, fontSize = 12.sp)
                }
            }
        }

        HorizontalDivider()
        Text("新語登録（ひらがな・英数字・記号可）", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = newReading,
                onValueChange = { newReading = it },
                label = { Text("読み (例: @m)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = newWord,
                onValueChange = { newWord = it },
                label = { Text("単語") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                OutlinedButton(onClick = { posMenuExpanded = true }) {
                    Text("品詞: ${newPos.jaLabel}")
                }
                DropdownMenu(expanded = posMenuExpanded, onDismissRequest = { posMenuExpanded = false }) {
                    WordPos.entries.forEach { pos ->
                        DropdownMenuItem(
                            text = { Text(pos.jaLabel) },
                            onClick = {
                                newPos = pos
                                posMenuExpanded = false
                            }
                        )
                    }
                }
            }
            Button(onClick = {
                val r = newReading
                val w = newWord
                val p = newPos
                scope.launch {
                    val ok = repository.addCustomDictEntry(r, w, p)
                    if (ok) {
                        newReading = ""
                        newWord = ""
                        onMessage("辞書へ登録し即時反映しました")
                    } else {
                        onMessage("重複または空欄のため登録できませんでした")
                    }
                }
            }) { Text("辞書に追加") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("辞書検索 (${filtered.size}件)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { sortByReading = !sortByReading }) {
                Text(if (sortByReading) "読み順" else "単語順")
            }
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${entry.reading} → ${entry.word}", fontWeight = FontWeight.Medium)
                        Text(entry.pos, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = {
                        scope.launch { repository.deleteCustomDictEntry(entry) }
                    }) { Text("削除") }
                }
                HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundAndAppearanceTab(
    snap: NormalPrefsSnapshot,
    prefs: NormalPrefs,
    onPrefsChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun copyAndApplyMedia(uri: Uri, type: BackgroundType) {
        scope.launch {
            val mime = context.contentResolver.getType(uri) ?: ""
            val isVideo = (type == BackgroundType.VIDEO)
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: if (isVideo) "mp4" else "png"
            val dir = File(context.filesDir, "background").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val dest = File(dir, "bg_media_${System.currentTimeMillis()}.$ext")
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
            }
            if (snap.ultraFastRenderMode) {
                prefs.setUltraFastRenderMode(false)
            }
            if (snap.keyAlphaPercent >= 95) {
                prefs.setKeyAlphaPercent(60)
            }
            prefs.setBackground(type, dest.absolutePath)
            onPrefsChanged()
            onMessage(
                if (isVideo) "無音ループ動画背景を設定しました"
                else "画像背景を設定しました"
            )
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) copyAndApplyMedia(uri, BackgroundType.IMAGE)
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) copyAndApplyMedia(uri, BackgroundType.VIDEO)
    }

    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(snap.backgroundType, snap.backgroundMediaPath) {
        val path = snap.backgroundMediaPath
        if (path == null || (snap.backgroundType != BackgroundType.IMAGE && snap.backgroundType != BackgroundType.VIDEO)) {
            previewBitmap = null
            return@LaunchedEffect
        }
        previewBitmap = withContext(Dispatchers.IO) {
            try {
                if (snap.backgroundType == BackgroundType.VIDEO) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(path)
                        mmr.getFrameAtTime(0)?.asImageBitmap()
                    } finally {
                        mmr.release()
                    }
                } else {
                    BitmapFactory.decodeFile(path)?.asImageBitmap()
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("背景モード", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = snap.backgroundType == BackgroundType.DARK,
                onClick = {
                    prefs.setBackground(BackgroundType.DARK, null)
                    onPrefsChanged()
                },
                label = { Text("単色ダーク") }
            )
            FilterChip(
                selected = snap.backgroundType == BackgroundType.LIGHT,
                onClick = {
                    prefs.setBackground(BackgroundType.LIGHT, null)
                    onPrefsChanged()
                },
                label = { Text("単色ライト") }
            )
            FilterChip(
                selected = snap.backgroundType == BackgroundType.IMAGE,
                onClick = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                label = { Text("画像・GIFを選択") }
            )
            FilterChip(
                selected = snap.backgroundType == BackgroundType.VIDEO,
                onClick = {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                },
                label = { Text("動画 (無音ループ) を選択") }
            )
        }

        if (snap.backgroundMediaPath != null &&
            (snap.backgroundType == BackgroundType.IMAGE || snap.backgroundType == BackgroundType.VIDEO)
        ) {
            Text(
                text = if (snap.backgroundType == BackgroundType.VIDEO) "設定中: 無音ループ動画背景" else "設定中: 画像背景",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold
            )
            previewBitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = "背景プレビュー",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
            OutlinedButton(onClick = {
                File(context.filesDir, "background").deleteRecursively()
                prefs.setBackground(BackgroundType.DARK, null)
                onPrefsChanged()
                onMessage("背景メディアをクリアしました")
            }) { Text("背景メディアを解除") }
        }

        HorizontalDivider()
        Text("キー背景の不透明度: ${snap.keyAlphaPercent}%")
        Slider(
            value = snap.keyAlphaPercent.toFloat(),
            onValueChange = {
                prefs.setKeyAlphaPercent(it.toInt())
                onPrefsChanged()
            },
            valueRange = 0f..100f
        )

        Text("縦画面キーボード高さ: ${snap.heightPortraitDp}dp")
        Slider(
            value = snap.heightPortraitDp.toFloat(),
            onValueChange = {
                prefs.setHeightPortraitDp(it.toInt())
                onPrefsChanged()
            },
            valueRange = 150f..400f
        )

        Text("横画面キーボード高さ: ${snap.heightLandscapeDp}dp")
        Slider(
            value = snap.heightLandscapeDp.toFloat(),
            onValueChange = {
                prefs.setHeightLandscapeDp(it.toInt())
                onPrefsChanged()
            },
            valueRange = 120f..280f
        )

        Text("下部オフセット（ナビバー上の追加余白）: ${snap.bottomOffsetDp}dp")
        Slider(
            value = snap.bottomOffsetDp.toFloat(),
            onValueChange = {
                prefs.setBottomOffsetDp(it.toInt())
                onPrefsChanged()
            },
            valueRange = 0f..120f
        )

        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("超高速描画モード", fontWeight = FontWeight.Bold)
                Text(
                    "ONにすると背景メディア・半透明合成をバイパスし、事前焼き付け済みRGB565ビットマップを1回の転送で描画します",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = snap.ultraFastRenderMode,
                onCheckedChange = {
                    prefs.setUltraFastRenderMode(it)
                    onPrefsChanged()
                }
            )
        }

        HorizontalDivider()
        Text("アプリアイコン変更", style = MaterialTheme.typography.titleMedium)
        Text(
            "ホーム画面に表示される C₀meType のアプリアイコンを切り替えられます（反映まで数秒かかる場合があります）。",
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val currentIcon = AppIconPreset.fromId(snap.appIconId)
            for (preset in AppIconPreset.entries) {
                FilterChip(
                    selected = currentIcon == preset,
                    onClick = {
                        prefs.setAppIconId(preset.id)
                        AppIconManager.applyIcon(context, preset)
                        onPrefsChanged()
                        onMessage("アプリアイコンを「${preset.label}」に変更しました")
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .background(Color(preset.bgColorHex), RoundedCornerShape(4.dp))
                                .padding(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(preset.accentColorHex), RoundedCornerShape(2.dp))
                            )
                        }
                    },
                    label = { Text(preset.label) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerKeyTextTab(
    snap: NormalPrefsSnapshot,
    prefs: NormalPrefs,
    onPrefsChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val rows = snap.gridRows
    val cols = snap.gridCols
    val totalCells = rows * cols

    var selectedCell by remember { mutableIntStateOf(0) }
    if (selectedCell >= totalCells) {
        selectedCell = 0
    }
    var swapMode by remember { mutableStateOf(false) }
    var swapFirstCell by remember { mutableStateOf<Int?>(null) }

    var editText by remember(selectedCell, snap.perKeyTexts) {
        mutableStateOf(snap.perKeyTexts.getOrElse(selectedCell) { "" })
    }
    var showSimejiPicker by remember { mutableStateOf(false) }

    val rowNum = selectedCell / cols + 1
    val colNum = selectedCell % cols + 1
    val selectedRole = snap.cellRoles.getOrElse(selectedCell) { GridCellRole.KEY1 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("キー数・配置カスタマイズ (${rows}行 × ${cols}列 = 計${totalCells}キー)", style = MaterialTheme.typography.titleMedium)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("行数: $rows", modifier = Modifier.width(64.dp), fontWeight = FontWeight.Bold)
            OutlinedButton(
                enabled = rows > GridHitTester.MIN_ROWS,
                onClick = {
                    prefs.setGridDimensions(rows - 1, cols)
                    onPrefsChanged()
                }
            ) { Text("－") }
            OutlinedButton(
                enabled = rows < GridHitTester.MAX_ROWS,
                onClick = {
                    prefs.setGridDimensions(rows + 1, cols)
                    onPrefsChanged()
                }
            ) { Text("＋") }

            Spacer(Modifier.width(8.dp))
            Text("列数: $cols", modifier = Modifier.width(64.dp), fontWeight = FontWeight.Bold)
            OutlinedButton(
                enabled = cols > GridHitTester.MIN_COLS,
                onClick = {
                    prefs.setGridDimensions(rows, cols - 1)
                    onPrefsChanged()
                }
            ) { Text("－") }
            OutlinedButton(
                enabled = cols < GridHitTester.MAX_COLS,
                onClick = {
                    prefs.setGridDimensions(rows, cols + 1)
                    onPrefsChanged()
                }
            ) { Text("＋") }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Triple("1×1 (1)", 1, 1),
                Triple("3×3 (9)", 3, 3),
                Triple("4×6 (24)", 4, 6),
                Triple("5×9 (標準45)", 5, 9),
                Triple("6×10 (60)", 6, 10)
            ).forEach { (label, r, c) ->
                FilterChip(
                    selected = (rows == r && cols == c),
                    onClick = {
                        prefs.setGridDimensions(r, c)
                        onPrefsChanged()
                    },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("配置入替モード", fontWeight = FontWeight.Bold)
                Text(
                    if (!swapMode) "ONにすると2つのキーを順にタップして役割とテキストを入れ替えます"
                    else if (swapFirstCell == null) "入れ替える1つ目のキーをタップしてください"
                    else "キー #${swapFirstCell!! + 1} を選択中：2つ目のキーをタップ",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = swapMode,
                onCheckedChange = {
                    swapMode = it
                    swapFirstCell = null
                }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    for (c in 0 until cols) {
                        val idx = r * cols + c
                        val assigned = snap.perKeyTexts.getOrElse(idx) { "" }
                        val role = snap.cellRoles.getOrElse(idx) { GridCellRole.KEY1 }
                        val isSelected = (idx == selectedCell) || (idx == swapFirstCell)
                        val bgColor = when {
                            isSelected -> Color(0xFF0091BE)
                            role == GridCellRole.EMPTY -> Color(0xFF17181E)
                            role == GridCellRole.BACKSPACE || role == GridCellRole.ENTER || role == GridCellRole.SPACE -> Color(0xFF474B5E)
                            assigned.isNotEmpty() -> Color(0xFF2E6B46)
                            role == GridCellRole.KEY2 -> Color(0xFF1E3F5A)
                            else -> Color(0xFF2A2D38)
                        }
                        val label = when {
                            role == GridCellRole.EMPTY -> "空"
                            role == GridCellRole.BACKSPACE -> "⌫"
                            role == GridCellRole.ENTER -> "↵"
                            role == GridCellRole.SPACE -> "␣"
                            assigned.isNotEmpty() -> assigned.replace("\n", "").replace("\u2029", "↵").take(3)
                            role == GridCellRole.KEY2 -> "全乱"
                            else -> "${r + 1}-${c + 1}"
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .background(bgColor, RoundedCornerShape(5.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) Color.White else Color.Transparent,
                                    shape = RoundedCornerShape(5.dp)
                                )
                                .clickable {
                                    if (swapMode) {
                                        val first = swapFirstCell
                                        if (first == null) {
                                            swapFirstCell = idx
                                            selectedCell = idx
                                        } else {
                                            prefs.swapCells(first, idx)
                                            swapFirstCell = null
                                            selectedCell = idx
                                            onPrefsChanged()
                                            onMessage("キー #${first + 1} と #${idx + 1} を入れ替えました")
                                        }
                                    } else {
                                        selectedCell = idx
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = if (cols >= 10) 8.sp else 10.sp,
                                color = if (role == GridCellRole.EMPTY) Color.Gray else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text(
            text = "選択中: ${rowNum}行目 ${colNum}列目 (キー #${selectedCell + 1}) — 役割: ${selectedRole.label}",
            fontWeight = FontWeight.Bold
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GridCellRole.entries.forEach { role ->
                FilterChip(
                    selected = (selectedRole == role),
                    onClick = {
                        prefs.setCellRole(selectedCell, role)
                        onPrefsChanged()
                    },
                    label = { Text(role.label, fontSize = 11.sp) }
                )
            }
        }

        if (selectedRole == GridCellRole.KEY1 || selectedRole == GridCellRole.KEY2) {
            OutlinedTextField(
                value = editText,
                onValueChange = { editText = it },
                label = { Text("このキー専用のカスタムテキスト（空欄で役割のデフォルト動作）") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { editText += "\u2029" }
                ) { Text("U+2029", fontSize = 12.sp) }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { editText += " \u200C" }
                ) { Text("␣+ZWNJ", fontSize = 12.sp) }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    onClick = { editText += "\u3000" }
                ) { Text("全角空白", fontSize = 12.sp) }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { showSimejiPicker = true }
            ) {
                Text("顔文字プリセットから選ぶ")
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        prefs.setPerKeyText(selectedCell, editText)
                        onPrefsChanged()
                        onMessage("キー #${selectedCell + 1} を保存しました")
                    }
                ) { Text("このキーを保存") }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        editText = ""
                        prefs.setPerKeyText(selectedCell, "")
                        onPrefsChanged()
                        onMessage("キー #${selectedCell + 1} をクリアしました")
                    }
                ) { Text("クリア") }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    editText = ""
                    prefs.clearAllPerKeyTexts()
                    onPrefsChanged()
                    onMessage("全キーの個別テキストをクリアしました")
                }
            ) { Text("個別テキスト全消去", fontSize = 12.sp) }

            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = {
                    editText = ""
                    selectedCell = 0
                    swapFirstCell = null
                    prefs.resetGridLayoutToDefault()
                    onPrefsChanged()
                    onMessage("標準5×9配置へリセットしました")
                }
            ) { Text("標準5×9へリセット", fontSize = 12.sp) }
        }
    }

    if (showSimejiPicker) {
        KaomojiPresetPickerDialog(
            title = "キー #${selectedCell + 1} に顔文字プリセットを設定",
            batchButtonLabel = "表示中の顔をキー1へ一括割当",
            onSelect = { kaomoji ->
                editText = kaomoji
                prefs.setPerKeyText(selectedCell, kaomoji)
                onPrefsChanged()
                showSimejiPicker = false
                onMessage("キー #${selectedCell + 1} に「$kaomoji」を設定しました")
            },
            onBatchSelect = { catName, batchItems ->
                var assignedCount = 0
                var itemIdx = 0
                for (cellIdx in 0 until totalCells) {
                    if (snap.cellRoles.getOrElse(cellIdx) { GridCellRole.KEY1 } != GridCellRole.KEY1) continue
                    if (itemIdx >= batchItems.size) break
                    prefs.setPerKeyText(cellIdx, batchItems[itemIdx])
                    itemIdx++
                    assignedCount++
                }
                editText = prefs.getPerKeyText(selectedCell)
                onPrefsChanged()
                showSimejiPicker = false
                onMessage("「${catName}」から $assignedCount キーへ一括割り当てしました")
            },
            onDismiss = { showSimejiPicker = false }
        )
    }
}

@Composable
private fun KaomojiPresetPickerDialog(
    title: String,
    batchButtonLabel: String? = null,
    onSelect: (String) -> Unit,
    onBatchSelect: ((String, List<String>) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val categories = remember { KaomojiPresetCatalog.loadFromAssets(context) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val filtered = remember(categories, selectedCategory, searchQuery) {
        KaomojiPresetCatalog.filter(categories, selectedCategory, searchQuery)
    }
    val rows = remember(filtered) { filtered.chunked(3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("検索 (カテゴリ名・顔文字 / ${filtered.size}件)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("すべて") }
                            )
                        }
                        items(categories.size) { idx ->
                            val cat: KaomojiCategory = categories[idx]
                            FilterChip(
                                selected = selectedCategory == cat.name,
                                onClick = { selectedCategory = cat.name },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(rows) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { kaomoji ->
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    onClick = { onSelect(kaomoji) }
                                ) {
                                    Text(
                                        text = kaomoji,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (batchButtonLabel != null && onBatchSelect != null && filtered.isNotEmpty()) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            onBatchSelect(selectedCategory ?: "すべて", filtered)
                        }
                    ) {
                        Text(batchButtonLabel, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}

private const val DICT_PACK_STREAMING = """わこつ	わこつ！	感動詞
しょけん	初見です！	感動詞
おつ	おつでした！	感動詞
おつかれ	お疲れ様です！	感動詞
ないすぱ	ナイスパ！	感動詞
おし	推し	名詞
おしまーく	推しマーク	名詞
だんまく	弾幕	名詞
こめしょく	コメ職	名詞
はいしん	配信ありがとう！	感動詞"""

private const val DICT_PACK_SNS = """てえてえ	てぇてぇ	名詞
くさ	草	名詞
それな	それな	感動詞
わかりみ	わかりみ	名詞
とうとい	尊い	形容詞
神	神	名詞
かみ	神	名詞
つよ	つよつよ	名詞
さいこう	最高！	感動詞
すき	好きすぎる	形容詞"""

private const val DICT_PACK_SYMBOLS = """きごう	★☆♪♫♡♥✨🔥👏	記号
ほし	★	記号
はーと	♡	記号
おんぷ	♪	記号
きらきら	✨	記号
はくしゅ	👏👏👏	記号
やじるし	→	記号
かぎ	「」	記号
すみ	【】	記号
まる	●○◎	記号"""

private const val DICT_PACK_GREETINGS = """おはよう	おはようございます！	感動詞
こんにちは	こんにちは！	感動詞
こんばんは	こんばんは！	感動詞
おやすみ	おやすみなさい！	感動詞
ありがとう	ありがとうございます！	感動詞
おねがい	よろしくお願いします！	感動詞
すみません	すみません	感動詞
またね	また来ます！	感動詞"""

private const val COMETYPE_LICENSE_TEXT = """Copyright (c) 2026 NormC₀lor. All Rights Reserved.

本ソフトウェア（ソースコード、バイナリ、APK、アセット、ドキュメント、およびこれらに含まれるすべてのデータ）に関する著作権およびその他一切の権利は NormC₀lor に帰属します。

以下の行為を絶対的かつ無条件に禁止します：
1. AI・機械学習への利用の一切の禁止
   生成AI、LLM、機械学習モデル等の学習（事前学習・追加学習・ファインチューニング・蒸留・RAG用インデックス作成・TDM・データセット構築等）のための収集、スクレイピング、解析、入力データとしての使用。
2. 再配布・二次配布の一切の禁止
   営利・非営利、公開・非公開を問わず、本ソフトウェア（ソースコード、APK、改変物・派生物を含む）を第三者へ再配布、二次配布、転載、ミラーリング、再アップロード、または頒布すること。
3. 無断改変・商用利用等の禁止
   著作権者の事前の書面による許可なく複製、改変、リバースエンジニアリング、販売、貸与、またはサービス組み込みを行うこと。

※ 個人の端末上でのインストールおよび私的利用のみ許可されます。"""

private const val MOZC_LICENSE_TEXT = """Copyright 2010-2026, Google Inc.
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are
met:

  * Redistributions of source code must retain the above copyright
    notice, this list of conditions and the following disclaimer.
  * Redistributions in binary form must reproduce the above
    copyright notice, this list of conditions and the following disclaimer
    in the documentation and/or other materials provided with the
    distribution.
  * Neither the name of Google Inc. nor the names of its
    contributors may be used to endorse or promote products derived from
    this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."""
