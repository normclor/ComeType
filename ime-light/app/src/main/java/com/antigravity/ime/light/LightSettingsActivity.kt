package com.antigravity.ime.light

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/**
 * Pure Android SDK View settings activity (zero AndroidX/Compose dependencies for minimal APK).
 */
class LightSettingsActivity : Activity() {

    private lateinit var prefs: LightPrefs
    private val slotEdits = arrayOfNulls<EditText>(LightPrefs.SLOT_COUNT)
    private val mapButtons = arrayOfNulls<Button>(GridHitTester.TOTAL_CELLS)
    private lateinit var statusText: TextView
    private lateinit var selectedCellLabel: TextView
    private lateinit var perKeyEdit: EditText
    private var selectedCellIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LightPrefs(this)

        val rootScroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(16)
            setPadding(p, p, p, dp(32))
        }
        rootScroll.addView(root)

        // Header
        root.addView(makeTitle("C₀meType Lite"))
        root.addView(makeSubtitle("5×9 全45キー固定テキスト超高速入力 / モノトーン専用 / 完全オフライン"))

        // Setup guide & IME activation buttons
        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val setupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardBg(isNight)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(16)
            layoutParams = lp
        }
        statusText = TextView(this).apply {
            textSize = 13f
            setPadding(0, 0, 0, dp(10))
        }
        setupCard.addView(statusText)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val enableBtn = Button(this).apply {
            text = "1. 有効化"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
        val switchBtn = Button(this).apply {
            text = "2. 切替"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }
        btnRow.addView(enableBtn)
        btnRow.addView(switchBtn)
        setupCard.addView(btnRow)
        root.addView(setupCard)

        // Preset Slots 1..5
        root.addView(makeSectionHeader("固定テキスト プリセット (スロット1〜5)"))
        root.addView(makeSubtitle("個別テキスト未設定のキーは、選択中スロットの文字を入力します（最大10,000文字）"))

        val currentSlot = prefs.getSelectedSlot()
        val radios = arrayOfNulls<RadioButton>(LightPrefs.SLOT_COUNT)
        for (i in 0 until LightPrefs.SLOT_COUNT) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = dp(8)
                layoutParams = lp
            }
            val rb = RadioButton(this).apply {
                text = "スロット ${i + 1} を有効にする"
                isChecked = (i == currentSlot)
                setOnClickListener {
                    prefs.setSelectedSlot(i)
                    for (j in 0 until LightPrefs.SLOT_COUNT) {
                        radios[j]?.isChecked = (j == i)
                    }
                }
            }
            val edit = EditText(this).apply {
                hint = "スロット ${i + 1} の固定テキスト（空文字なら無反応）"
                setText(prefs.getSlotText(i))
                minLines = 2
                maxLines = 5
                gravity = Gravity.TOP or Gravity.START
                filters = arrayOf(InputFilter.LengthFilter(LightPrefs.MAX_TEXT_LENGTH))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        prefs.setSlotText(i, s?.toString() ?: "")
                    }
                })
            }
            radios[i] = rb
            slotEdits[i] = edit
            row.addView(rb)
            row.addView(edit)
            root.addView(row)
        }

        // Helper buttons to insert special vertical-name characters into the active slot
        root.addView(makeSectionHeader("特殊文字クイック挿入（選択中スロット末尾に追加）"))
        val helperRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(16)
            layoutParams = lp
        }
        helperRow.addView(makeInsertButton("U+2029\n(段落改行)", "\u2029"))
        helperRow.addView(makeInsertButton("␣+U+200C\n(ズレ防止)", " \u200C"))
        helperRow.addView(makeInsertButton("U+3000\n(全角空白)", "\u3000"))
        root.addView(helperRow)

        // Per-key 5x9 custom text map
        root.addView(makeSectionHeader("キーごとの個別テキスト設定（5×9 全45キー）"))
        root.addView(makeSubtitle("各キーをタップして専用の固定テキストを指定できます（空欄のキーは上のスロット文字を使用）"))

        for (r in 0 until GridHitTester.ROWS) {
            val mapRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(38)
                )
            }
            for (c in 0 until GridHitTester.COLS) {
                val cellIdx = r * GridHitTester.COLS + c
                val btn = Button(this).apply {
                    textSize = 9f
                    setPadding(0, 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(1), dp(1), dp(1), dp(1))
                    }
                    setOnClickListener {
                        selectPerKeyCell(cellIdx)
                    }
                }
                mapButtons[cellIdx] = btn
                mapRow.addView(btn)
            }
            root.addView(mapRow)
        }

        selectedCellLabel = TextView(this).apply {
            textSize = 13f
            setPadding(0, dp(8), 0, dp(4))
        }
        perKeyEdit = EditText(this).apply {
            hint = "このキー専用のテキスト（空にするとスロット文字を使用）"
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(LightPrefs.MAX_TEXT_LENGTH))
        }
        val perKeyBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val savePerKeyBtn = Button(this).apply {
            text = "このキーを保存"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                prefs.setPerKeyText(selectedCellIndex, perKeyEdit.text.toString())
                refreshPerKeyMap()
            }
        }
        val clearPerKeyBtn = Button(this).apply {
            text = "このキーを解除"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                perKeyEdit.setText("")
                prefs.setPerKeyText(selectedCellIndex, "")
                refreshPerKeyMap()
            }
        }
        val clearAllPerKeyBtn = Button(this).apply {
            text = "全45キーを一括クリア"
            setOnClickListener {
                prefs.clearAllPerKeyTexts()
                perKeyEdit.setText("")
                refreshPerKeyMap()
            }
        }
        perKeyBtnRow.addView(savePerKeyBtn)
        perKeyBtnRow.addView(clearPerKeyBtn)
        root.addView(selectedCellLabel)
        root.addView(perKeyEdit)
        root.addView(perKeyBtnRow)
        root.addView(clearAllPerKeyBtn)

        selectPerKeyCell(0)

        // Auto-Input Keyboard Settings
        root.addView(makeSectionHeader("自動入力キーボード設定（開いた瞬間に自動入力）"))
        root.addView(makeSubtitle("IME切替で『C₀meType Lite Auto』を選ぶと、開いた瞬間に下の設定内容が自動入力されます。"))
        val autoModeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val rbAutoFixed = RadioButton(this).apply {
            id = View.generateViewId()
            text = "指定メッセージ（上の選択中スロットを入力）"
            isChecked = !prefs.getAutoInputRandomMode()
        }
        val rbAutoRandom = RadioButton(this).apply {
            id = View.generateViewId()
            text = "指定ランダムメッセージ（下の候補からランダム入力）"
            isChecked = prefs.getAutoInputRandomMode()
        }
        autoModeGroup.addView(rbAutoFixed)
        autoModeGroup.addView(rbAutoRandom)
        autoModeGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.setAutoInputRandomMode(checkedId == rbAutoRandom.id)
        }
        root.addView(autoModeGroup)

        val autoRandomEdit = EditText(this).apply {
            hint = "ランダム候補（1行につき1メッセージ）"
            setText(prefs.getAutoRandomCandidates().joinToString("\n"))
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val lines = (s?.toString() ?: "").split('\n', '\r').filter { it.isNotEmpty() }
                    prefs.setAutoRandomCandidates(lines)
                }
            })
        }
        root.addView(autoRandomEdit)

        val autoReduceSwitch = Switch(this).apply {
            text = "キーボード描写を減らす（最速モード：キー非表示・UI再描画なしで最速入力）"
            isChecked = prefs.getAutoReduceKeyboardRender()
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.setAutoReduceKeyboardRender(isChecked)
            }
        }
        root.addView(autoReduceSwitch)

        val autoSendSwitch = Switch(this).apply {
            text = "自動送信（IMF 経由で送信シグナルを送る）"
            isChecked = prefs.getAutoSendEnabled()
            setPadding(0, dp(8), 0, dp(4))
            setOnCheckedChangeListener { _, isChecked ->
                prefs.setAutoSendEnabled(isChecked)
            }
        }
        root.addView(autoSendSwitch)

        val autoSendDelayGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val currentDelay = prefs.getAutoSendDelayMs()
        listOf(0 to "0ms", 50 to "50ms", 100 to "100ms", 200 to "200ms").forEach { (ms, label) ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                tag = ms
                isChecked = (currentDelay == ms)
            }
            autoSendDelayGroup.addView(rb)
        }
        autoSendDelayGroup.setOnCheckedChangeListener { grp, checkedId ->
            val selected = grp.findViewById<RadioButton>(checkedId)
            val ms = (selected?.tag as? Int) ?: 0
            prefs.setAutoSendDelayMs(ms)
        }
        root.addView(autoSendDelayGroup)

        val filterLabel = TextView(this).apply {
            text = "自動送信アプリフィルター"
            textSize = 13f
            setPadding(0, dp(8), 0, dp(2))
        }
        root.addView(filterLabel)

        val filterModeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val currentFilterMode = prefs.getAutoSendFilterMode()
        val filterListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }

        fun rebuildFilterList() {
            filterListContainer.removeAllViews()
            val mode = prefs.getAutoSendFilterMode()
            if (mode == AutoSendFilterMode.ALL) {
                filterListContainer.visibility = View.GONE
                return
            }
            filterListContainer.visibility = View.VISIBLE
            val configured = prefs.getAutoSendFilterPackages()

            val pickBtn = Button(this).apply {
                text = "インストール済みアプリから選択"
                setOnClickListener {
                    val pm = packageManager
                    val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val apps = pm.queryIntentActivities(q, 0)
                        .mapNotNull { ri ->
                            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                            if (pkg == packageName) return@mapNotNull null
                            val label = ri.loadLabel(pm)?.toString()?.ifBlank { pkg } ?: pkg
                            pkg to label
                        }
                        .distinctBy { it.first }
                        .sortedBy { it.second.lowercase() }
                    val selectedSet = configured.toMutableSet()
                    val dialogRoot = LinearLayout(this@LightSettingsActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(16), dp(8), dp(16), dp(8))
                    }
                    val searchEdit = EditText(this@LightSettingsActivity).apply {
                        hint = "アプリ名・パッケージ検索"
                        isSingleLine = true
                    }
                    val scroll = ScrollView(this@LightSettingsActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300))
                    }
                    val listCol = LinearLayout(this@LightSettingsActivity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    fun populate(query: String) {
                        listCol.removeAllViews()
                        for ((pkg, label) in apps) {
                            if (query.isNotBlank() && !label.contains(query, ignoreCase = true) && !pkg.contains(query, ignoreCase = true)) {
                                continue
                            }
                            val cb = android.widget.CheckBox(this@LightSettingsActivity).apply {
                                text = "$label\n$pkg"
                                textSize = 12f
                                isChecked = pkg in selectedSet
                                setOnCheckedChangeListener { _, isChecked ->
                                    if (isChecked) selectedSet.add(pkg) else selectedSet.remove(pkg)
                                }
                            }
                            listCol.addView(cb)
                        }
                    }
                    populate("")
                    searchEdit.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            populate(s?.toString().orEmpty())
                        }
                    })
                    scroll.addView(listCol)
                    dialogRoot.addView(searchEdit)
                    dialogRoot.addView(scroll)
                    android.app.AlertDialog.Builder(this@LightSettingsActivity)
                        .setTitle("自動送信フィルター対象アプリ")
                        .setView(dialogRoot)
                        .setPositiveButton("保存") { _, _ ->
                            prefs.setAutoSendFilterPackages(selectedSet.toList())
                            rebuildFilterList()
                        }
                        .setNegativeButton("キャンセル", null)
                        .show()
                }
            }
            filterListContainer.addView(pickBtn)

            val lastPkg = prefs.getLastAutoPackageName()
            if (lastPkg.isNotEmpty() && lastPkg !in configured) {
                val addLastBtn = Button(this).apply {
                    text = "直前のアプリを追加: $lastPkg"
                    textSize = 11f
                    setOnClickListener {
                        prefs.setAutoSendFilterPackages(configured + lastPkg)
                        rebuildFilterList()
                    }
                }
                filterListContainer.addView(addLastBtn)
            }

            val manualRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val manualEdit = EditText(this).apply {
                hint = "パッケージ名を手動追加"
                isSingleLine = true
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val manualAddBtn = Button(this).apply {
                text = "追加"
                setOnClickListener {
                    val clean = manualEdit.text?.toString()?.trim().orEmpty()
                    if (clean.isNotEmpty()) {
                        prefs.setAutoSendFilterPackages(prefs.getAutoSendFilterPackages() + clean)
                        manualEdit.setText("")
                        rebuildFilterList()
                    }
                }
            }
            manualRow.addView(manualEdit)
            manualRow.addView(manualAddBtn)
            filterListContainer.addView(manualRow)

            if (configured.isEmpty()) {
                filterListContainer.addView(TextView(this).apply {
                    text = if (mode == AutoSendFilterMode.ALLOWLIST) {
                        "登録なし（現在は自動送信されません）"
                    } else {
                        "除外アプリなし（すべてのアプリで自動送信）"
                    }
                    textSize = 11f
                    setPadding(0, dp(4), 0, dp(4))
                })
            } else {
                for (pkg in configured) {
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    row.addView(TextView(this).apply {
                        text = pkg
                        textSize = 12f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(Button(this).apply {
                        text = "削除"
                        textSize = 11f
                        setOnClickListener {
                            prefs.setAutoSendFilterPackages(prefs.getAutoSendFilterPackages().filter { it != pkg })
                            rebuildFilterList()
                        }
                    })
                    filterListContainer.addView(row)
                }
            }
        }

        AutoSendFilterMode.entries.forEach { mode ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = mode.label
                tag = mode.id
                isChecked = (currentFilterMode == mode)
            }
            filterModeGroup.addView(rb)
        }
        filterModeGroup.setOnCheckedChangeListener { grp, checkedId ->
            val selected = grp.findViewById<RadioButton>(checkedId)
            val mode = AutoSendFilterMode.fromId(selected?.tag as? String)
            prefs.setAutoSendFilterMode(mode)
            rebuildFilterList()
        }
        root.addView(filterModeGroup)
        root.addView(filterListContainer)
        rebuildFilterList()

        // Monochrome Theme
        root.addView(makeSectionHeader("外観（白黒モノトーンのみ）"))
        val themeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val rbDark = RadioButton(this).apply {
            id = View.generateViewId()
            text = "黒ベース (Dark)"
            isChecked = prefs.isDarkTheme()
        }
        val rbLight = RadioButton(this).apply {
            id = View.generateViewId()
            text = "白ベース (Light)"
            isChecked = !prefs.isDarkTheme()
        }
        themeGroup.addView(rbDark)
        themeGroup.addView(rbLight)
        themeGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.setDarkTheme(checkedId == rbDark.id)
        }
        root.addView(themeGroup)

        // Height & Bottom Offset sliders
        root.addView(makeSectionHeader("キーボード高さ・下部位置設定"))
        root.addView(makeHeightSlider("縦画面の高さ", 150, 400, prefs.getHeightPortraitDp()) {
            prefs.setHeightPortraitDp(it)
        })
        root.addView(makeHeightSlider("横画面の高さ", 120, 280, prefs.getHeightLandscapeDp()) {
            prefs.setHeightLandscapeDp(it)
        })
        root.addView(makeHeightSlider("下部オフセット（ナビバー上の追加余白）", 0, 120, prefs.getBottomOffsetDp()) {
            prefs.setBottomOffsetDp(it)
        })

        // Live Test Box
        root.addView(makeSectionHeader("入力テスト欄"))
        val testCounter = TextView(this).apply {
            text = "文字数: 0"
            textSize = 12f
        }
        val testBox = EditText(this).apply {
            hint = "ここをタップして超高速連打をテスト"
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    testCounter.text = "文字数: ${s?.length ?: 0}"
                }
            })
        }
        val clearTestBtn = Button(this).apply {
            text = "テスト欄をクリア"
            setOnClickListener { testBox.setText("") }
        }
        root.addView(testCounter)
        root.addView(testBox)
        root.addView(clearTestBtn)

        // Author & License
        root.addView(makeSectionHeader("アプリ情報・ライセンス"))
        root.addView(TextView(this).apply {
            text = "アプリ名: C₀meType Lite\n作成者: NormC₀lor\nライセンス: All Rights Reserved（AI学習・再配布・二次配布の一切を禁止）\nサードパーティ: Mozc License (BSD 3-Clause License)"
            textSize = 13f
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding(0, 4, 0, 8)
        })
        val comeTypeLicenseBtn = Button(this).apply {
            text = "C₀meTypeライセンスを表示"
            setOnClickListener {
                val licenseScroll = ScrollView(this@LightSettingsActivity).apply {
                    setPadding(32, 16, 32, 16)
                }
                val licenseText = TextView(this@LightSettingsActivity).apply {
                    text = COMETYPE_LICENSE_TEXT
                    textSize = 12f
                }
                licenseScroll.addView(licenseText)
                AlertDialog.Builder(this@LightSettingsActivity)
                    .setTitle("C₀meType License (All Rights Reserved)")
                    .setView(licenseScroll)
                    .setPositiveButton("閉じる", null)
                    .show()
            }
        }
        root.addView(comeTypeLicenseBtn)
        val licenseBtn = Button(this).apply {
            text = "Mozcライセンス全文を表示"
            setOnClickListener {
                val licenseScroll = ScrollView(this@LightSettingsActivity).apply {
                    setPadding(32, 16, 32, 16)
                }
                val licenseText = TextView(this@LightSettingsActivity).apply {
                    text = MOZC_LICENSE_TEXT
                    textSize = 12f
                }
                licenseScroll.addView(licenseText)
                AlertDialog.Builder(this@LightSettingsActivity)
                    .setTitle("Mozc License (BSD 3-Clause)")
                    .setView(licenseScroll)
                    .setPositiveButton("閉じる", null)
                    .show()
            }
        }
        root.addView(licenseBtn)

        setContentView(rootScroll)
    }

    override fun onResume() {
        super.onResume()
        updateImeStatus()
    }

    private fun selectPerKeyCell(cellIndex: Int) {
        selectedCellIndex = cellIndex
        val row = cellIndex / GridHitTester.COLS + 1
        val col = cellIndex % GridHitTester.COLS + 1
        selectedCellLabel.text = "選択中: ${row}行目 ${col}列目 (キー #${cellIndex + 1})"
        perKeyEdit.setText(prefs.getPerKeyText(cellIndex))
        refreshPerKeyMap()
    }

    private fun refreshPerKeyMap() {
        for (i in 0 until GridHitTester.TOTAL_CELLS) {
            val btn = mapButtons[i] ?: continue
            val custom = prefs.getPerKeyText(i)
            val isSelected = (i == selectedCellIndex)
            btn.text = if (custom.isNotEmpty()) {
                custom.replace("\n", "").replace("\u2029", "↵").take(3)
            } else {
                val r = i / GridHitTester.COLS + 1
                val c = i % GridHitTester.COLS + 1
                "$r-$c"
            }
            when {
                isSelected -> {
                    btn.setBackgroundColor(Color.rgb(0, 145, 190))
                    btn.setTextColor(Color.WHITE)
                }
                custom.isNotEmpty() -> {
                    btn.setBackgroundColor(Color.rgb(55, 95, 70))
                    btn.setTextColor(Color.WHITE)
                }
                else -> {
                    btn.setBackgroundColor(Color.rgb(220, 222, 228))
                    btn.setTextColor(Color.rgb(40, 40, 46))
                }
            }
        }
    }

    private fun updateImeStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        statusText.text = if (enabled) {
            "状態: IME有効済み（『2. IMEを切替』で選択して利用できます）"
        } else {
            "状態: 未有効（先に『1. IMEを有効化』からONにしてください）"
        }
        statusText.setTextColor(if (enabled) Color.rgb(0, 140, 70) else Color.rgb(190, 60, 0))
    }

    private fun makeInsertButton(label: String, value: String): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val active = prefs.getSelectedSlot()
                val edit = slotEdits[active] ?: return@setOnClickListener
                val start = edit.selectionStart.coerceAtLeast(0)
                val end = edit.selectionEnd.coerceAtLeast(0)
                val min = minOf(start, end)
                val max = maxOf(start, end)
                edit.text.replace(min, max, value)
            }
        }
    }

    private fun makeHeightSlider(
        title: String,
        minDp: Int,
        maxDp: Int,
        initialDp: Int,
        onChanged: (Int) -> Unit
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        val label = TextView(this).apply {
            text = "$title: ${initialDp}dp"
            textSize = 13f
        }
        val seek = SeekBar(this).apply {
            max = maxDp - minDp
            progress = (initialDp - minDp).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = minDp + progress
                    label.text = "$title: ${value}dp"
                    if (fromUser) onChanged(value)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        box.addView(label)
        box.addView(seek)
        return box
    }

    private fun makeTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 20f
        setPadding(0, 0, 0, dp(4))
    }

    private fun makeSubtitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        setPadding(0, 0, 0, dp(10))
    }

    private fun makeCardBg(isNight: Boolean): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(if (isNight) Color.rgb(24, 28, 38) else Color.rgb(255, 255, 255))
            setStroke(dp(1), if (isNight) Color.rgb(42, 49, 66) else Color.rgb(226, 232, 240))
        }
    }

    private fun makeSectionHeader(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTypeface(null, android.graphics.Typeface.BOLD)
        setPadding(0, dp(16), 0, dp(6))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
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
    }
}
