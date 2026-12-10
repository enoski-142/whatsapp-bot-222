package com.bot.whatsapp

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private var permissionDialogShownOnce = false
    private var isThinking = false
    private var pendingImageTarget: String = "LOGO"

    private var statusBadgeView: TextView? = null
    private var headerRunBtn: Button? = null
    private var apiChipBtn: Button? = null
    private var permChipBtn: Button? = null
    private var subInfoView: TextView? = null
    private var chatScrollView: ScrollView? = null
    private var chatMessagesContainer: LinearLayout? = null
    private var promptInputBox: EditText? = null
    private var sendPromptBtn: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            seedWelcomeMessageIfNeeded()
            buildChatUi()
        } catch (e: Throwable) {
            showCrashScreen(e)
        }
    }

    override fun onResume() {
        super.onResume()
        BotConfig.onUiStateChanged = { runOnUiThread { refreshAll() } }
        BotConfig.onLayoutRebuildNeeded = { runOnUiThread { buildChatUi() } }

        if (isNotificationListenerEnabled()) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(this, BotNotificationListener::class.java)
                )
            } catch (_: Exception) {}
        }
        refreshAll()

        if (!permissionDialogShownOnce && !hasAllCorePermissions()) {
            permissionDialogShownOnce = true
            showPermissionsWindow()
        }
    }

    override fun onPause() {
        super.onPause()
        BotConfig.onUiStateChanged = null
        BotConfig.onLayoutRebuildNeeded = null
    }

    private fun launchImagePicker(target: String) {
        pendingImageTarget = target
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PICK_IMAGE)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                }
                @Suppress("DEPRECATION")
                startActivityForResult(fallback, REQ_PICK_IMAGE)
            } catch (_: Exception) {
                Toast.makeText(this, "Gallery open nahi ho payi", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val target = pendingImageTarget
            val (fileName, maxDim, circular) = when (target) {
                "WALLPAPER" -> Triple(ImageUtils.FILE_WALLPAPER, 1280, false)
                "BUBBLE" -> Triple(ImageUtils.FILE_BUBBLE, 256, true)
                else -> Triple(ImageUtils.FILE_LOGO, 256, true)
            }
            val saved = ImageUtils.saveResizedImageFromUri(this, uri, fileName, maxDim, circular)
            if (saved) {
                BotConfig.appendChatTurn(
                    this,
                    ChatTurn(
                        id = "img_${System.currentTimeMillis()}",
                        isUser = false,
                        text = "$target image update ho gayi hai!",
                        appliedBadges = listOf("$target Photo Saved")
                    )
                )
                buildChatUi()
                BotConfig.triggerLayoutRebuild()
            } else {
                Toast.makeText(this, "Image load nahi ho payi, koi aur photo try karein", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun seedWelcomeMessageIfNeeded() {
        if (BotConfig.getChatHistory(this).isEmpty()) {
            BotConfig.appendChatTurn(
                this,
                ChatTurn(
                    id = "welcome_1",
                    isUser = false,
                    text = "Namaste! Yeh ab ek Universal Self-Updating App hai.\n\n" +
                        "Aap chat mein likh kar kuch bhi badal sakte hain:\n" +
                        "• Logo & Images: 'App ka logo image change karo', 'Background wallpaper lagao', ya 'Floating bubble photo set karo'\n" +
                        "• Home Screen Icon: 'Home screen launcher icon Gold / Stealth / Emerald / Purple / Minimal kar do'\n" +
                        "• Brand & Design: 'App ka naam My Trading AI aur accent color purple kar do' ya 'Action buttons upar lagao'\n" +
                        "• Rules & Agents: 'Rule add karo: sirf payment messages bhejo' ya 'Ek crypto alert agent banao'"
                )
            )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun sp(base: Float): Float = base * BotConfig.getFontScale(this)

    private fun roundedBg(fillColor: Int, radiusDp: Int, strokeColor: Int = Color.TRANSPARENT, strokeDp: Int = 0): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fillColor)
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }
    }

    private fun buildActionChipsBar(barColor: Int, bgColor: Int, borderColor: Int, textPrimary: Int): HorizontalScrollView {
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(barColor)
            setPadding(dp(10), dp(7), dp(10), dp(6))
        }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val customButtons = BotConfig.getCustomButtons(this)
        for (btnSpec in customButtons) {
            val hasCustomColor = btnSpec.colorHex.isNotEmpty()
            val fill = if (hasCustomColor) {
                try { Color.parseColor(btnSpec.colorHex) } catch (_: Exception) { bgColor }
            } else {
                bgColor
            }
            val txtCol = if (hasCustomColor) Color.WHITE else textPrimary
            val strokeCol = if (hasCustomColor) Color.TRANSPARENT else borderColor

            val chip = TextView(this).apply {
                text = btnSpec.label
                textSize = sp(11.5f)
                setTypeface(null, if (hasCustomColor) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(txtCol)
                background = roundedBg(fill, 16, strokeCol, if (hasCustomColor) 0 else 1)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) }
                setOnClickListener {
                    promptInputBox?.setText(btnSpec.commandPrompt)
                    sendCurrentPrompt()
                }
            }
            chipRow.addView(chip)
        }
        chipScroll.addView(chipRow)
        return chipScroll
    }

    private fun buildChatUi() {
        val dark = BotConfig.isDarkMode(this)
        val accentHex = BotConfig.getAccentColorHex(this)
        val accentColor = try { Color.parseColor(accentHex) } catch (_: Exception) { Color.parseColor("#2563EB") }

        val customBg = BotConfig.getCustomBgColor(this)
        val bgColor = if (customBg.isNotEmpty()) {
            try { Color.parseColor(customBg) } catch (_: Exception) { if (dark) Color.parseColor("#0B0C10") else Color.parseColor("#F4F6FA") }
        } else {
            if (dark) Color.parseColor("#0B0C10") else Color.parseColor("#F4F6FA")
        }

        val customBar = BotConfig.getCustomBarColor(this)
        val barColor = if (customBar.isNotEmpty()) {
            try { Color.parseColor(customBar) } catch (_: Exception) { if (dark) Color.parseColor("#14161F") else Color.parseColor("#FFFFFF") }
        } else {
            if (dark) Color.parseColor("#14161F") else Color.parseColor("#FFFFFF")
        }

        val borderColor = if (dark) Color.parseColor("#272B3A") else Color.parseColor("#DCE1EC")
        val textPrimary = if (dark) Color.parseColor("#F3F5FA") else Color.parseColor("#11131B")
        val textSecondary = if (dark) Color.parseColor("#9DA5B8") else Color.parseColor("#575E70")

        window.statusBarColor = barColor

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(barColor)
            setPadding(dp(12), dp(34), dp(12), dp(10))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val logoBmp = ImageUtils.loadLocalBitmap(this, ImageUtils.FILE_LOGO)
        if (logoBmp != null) {
            val logoImg = ImageView(this).apply {
                setImageBitmap(logoBmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(8) }
                setOnClickListener { launchImagePicker("LOGO") }
            }
            titleWrap.addView(logoImg)
        } else {
            val logoBadge = TextView(this).apply {
                text = BotConfig.getLogoEmoji(this@MainActivity)
                textSize = sp(14f)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accentColor)
                }
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(8) }
                setOnClickListener { launchImagePicker("LOGO") }
            }
            titleWrap.addView(logoBadge)
        }

        val titleTv = TextView(this).apply {
            text = BotConfig.getAppDisplayName(this@MainActivity)
            textSize = sp(16.5f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(textPrimary)
            maxLines = 1
        }
        val badgeTv = TextView(this).apply {
            textSize = sp(9.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(6) }
        }
        statusBadgeView = badgeTv
        titleWrap.addView(titleTv)
        titleWrap.addView(badgeTv)
        topRow.addView(titleWrap)

        fun makeHeaderChip(label: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                isAllCaps = false
                textSize = sp(10.5f)
                setTextColor(textPrimary)
                background = roundedBg(bgColor, 10, borderColor, 1)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(4) }
                setOnClickListener { onClick() }
            }
        }

        headerRunBtn = null
        apiChipBtn = null
        permChipBtn = null

        val headerOrder = BotConfig.getHeaderOrder(this)
        val showRun = BotConfig.isShowHeaderRun(this)
        for (item in headerOrder) {
            when (item) {
                "RUN" -> if (showRun) {
                    val rb = makeHeaderChip("Run") {
                        val next = !BotConfig.isRunning(this)
                        BotConfig.setRunning(this, next)
                        if (next) {
                            val fg = Intent(this, BotForegroundService::class.java)
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(fg)
                                else startService(fg)
                            } catch (_: Exception) {}
                        } else {
                            stopService(Intent(this, BotForegroundService::class.java))
                        }
                        refreshAll()
                    }
                    headerRunBtn = rb
                    topRow.addView(rb)
                }
                "API" -> {
                    val ab = makeHeaderChip("API") { showAiSetupDialog() }
                    apiChipBtn = ab
                    topRow.addView(ab)
                }
                "PERMS" -> {
                    val pb = makeHeaderChip("Perms") { showPermissionsWindow() }
                    permChipBtn = pb
                    topRow.addView(pb)
                }
                "PANEL" -> {
                    val mb = makeHeaderChip("Panel") { showControlPanelSheet() }
                    topRow.addView(mb)
                }
            }
        }
        topBar.addView(topRow)

        if (BotConfig.isShowSubBar(this)) {
            val subInfo = TextView(this).apply {
                textSize = sp(11f)
                setTextColor(textSecondary)
                setPadding(0, dp(5), 0, 0)
            }
            subInfoView = subInfo
            topBar.addView(subInfo)
        } else {
            subInfoView = null
        }

        root.addView(topBar)

        root.addView(View(this).apply {
            setBackgroundColor(borderColor)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        })

        val actionBarPos = BotConfig.getActionBarPosition(this)
        if (actionBarPos == "TOP") {
            root.addView(buildActionChipsBar(barColor, bgColor, borderColor, textPrimary))
            root.addView(View(this).apply {
                setBackgroundColor(borderColor)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            })
        }

        val chatFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val wallBmp = ImageUtils.loadLocalBitmap(this, ImageUtils.FILE_WALLPAPER)
        if (wallBmp != null) {
            chatFrame.background = BitmapDrawable(resources, wallBmp)
            val dimPercent = BotConfig.getWallpaperDim(this)
            val alpha = ((dimPercent / 100f) * 255).toInt().coerceIn(0, 235)
            val overlayBase = if (dark) Color.BLACK else Color.WHITE
            val dimView = View(this).apply {
                setBackgroundColor(Color.argb(alpha, Color.red(overlayBase), Color.green(overlayBase), Color.blue(overlayBase)))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            chatFrame.addView(dimView)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        chatScrollView = scroll

        val msgContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        chatMessagesContainer = msgContainer
        scroll.addView(msgContainer)
        chatFrame.addView(scroll)
        root.addView(chatFrame)

        if (actionBarPos != "TOP") {
            root.addView(buildActionChipsBar(barColor, bgColor, borderColor, textPrimary))
        }

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(barColor)
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }

        val inputBox = EditText(this).apply {
            hint = "Logo, wallpaper, icon, buttons ya rules likhein..."
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
            textSize = sp(14f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
            background = roundedBg(bgColor, 20, borderColor, 1)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        promptInputBox = inputBox

        val sendBtn = Button(this).apply {
            text = "Send"
            isAllCaps = false
            textSize = sp(13.5f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg(accentColor, 20)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
            setOnClickListener { sendCurrentPrompt() }
        }
        sendPromptBtn = sendBtn

        inputBar.addView(inputBox)
        inputBar.addView(sendBtn)
        root.addView(inputBar)

        setContentView(root)
        refreshAll()
    }

    private fun sendCurrentPrompt() {
        if (isThinking) return
        val text = promptInputBox?.text?.toString()?.trim() ?: ""
        if (text.isEmpty()) return

        promptInputBox?.setText("")
        isThinking = true
        sendPromptBtn?.text = "..."
        refreshAll()

        ChatCommanderEngine.sendUserPromptAsync(this, text) { result ->
            runOnUiThread {
                isThinking = false
                sendPromptBtn?.text = "Send"
                if (result.rebuildUi) {
                    buildChatUi()
                } else {
                    refreshAll()
                }
                result.imagePickTarget?.let { target ->
                    launchImagePicker(target)
                }
            }
        }
    }

    private fun refreshAll() {
        val running = BotConfig.isRunning(this)
        val agentCount = BotConfig.getAgents(this).count { it.enabled }
        val ruleCount = BotConfig.getCustomRules(this).size
        val aiReady = BotConfig.hasAiKey(this)
        val permsReady = hasAllCorePermissions()

        statusBadgeView?.apply {
            text = if (running) "● LIVE ($agentCount)" else "● OFF"
            setTextColor(if (running) Color.parseColor("#16A34A") else Color.parseColor("#DC2626"))
            background = roundedBg(
                if (running) Color.parseColor("#1E16A34A") else Color.parseColor("#1EDC2626"),
                12
            )
        }

        headerRunBtn?.apply {
            text = if (running) "Stop" else "Run"
            setTextColor(Color.WHITE)
            background = roundedBg(if (running) Color.parseColor("#DC2626") else Color.parseColor("#16A34A"), 10)
        }

        apiChipBtn?.apply {
            text = if (aiReady) "API ●" else "API!"
            setTextColor(if (aiReady) Color.parseColor("#16A34A") else Color.parseColor("#DC2626"))
        }

        permChipBtn?.apply {
            text = if (permsReady) "Perms ●" else "Perms!"
            setTextColor(if (permsReady) Color.parseColor("#16A34A") else Color.parseColor("#DC2626"))
        }

        val src = BotConfig.getSourceChat(this).ifEmpty { "Not set" }
        val tgt = if (BotConfig.getTargetPhone(this).length >= 10) "+${BotConfig.getTargetPhone(this)}"
        else BotConfig.getTargetChat(this).ifEmpty { "Not set" }
        val modeTag = if (BotConfig.isExactCopyMode(this)) "Exact" else "AI"
        subInfoView?.text = "Source: $src → Target: $tgt | Rules: $ruleCount | $modeTag | Sent: ${BotConfig.forwardedCount}"

        renderChatMessages()
    }

    private fun renderChatMessages() {
        val container = chatMessagesContainer ?: return
        container.removeAllViews()

        val dark = BotConfig.isDarkMode(this)
        val accentHex = BotConfig.getAccentColorHex(this)
        val userBubbleBg = try { Color.parseColor(accentHex) } catch (_: Exception) { Color.parseColor("#2563EB") }
        val radius = BotConfig.getBubbleRadiusDp(this)

        val aiCardBg = if (dark) Color.parseColor("#E6161822") else Color.parseColor("#F2FFFFFF")
        val aiBorder = if (dark) Color.parseColor("#2A2E3F") else Color.parseColor("#DCE1EC")
        val textPrimary = if (dark) Color.parseColor("#F3F5FA") else Color.parseColor("#11131B")
        val textSecondary = if (dark) Color.parseColor("#9DA5B8") else Color.parseColor("#575E70")

        val history = BotConfig.getChatHistory(this)
        for (turn in history) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (turn.isUser) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }

            val bubble = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                if (turn.isUser) {
                    background = roundedBg(userBubbleBg, radius)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                } else {
                    background = roundedBg(aiCardBg, radius, aiBorder, 1)
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (turn.isUser) leftMargin = dp(48) else rightMargin = dp(24)
                }
            }

            if (!turn.isUser) {
                bubble.addView(TextView(this).apply {
                    text = "✦ ${BotConfig.getAppDisplayName(this@MainActivity)}"
                    textSize = sp(11f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(userBubbleBg)
                    setPadding(0, 0, 0, dp(4))
                })
            }

            bubble.addView(TextView(this).apply {
                text = turn.text
                textSize = sp(14f)
                setTextColor(if (turn.isUser) Color.WHITE else textPrimary)
                setTextIsSelectable(true)
            })

            if (turn.appliedBadges.isNotEmpty()) {
                val badgeWrap = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(8), 0, 0)
                }
                for (b in turn.appliedBadges) {
                    badgeWrap.addView(TextView(this).apply {
                        text = "✓ $b"
                        textSize = sp(11.5f)
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor("#16A34A"))
                        background = roundedBg(Color.parseColor("#2416A34A"), 8)
                        setPadding(dp(8), dp(4), dp(8), dp(4))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(4) }
                    })
                }
                bubble.addView(badgeWrap)
            }

            row.addView(bubble)
            container.addView(row)
        }

        if (isThinking) {
            val thinkingTv = TextView(this).apply {
                text = "✦ AI Commander app update kar raha hai..."
                textSize = sp(12.5f)
                setTextColor(textSecondary)
                setPadding(dp(8), dp(4), dp(8), dp(8))
            }
            container.addView(thinkingTv)
        }

        chatScrollView?.post {
            chatScrollView?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun showControlPanelSheet() {
        val options = arrayOf(
            "1. Universal Images & Icons (Logo / Wallpaper / Bubble / Launcher)",
            "2. Source & Target WhatsApp Chat Setup",
            "3. Active Agents (${BotConfig.getAgents(this).size}) — View / Delete",
            "4. Active Do's & Don'ts Rules (${BotConfig.getCustomRules(this).size})",
            "5. Self-Training Memory & Feedback (${BotConfig.getMemoryRecords(this).size})",
            "6. Live Execution Logs",
            "7. Test Paste to Target WhatsApp",
            "8. Reset All Visual Design & Images",
            "9. Clear Chat History"
        )
        AlertDialog.Builder(this)
            .setTitle("Universal AI Control Panel")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showUniversalVisualDialog()
                    1 -> showQuickChatSetupDialog()
                    2 -> showAgentListDialog()
                    3 -> showRulesListDialog()
                    4 -> showMemoryDialog()
                    5 -> showLogsDialog()
                    6 -> {
                        if (!BotConfig.hasTargetConfigured(this)) {
                            Toast.makeText(this, "Pehle Target Chat set karein", Toast.LENGTH_SHORT).show()
                        } else {
                            BotConfig.setRunning(this, true)
                            BotConfig.queueOutputForDelivery("WhatsApp AI Test: Connection OK")
                            Toast.makeText(this, "Test message bheja ja raha hai...", Toast.LENGTH_SHORT).show()
                        }
                    }
                    7 -> {
                        BotConfig.resetAllVisualDesign(this)
                        buildChatUi()
                        BotConfig.triggerLayoutRebuild()
                        Toast.makeText(this, "All design & images reset!", Toast.LENGTH_SHORT).show()
                    }
                    8 -> {
                        BotConfig.clearChatHistory(this)
                        seedWelcomeMessageIfNeeded()
                        refreshAll()
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showUniversalVisualDialog() {
        val items = arrayOf(
            "Pick Brand Logo Image (From Gallery)",
            "Remove Logo Image",
            "Pick Chat Background Wallpaper (From Gallery)",
            "Remove Background Wallpaper",
            "Pick Floating Bubble Image (From Gallery)",
            "Remove Floating Bubble Image",
            "Home Screen Launcher Icon: Default (Blue AI)",
            "Home Screen Launcher Icon: Stealth (Black)",
            "Home Screen Launcher Icon: Emerald (Green)",
            "Home Screen Launcher Icon: Gold (VIP)",
            "Home Screen Launcher Icon: Purple (Cyber)",
            "Home Screen Launcher Icon: Minimal (White)"
        )
        AlertDialog.Builder(this)
            .setTitle("Universal Logo, Images & Icons")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> launchImagePicker("LOGO")
                    1 -> { ImageUtils.deleteLocalImage(this, ImageUtils.FILE_LOGO); buildChatUi() }
                    2 -> launchImagePicker("WALLPAPER")
                    3 -> { ImageUtils.deleteLocalImage(this, ImageUtils.FILE_WALLPAPER); buildChatUi() }
                    4 -> launchImagePicker("BUBBLE")
                    5 -> { ImageUtils.deleteLocalImage(this, ImageUtils.FILE_BUBBLE); BotConfig.triggerLayoutRebuild() }
                    6 -> switchLauncherWithToast("Default")
                    7 -> switchLauncherWithToast("Stealth")
                    8 -> switchLauncherWithToast("Emerald")
                    9 -> switchLauncherWithToast("Gold")
                    10 -> switchLauncherWithToast("Purple")
                    11 -> switchLauncherWithToast("Minimal")
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun switchLauncherWithToast(style: String) {
        val applied = ImageUtils.applyLauncherIconStyle(this, style)
        BotConfig.setLauncherStyle(this, applied)
        Toast.makeText(this, "Home screen icon '$applied' set ho gaya (2-3 sec mein update hoga)", Toast.LENGTH_LONG).show()
    }

    private fun showQuickChatSetupDialog() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }

        val srcInput = EditText(this).apply {
            hint = "Source Chat Name"
            setText(BotConfig.getSourceChat(this@MainActivity))
        }
        val srcRg = RadioGroup(this)
        val sBoth = RadioButton(this).apply { id = View.generateViewId(); text = "Both WA" }
        val sNorm = RadioButton(this).apply { id = View.generateViewId(); text = "Normal WA" }
        val sBiz = RadioButton(this).apply { id = View.generateViewId(); text = "Business WA" }
        srcRg.addView(sBoth); srcRg.addView(sNorm); srcRg.addView(sBiz)
        when (BotConfig.getSourceAppMode(this)) {
            1 -> srcRg.check(sNorm.id)
            2 -> srcRg.check(sBiz.id)
            else -> srcRg.check(sBoth.id)
        }

        val tgtInput = EditText(this).apply {
            hint = "Target Chat / Group Name"
            setText(BotConfig.getTargetChat(this@MainActivity))
        }
        val phoneInput = EditText(this).apply {
            hint = "Ya Target Phone: 91XXXXXXXXXX"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(BotConfig.getTargetPhone(this@MainActivity))
        }
        val tgtRg = RadioGroup(this)
        val tNorm = RadioButton(this).apply { id = View.generateViewId(); text = "Normal WA" }
        val tBiz = RadioButton(this).apply { id = View.generateViewId(); text = "Business WA" }
        tgtRg.addView(tNorm); tgtRg.addView(tBiz)
        tgtRg.check(if (BotConfig.getTargetAppMode(this) == 1) tBiz.id else tNorm.id)

        val detected = BotConfig.getDetectedChatsList()
        if (detected.isNotEmpty()) {
            val pickBtn = Button(this).apply {
                text = "Detected Chats (${detected.size}) se Pick Karein"
                isAllCaps = false
                setOnClickListener {
                    val labels = detected.map { "[${it.appLabel()}] ${it.chatTitle}" }.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Detected Chats")
                        .setItems(labels) { _, idx ->
                            val c = detected[idx]
                            srcInput.setText(c.chatTitle)
                            srcRg.check(if (c.pkg == "com.whatsapp.w4b") sBiz.id else sNorm.id)
                        }
                        .show()
                }
            }
            layout.addView(pickBtn)
        }

        layout.addView(TextView(this).apply { text = "\n1. Source Chat:" })
        layout.addView(srcInput)
        layout.addView(srcRg)
        layout.addView(TextView(this).apply { text = "\n2. Target Chat Name:" })
        layout.addView(tgtInput)
        layout.addView(TextView(this).apply { text = "Ya Direct Phone Number:" })
        layout.addView(phoneInput)
        layout.addView(tgtRg)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("WhatsApp Chat Setup")
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                val sMode = when (srcRg.checkedRadioButtonId) {
                    sNorm.id -> 1
                    sBiz.id -> 2
                    else -> 0
                }
                val tMode = if (tgtRg.checkedRadioButtonId == tBiz.id) 1 else 0
                BotConfig.saveSourceConfig(this, srcInput.text.toString(), sMode, BotConfig.getSourceSender(this))
                BotConfig.saveTargetConfig(this, tgtInput.text.toString(), phoneInput.text.toString(), tMode, BotConfig.getTargetPrefix(this))
                refreshAll()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAgentListDialog() {
        val agents = BotConfig.getAgents(this)
        val items = agents.map { a ->
            val tag = if (a.createdBy == "DEVELOPER_AGENT") "[AI CREATED]" else "[CORE]"
            "$tag ${a.name} [${if (a.enabled) "ON" else "OFF"}]\n${a.specialty}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Active Agents (${agents.size})")
            .setItems(items) { _, which ->
                val a = agents[which]
                AlertDialog.Builder(this)
                    .setTitle(a.name)
                    .setMessage("Specialty: ${a.specialty}\nTriggers: ${a.triggerHint}\nPrompt: ${a.systemPrompt}")
                    .setPositiveButton(if (a.enabled) "Disable" else "Enable") { _, _ ->
                        BotConfig.upsertAgent(this, a.copy(enabled = !a.enabled))
                        refreshAll()
                    }
                    .setNeutralButton("Delete") { _, _ ->
                        BotConfig.deleteAgentByQuery(this, a.id)
                        refreshAll()
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showRulesListDialog() {
        val rules = BotConfig.getCustomRules(this)
        if (rules.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Do's & Don'ts Rules")
                .setMessage("Abhi koi custom rule nahi hai. Chat mein likhein:\n'Rule add karo: sirf order messages bhejo, good morning skip karo'")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Active Rules (${rules.size}) — Tap to Delete")
            .setItems(rules.toTypedArray()) { _, which ->
                BotConfig.removeCustomRule(this, rules[which])
                refreshAll()
            }
            .setNeutralButton("Clear All") { _, _ ->
                BotConfig.removeCustomRule(this, "ALL")
                refreshAll()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showMemoryDialog() {
        val mems = BotConfig.getMemoryRecords(this)
        val playbook = BotConfig.getLearnedPlaybook(this)
        val items = mutableListOf("PLAYBOOK:\n${playbook.ifEmpty { "(Training pending)" }}")
        mems.take(12).forEach { m ->
            items.add("[${m.outcome} | ${m.feedback}] ${m.handledByAgent}\n${m.rawMessage.take(50)}")
        }
        AlertDialog.Builder(this)
            .setTitle("Self-Training Memory (${mems.size})")
            .setItems(items.toTypedArray()) { _, which ->
                if (which > 0) {
                    val m = mems[which - 1]
                    AlertDialog.Builder(this)
                        .setTitle("Training Feedback")
                        .setMessage("Message: ${m.rawMessage}\nIntent: ${m.understoodIntent}")
                        .setPositiveButton("GOOD") { _, _ -> BotConfig.updateMemoryFeedback(this, m.id, "GOOD") }
                        .setNeutralButton("BAD") { _, _ -> BotConfig.updateMemoryFeedback(this, m.id, "BAD") }
                        .setNegativeButton("Close", null)
                        .show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showLogsDialog() {
        val logs = BotConfig.recentLogs.joinToString("\n").ifEmpty { "No logs yet." }
        AlertDialog.Builder(this)
            .setTitle("Live Logs")
            .setMessage(logs)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showAiSetupDialog() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }

        val rg = RadioGroup(this)
        val rbGemini = RadioButton(this).apply { id = View.generateViewId(); text = "Google Gemini API (Recommended)" }
        val rbOpenAi = RadioButton(this).apply { id = View.generateViewId(); text = "OpenAI / Groq / OpenRouter" }
        rg.addView(rbGemini); rg.addView(rbOpenAi)
        if (BotConfig.getAiProvider(this) == 1) rg.check(rbOpenAi.id) else rg.check(rbGemini.id)

        val keyInput = EditText(this).apply {
            hint = "Gemini API Key paste karein (AIza...)"
            setText(BotConfig.getAiApiKey(this@MainActivity))
        }
        val modelInput = EditText(this).apply {
            hint = "Model (gemini-3.5-flash-lite)"
            setText(BotConfig.getAiModel(this@MainActivity))
        }
        val endpointInput = EditText(this).apply {
            hint = "Endpoint (sirf OpenAI-compatible ke liye)"
            setText(BotConfig.getAiEndpoint(this@MainActivity))
        }

        layout.addView(TextView(this).apply { text = "Provider:" })
        layout.addView(rg)
        layout.addView(TextView(this).apply { text = "\nAPI Key:" })
        layout.addView(keyInput)
        layout.addView(TextView(this).apply { text = "\nModel Name (Default: gemini-3.5-flash-lite):" })
        layout.addView(modelInput)
        layout.addView(TextView(this).apply { text = "\nEndpoint URL (Optional):" })
        layout.addView(endpointInput)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("Connect Gemini API Key")
            .setView(scroll)
            .setPositiveButton("Save & Connect") { _, _ ->
                val prov = if (rg.checkedRadioButtonId == rbOpenAi.id) 1 else 0
                val defModel = if (prov == 0) "gemini-3.5-flash-lite" else "gpt-4o-mini"
                val mdl = modelInput.text.toString().trim().ifEmpty { defModel }
                BotConfig.saveAiSettings(this, prov, keyInput.text.toString(), mdl, endpointInput.text.toString())
                refreshAll()
                Toast.makeText(this, "API Key saved! Testing connection...", Toast.LENGTH_SHORT).show()
                Thread {
                    val (ok, msg) = AiBrainClient.testConnection(this)
                    runOnUiThread {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        if (ok) {
                            BotConfig.appendChatTurn(
                                this,
                                ChatTurn(
                                    id = "conn_${System.currentTimeMillis()}",
                                    isUser = false,
                                    text = "Gemini API connect ho gaya ($mdl)! Ab aap chat mein likh kar logo image, wallpaper, home icon, buttons, rules ya agents sab kuch badal sakte hain."
                                )
                            )
                        }
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPermissionsWindow() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }

        fun addStep(title: String, granted: Boolean?, guide: String, btnText: String, onClick: () -> Unit) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg(Color.parseColor("#14888888"), 10, Color.parseColor("#33888888"), 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val tag = when (granted) { true -> "[ON] "; false -> "[OFF] "; null -> "[GUIDE] " }
            top.addView(TextView(this).apply {
                text = tag + title
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(when (granted) {
                    true -> Color.parseColor("#16A34A")
                    false -> Color.parseColor("#DC2626")
                    null -> Color.parseColor("#2563EB")
                })
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(Button(this).apply {
                text = if (granted == true) "Done" else btnText
                isAllCaps = false
                textSize = 12f
                setOnClickListener { onClick() }
            })
            box.addView(top)
            box.addView(TextView(this).apply {
                text = guide
                textSize = 11.5f
                setPadding(0, dp(4), 0, 0)
            })
            layout.addView(box)
        }

        addStep(
            "Restricted Setting Unlock (Android 13+)",
            null,
            "Agar Notification/Accessibility greyed out ho: Open App Info -> 3 dots (⋮) -> Allow restricted settings -> PIN verify karein.",
            "Open App Info"
        ) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            catch (_: Exception) {}
        }

        addStep(
            "1. Notification Access (Chat Reader)",
            isNotificationListenerEnabled(),
            "Notification access -> 'WhatsApp AI' -> Switch ON -> Allow.",
            "Open Setting"
        ) {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
        }

        addStep(
            "2. Accessibility Service (Auto Paste)",
            isAccessibilityEnabled(),
            "Accessibility -> Installed apps -> 'WhatsApp bot Auto Paste' -> Switch ON -> Allow.",
            "Open Setting"
        ) {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
        }

        addStep(
            "3. Display Over Apps (Floating Bubble)",
            Settings.canDrawOverlays(this),
            "Display over other apps -> 'WhatsApp AI' -> Allow ON karein.",
            "Open Setting"
        ) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
        }

        addStep(
            "4. Battery Unrestricted (Background)",
            isBatteryOptimizationIgnored(),
            "Popup mein Allow dabayein taaki background mein service band na ho.",
            "Allow"
        ) {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }

        scroll.addView(layout)
        AlertDialog.Builder(this)
            .setTitle("Permissions Setup")
            .setView(scroll)
            .setPositiveButton("Refresh") { _, _ -> refreshAll(); showPermissionsWindow() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun hasAllCorePermissions(): Boolean = isNotificationListenerEnabled() && isAccessibilityEnabled()

    private fun isNotificationListenerEnabled(): Boolean {
        return try {
            (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
        } catch (_: Exception) { false }
    }

    private fun isAccessibilityEnabled(): Boolean {
        return try {
            val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.resolveInfo?.serviceInfo?.packageName == packageName }
        } catch (_: Exception) { false }
    }

    private fun isBatteryOptimizationIgnored(): Boolean {
        return try {
            (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
        } catch (_: Exception) { false }
    }

    private fun showCrashScreen(e: Throwable) {
        val tv = TextView(this).apply {
            text = "Error:\n${e.javaClass.name}: ${e.message}\n\n${e.stackTraceToString()}"
            setPadding(32, 64, 32, 32)
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(tv) })
    }

    companion object {
        private const val REQ_PICK_IMAGE = 2026
    }
}
