package com.bot.whatsapp

import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import java.util.concurrent.Executors

data class CommanderResult(
    val rebuildUi: Boolean,
    val imagePickTarget: String?
)

object ChatCommanderEngine {

    private val chatExecutor = Executors.newSingleThreadExecutor()

    fun sendUserPromptAsync(
        context: Context,
        promptText: String,
        onComplete: (CommanderResult) -> Unit
    ) {
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty()) return

        BotConfig.appendChatTurn(
            context,
            ChatTurn(
                id = "u_${System.currentTimeMillis()}",
                isUser = true,
                text = cleanPrompt
            )
        )

        chatExecutor.execute {
            val appCtx = context.applicationContext
            if (!BotConfig.hasAiKey(appCtx)) {
                val (badges, res) = handleLocalOfflineFallback(appCtx, cleanPrompt)
                val reply = if (res.imagePickTarget != null) {
                    "Gallery khol raha hoon taaki aap apni pasand ki ${res.imagePickTarget.lowercase()} image select kar sakein!"
                } else if (badges.isNotEmpty()) {
                    "Local command apply ho gaya hai! Poori AI customization aur auto-agent creation ke liye upar 'API' par tap karke apni Gemini API Key dalein."
                } else {
                    "Main aapki har command (logo image, wallpaper, launcher icon, buttons, rules, aur agents) apply karne ke liye ready hoon! Upar 'API' mein Gemini API key dalein, ya direct 'Change logo' / 'Wallpaper' likhein."
                }
                BotConfig.appendChatTurn(
                    appCtx,
                    ChatTurn(
                        id = "ai_${System.currentTimeMillis()}",
                        isUser = false,
                        text = reply,
                        appliedBadges = badges
                    )
                )
                onComplete(res)
                return@execute
            }

            try {
                val history = BotConfig.getChatHistory(appCtx)
                val (replyText, actions) = AiBrainClient.runCommanderChat(appCtx, cleanPrompt, history)
                val (badges, res) = executeCommanderActions(appCtx, actions)

                BotConfig.appendChatTurn(
                    appCtx,
                    ChatTurn(
                        id = "ai_${System.currentTimeMillis()}",
                        isUser = false,
                        text = replyText,
                        appliedBadges = badges
                    )
                )
                onComplete(res)
            } catch (e: Exception) {
                BotConfig.appendChatTurn(
                    appCtx,
                    ChatTurn(
                        id = "ai_${System.currentTimeMillis()}",
                        isUser = false,
                        text = "AI se connect karte waqt error aaya: ${e.message}\nUpar 'API' mein apni Gemini key aur model (gemini-3.5-flash-lite) check karein."
                    )
                )
                onComplete(CommanderResult(rebuildUi = false, imagePickTarget = null))
            }
        }
    }

    private fun handleLocalOfflineFallback(context: Context, text: String): Pair<List<String>, CommanderResult> {
        val lower = text.lowercase()
        val badges = mutableListOf<String>()
        var rebuildUi = false
        var pickTarget: String? = null

        if (lower.contains("logo") && (lower.contains("change") || lower.contains("image") || lower.contains("photo") || lower.contains("lagao") || lower.contains("set"))) {
            pickTarget = "LOGO"
            badges.add("Opening Gallery for Logo")
        } else if (lower.contains("wallpaper") || (lower.contains("background") && (lower.contains("image") || lower.contains("photo") || lower.contains("pic")))) {
            pickTarget = "WALLPAPER"
            badges.add("Opening Gallery for Wallpaper")
        } else if (lower.contains("bubble") && (lower.contains("image") || lower.contains("photo") || lower.contains("pic"))) {
            pickTarget = "BUBBLE"
            badges.add("Opening Gallery for Bubble")
        }

        if (lower.contains("light") || lower.contains("white")) {
            BotConfig.setDarkMode(context, false)
            badges.add("Theme: Light White")
            rebuildUi = true
        } else if (lower.contains("dark") || lower.contains("black")) {
            BotConfig.setDarkMode(context, true)
            badges.add("Theme: Black Dark")
            rebuildUi = true
        }

        if (lower.contains("start") || lower.contains("chalu") || lower.contains("run")) {
            BotConfig.setRunning(context, true)
            startFgServiceSafe(context)
            badges.add("Bot Started")
        } else if (lower.contains("stop") || lower.contains("band")) {
            BotConfig.setRunning(context, false)
            context.stopService(Intent(context, BotForegroundService::class.java))
            badges.add("Bot Stopped")
        }
        return Pair(badges, CommanderResult(rebuildUi, pickTarget))
    }

    private fun executeCommanderActions(context: Context, actions: JSONArray): Pair<List<String>, CommanderResult> {
        val badges = mutableListOf<String>()
        var rebuildUi = false
        var pickTarget: String? = null

        for (i in 0 until actions.length()) {
            val act = actions.optJSONObject(i) ?: continue
            val type = act.optString("type", "").uppercase()

            when (type) {
                "PICK_IMAGE" -> {
                    val target = act.optString("target", "LOGO").trim().uppercase()
                    if (target in listOf("LOGO", "WALLPAPER", "BUBBLE")) {
                        pickTarget = target
                        badges.add("Opening Gallery ($target)")
                    }
                }
                "SET_BRAND" -> {
                    val appName = act.optString("app_name", "").trim()
                    if (appName.isNotEmpty()) {
                        BotConfig.setAppDisplayName(context, appName)
                        badges.add("App Name: $appName")
                    }
                    val emoji = act.optString("logo_emoji", "").trim()
                    if (emoji.isNotEmpty()) {
                        BotConfig.setLogoEmoji(context, emoji)
                        badges.add("Logo Badge: $emoji")
                    }
                    if (act.optBoolean("clear_logo_image", false)) {
                        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_LOGO)
                        badges.add("Logo Image Removed")
                    }
                    rebuildUi = true
                }
                "SET_WALLPAPER" -> {
                    if (act.optBoolean("clear_wallpaper", false)) {
                        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_WALLPAPER)
                        badges.add("Wallpaper Removed")
                    }
                    if (act.has("dim_percent")) {
                        val dim = act.optInt("dim_percent", 65)
                        BotConfig.setWallpaperDim(context, dim)
                        badges.add("Wallpaper Dim: $dim%")
                    }
                    rebuildUi = true
                }
                "SET_LAUNCHER_ICON" -> {
                    val style = act.optString("style", "Default").trim()
                    val applied = ImageUtils.applyLauncherIconStyle(context, style)
                    BotConfig.setLauncherStyle(context, applied)
                    badges.add("Home Launcher Icon: $applied")
                }
                "SET_BUBBLE" -> {
                    if (act.has("text")) {
                        val bTxt = act.optString("text", "")
                        BotConfig.setBubbleCustomText(context, bTxt)
                        badges.add("Bubble Text Updated")
                    }
                    if (act.has("color")) {
                        val bCol = act.optString("color", "")
                        BotConfig.setBubbleCustomColor(context, bCol)
                        badges.add("Bubble Color Updated")
                    }
                    if (act.has("size_dp")) {
                        val sz = act.optInt("size_dp", 58)
                        BotConfig.setBubbleSizeDp(context, sz)
                        badges.add("Bubble Size: ${sz}dp")
                    }
                    if (act.optBoolean("clear_bubble_image", false)) {
                        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_BUBBLE)
                        badges.add("Bubble Image Removed")
                    }
                    rebuildUi = true
                }
                "SET_THEME" -> {
                    if (act.has("dark_mode")) {
                        val dark = act.optBoolean("dark_mode", true)
                        BotConfig.setDarkMode(context, dark)
                        badges.add(if (dark) "Theme: Black Dark" else "Theme: Light White")
                    }
                    val accent = act.optString("accent_color", "").trim()
                    if (accent.isNotEmpty()) {
                        BotConfig.setAccentColorHex(context, accent)
                        badges.add("Accent Color Updated")
                    }
                    if (act.has("bg_color")) {
                        BotConfig.setCustomBgColor(context, act.optString("bg_color", ""))
                        badges.add("Background Color Updated")
                    }
                    if (act.has("bar_color")) {
                        BotConfig.setCustomBarColor(context, act.optString("bar_color", ""))
                        badges.add("Header/Bar Color Updated")
                    }
                    if (act.has("bubble_radius_dp")) {
                        val rad = act.optInt("bubble_radius_dp", 16)
                        BotConfig.setBubbleRadiusDp(context, rad)
                        badges.add("Chat Bubble Shape Updated")
                    }
                    rebuildUi = true
                }
                "SET_LAYOUT" -> {
                    val pos = act.optString("action_bar_position", "").trim()
                    if (pos.isNotEmpty()) {
                        BotConfig.setActionBarPosition(context, pos)
                        badges.add("Buttons Position: ${pos.uppercase()}")
                    }
                    if (act.has("show_sub_bar")) {
                        val showSub = act.optBoolean("show_sub_bar", true)
                        BotConfig.setShowSubBar(context, showSub)
                        badges.add("Status Bar: ${if (showSub) "Visible" else "Hidden"}")
                    }
                    if (act.has("show_header_run")) {
                        val showRun = act.optBoolean("show_header_run", true)
                        BotConfig.setShowHeaderRun(context, showRun)
                        badges.add("Header Run Button: ${if (showRun) "ON" else "OFF"}")
                    }
                    val orderArr = act.optJSONArray("header_order")
                    if (orderArr != null && orderArr.length() > 0) {
                        val list = mutableListOf<String>()
                        for (k in 0 until orderArr.length()) list.add(orderArr.optString(k))
                        BotConfig.setHeaderOrder(context, list)
                        badges.add("Header Reordered")
                    }
                    if (act.has("font_scale")) {
                        val scale = act.optDouble("font_scale", 1.0).toFloat()
                        BotConfig.setFontScale(context, scale)
                        badges.add("Text Size Updated")
                    }
                    rebuildUi = true
                }
                "ADD_BUTTON" -> {
                    val lbl = act.optString("label", "").trim()
                    val prm = act.optString("prompt", lbl).trim()
                    val col = act.optString("color", "").trim()
                    val idx = act.optInt("position", -1)
                    if (lbl.isNotEmpty()) {
                        BotConfig.addOrUpdateCustomButton(context, lbl, prm, col, idx)
                        badges.add("Button Added: $lbl")
                        rebuildUi = true
                    }
                }
                "REMOVE_BUTTON" -> {
                    val q = act.optString("label_query", "").trim()
                    if (q.isNotEmpty()) {
                        val removed = BotConfig.removeCustomButton(context, q)
                        badges.add(if (q.equals("RESET", true)) "Buttons Reset" else "Removed $removed Button(s)")
                        rebuildUi = true
                    }
                }
                "REORDER_BUTTONS" -> {
                    val arr = act.optJSONArray("order")
                    if (arr != null && arr.length() > 0) {
                        val names = mutableListOf<String>()
                        for (k in 0 until arr.length()) names.add(arr.optString(k))
                        BotConfig.reorderCustomButtons(context, names)
                        badges.add("Buttons Reordered")
                        rebuildUi = true
                    }
                }
                "RESET_ALL_DESIGN" -> {
                    BotConfig.resetAllVisualDesign(context)
                    badges.add("All Design & Images Reset")
                    rebuildUi = true
                }
                "ADD_RULE" -> {
                    val rule = act.optString("rule_text", "").trim()
                    if (rule.isNotEmpty()) {
                        BotConfig.addCustomRule(context, rule)
                        badges.add("Rule Added: ${rule.take(28)}")
                    }
                }
                "REMOVE_RULE" -> {
                    val q = act.optString("rule_query", "").trim()
                    if (q.isNotEmpty()) {
                        val count = BotConfig.removeCustomRule(context, q)
                        badges.add("Removed $count Rule(s)")
                    }
                }
                "CREATE_AGENT" -> {
                    val name = act.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        val spec = AgentSpec(
                            id = "chat_agent_${System.currentTimeMillis()}_$i",
                            name = name,
                            role = act.optString("role", "AI Specialist"),
                            specialty = act.optString("specialty", "Custom user-requested agent"),
                            triggerHint = act.optString("trigger_hint", ""),
                            systemPrompt = act.optString("system_prompt", "Understand the message and obey all rules."),
                            actionMode = act.optString("action_mode", "UNDERSTAND_AND_FORWARD"),
                            version = 1,
                            createdBy = "DEVELOPER_AGENT"
                        )
                        BotConfig.upsertAgent(context, spec)
                        BotConfig.incrementSpawnedCount(context)
                        BotConfig.addLog("Chat Created Agent: $name")
                        badges.add("Agent Created: $name")
                    }
                }
                "DELETE_AGENT" -> {
                    val target = act.optString("agent_name", "").trim()
                    val deleted = BotConfig.deleteAgentByQuery(context, target)
                    if (deleted != null) badges.add("Agent Deleted: $deleted")
                    else badges.add("Agent Not Found: $target")
                }
                "TOGGLE_AGENT" -> {
                    val target = act.optString("agent_name", "").trim()
                    val en = act.optBoolean("enabled", true)
                    val matched = BotConfig.toggleAgentByQuery(context, target, en)
                    if (matched != null) badges.add("${if (en) "Enabled" else "Disabled"}: $matched")
                }
                "SET_SOURCE" -> {
                    val name = act.optString("chat_name", BotConfig.getSourceChat(context))
                    val mode = act.optInt("app_mode", BotConfig.getSourceAppMode(context))
                    val sender = act.optString("sender", BotConfig.getSourceSender(context))
                    BotConfig.saveSourceConfig(context, name, mode, sender)
                    badges.add("Source Set: $name")
                }
                "SET_TARGET" -> {
                    val name = act.optString("chat_name", BotConfig.getTargetChat(context))
                    val phone = act.optString("phone", BotConfig.getTargetPhone(context))
                    val mode = act.optInt("app_mode", BotConfig.getTargetAppMode(context))
                    val prefix = act.optString("prefix", BotConfig.getTargetPrefix(context))
                    BotConfig.saveTargetConfig(context, name, phone, mode, prefix)
                    badges.add("Target Set: ${if (phone.length >= 10) "+$phone" else name}")
                }
                "SET_KEYWORDS" -> {
                    val en = act.optBoolean("enabled", true)
                    val arr = act.optJSONArray("keywords")
                    val lines = mutableListOf<String>()
                    if (arr != null) {
                        for (k in 0 until arr.length()) {
                            val kw = arr.optString(k).trim()
                            if (kw.isNotEmpty()) lines.add(kw)
                        }
                    }
                    if (lines.isNotEmpty()) {
                        BotConfig.saveKeywords(context, en, lines.joinToString("\n"))
                        badges.add("Keywords Updated (${lines.size})")
                    } else {
                        BotConfig.setKeywordsEnabled(context, en)
                        badges.add("Keyword Filter: ${if (en) "ON" else "OFF"}")
                    }
                }
                "SET_EXACT_COPY" -> {
                    val exact = act.optBoolean("exact_copy", true)
                    BotConfig.setExactCopyMode(context, exact)
                    badges.add(if (exact) "Mode: Exact Original Text" else "Mode: AI Smart Rewrite")
                }
                "SET_PURE_TEXT" -> {
                    val pure = act.optBoolean("pure_text_only", true)
                    BotConfig.setPureTextOnly(context, pure)
                    badges.add("Pure Text Filter: ${if (pure) "ON" else "OFF"}")
                }
                "SET_BOT_RUNNING" -> {
                    val run = act.optBoolean("running", true)
                    BotConfig.setRunning(context, run)
                    if (run) {
                        startFgServiceSafe(context)
                        badges.add("Bot Started (Live)")
                    } else {
                        context.stopService(Intent(context, BotForegroundService::class.java))
                        badges.add("Bot Stopped")
                    }
                }
                "RUN_SELF_TRAIN" -> {
                    AgentSwarmEngine.triggerTrainingAsync(context, null)
                    badges.add("Self-Training Started")
                }
                "TEST_PASTE" -> {
                    BotConfig.setRunning(context, true)
                    BotConfig.queueOutputForDelivery("AI Commander Test: Connection OK")
                    badges.add("Test Paste Triggered")
                }
            }
        }
        return Pair(badges, CommanderResult(rebuildUi, pickTarget))
    }

    private fun startFgServiceSafe(context: Context) {
        val fgIntent = Intent(context, BotForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(fgIntent)
            } else {
                context.startService(fgIntent)
            }
        } catch (_: Exception) {}
    }
}
