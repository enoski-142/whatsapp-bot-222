package com.bot.whatsapp

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ConcurrentLinkedQueue

object BotConfig {
    private const val PREFS = "whatsapp_ai_universal_v6_prefs"

    private const val KEY_APP_DISPLAY_NAME = "app_display_name"
    private const val KEY_LOGO_EMOJI = "logo_emoji"
    private const val KEY_WALLPAPER_DIM = "wallpaper_dim"
    private const val KEY_LAUNCHER_STYLE = "launcher_style"

    private const val KEY_BUBBLE_TEXT = "bubble_text"
    private const val KEY_BUBBLE_COLOR = "bubble_color"
    private const val KEY_BUBBLE_SIZE_DP = "bubble_size_dp"

    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_ACCENT_COLOR = "accent_color"
    private const val KEY_CUSTOM_BG_COLOR = "custom_bg_color"
    private const val KEY_CUSTOM_BAR_COLOR = "custom_bar_color"
    private const val KEY_BUBBLE_RADIUS_DP = "bubble_radius_dp"
    private const val KEY_FONT_SCALE = "font_scale"
    private const val KEY_SHOW_SUB_BAR = "show_sub_bar"
    private const val KEY_SHOW_HEADER_RUN = "show_header_run"
    private const val KEY_HEADER_ORDER = "header_order"
    private const val KEY_ACTION_BAR_POS = "action_bar_pos"

    private const val KEY_AI_PROVIDER = "ai_provider"
    private const val KEY_AI_API_KEY = "ai_api_key"
    private const val KEY_AI_MODEL = "ai_model"
    private const val KEY_AI_ENDPOINT = "ai_endpoint"

    private const val KEY_AUTO_EVOLVE = "auto_evolve"
    private const val KEY_AUTO_TRAIN = "auto_train"
    private const val KEY_MAX_AGENTS = "max_agents"
    private const val KEY_PURE_TEXT_ONLY = "pure_text_only"
    private const val KEY_EXACT_COPY_MODE = "exact_copy_mode"

    private const val KEY_SOURCE_CHAT = "source_chat"
    private const val KEY_SOURCE_APP = "source_app"
    private const val KEY_SOURCE_SENDER = "source_sender"

    private const val KEY_TARGET_CHAT = "target_chat"
    private const val KEY_TARGET_PHONE = "target_phone"
    private const val KEY_TARGET_APP = "target_app"
    private const val KEY_TARGET_PREFIX = "target_prefix"

    private const val KEY_KEYWORDS_ENABLED = "keywords_enabled"
    private const val KEY_KEYWORDS_LINES = "keywords_lines"

    private const val KEY_SPEED_MS = "speed_ms"
    private const val KEY_RUNNING = "is_running"

    private const val KEY_SPAWNED_COUNT = "spawned_count"
    private const val KEY_TRAIN_CYCLES = "train_cycles"

    val pendingMessages = ConcurrentLinkedQueue<String>()
    val recentLogs = ConcurrentLinkedDeque<String>()
    val detectedChats = ConcurrentHashMap<String, DetectedChat>()
    val recentlySentTexts = ConcurrentLinkedDeque<Pair<String, Long>>()

    @Volatile var isNotificationListenerConnected: Boolean = false
    @Volatile var isAccessibilityConnected: Boolean = false

    @Volatile var forwardedCount: Int = 0
    @Volatile var skippedCount: Int = 0
    @Volatile var lastMessage: String = ""
    @Volatile var lastMessageTime: Long = 0L
    @Volatile var cachedTargetReply: CachedReplyAction? = null

    private val registryLock = Any()
    private val memoryLock = Any()
    private val rulesLock = Any()
    private val chatLock = Any()
    private val uiButtonsLock = Any()

    var onMessageQueued: (() -> Unit)? = null
    var onUiStateChanged: (() -> Unit)? = null
    var onBubbleStateChanged: (() -> Unit)? = null
    var onLayoutRebuildNeeded: (() -> Unit)? = null

    fun notifyStateChanged() {
        onUiStateChanged?.invoke()
        onBubbleStateChanged?.invoke()
    }

    fun triggerLayoutRebuild() {
        onLayoutRebuildNeeded?.invoke()
        onBubbleStateChanged?.invoke()
    }

    private val urlRegex = Regex(
        "(https?://\\S+|www\\.\\S+|wa\\.me/\\S+|t\\.me/\\S+|youtu\\.be/\\S+|bit\\.ly/\\S+|\\b[a-zA-Z0-9-]+\\.(com|in|org|net|co|io|me|ly|tv|xyz|info|biz|app|site|online|link|store|shop|gov|edu)(/\\S*|\\b))",
        RegexOption.IGNORE_CASE
    )

    private val fileExtRegex = Regex(
        "\\.(pdf|docx?|xlsx?|pptx?|zip|rar|7z|apk|jpe?g|png|webp|gif|bmp|mp4|mkv|avi|mov|mp3|wav|ogg|opus|m4a|csv|txt)\\b",
        RegexOption.IGNORE_CASE
    )

    private val mediaPrefixes = listOf(
        "📷", "🎥", "📄", "🎤", "🎵", "📍", "👤", "📊", "🎞", "🖼", "📎", "📞", "📹", "🗂", "📃",
        "photo", "image", "video", "gif", "sticker", "audio", "voice message",
        "document", "contact card", "contact:", "location", "live location",
        "poll:", "missed voice call", "missed video call", "incoming voice call",
        "incoming video call", "this message was deleted", "you deleted this message",
        "waiting for this message"
    )

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // UNIVERSAL BRANDING, LOGO, WALLPAPER & BUBBLE
    fun getAppDisplayName(context: Context): String =
        prefs(context).getString(KEY_APP_DISPLAY_NAME, "WhatsApp AI")?.ifBlank { "WhatsApp AI" } ?: "WhatsApp AI"

    fun setAppDisplayName(context: Context, name: String) {
        if (name.trim().isNotEmpty()) {
            prefs(context).edit().putString(KEY_APP_DISPLAY_NAME, name.trim()).apply()
        }
    }

    fun getLogoEmoji(context: Context): String = prefs(context).getString(KEY_LOGO_EMOJI, "✦") ?: "✦"
    fun setLogoEmoji(context: Context, emoji: String) {
        prefs(context).edit().putString(KEY_LOGO_EMOJI, emoji.trim().ifEmpty { "✦" }).apply()
    }

    fun getWallpaperDim(context: Context): Int = prefs(context).getInt(KEY_WALLPAPER_DIM, 65).coerceIn(0, 92)
    fun setWallpaperDim(context: Context, dimPercent: Int) {
        prefs(context).edit().putInt(KEY_WALLPAPER_DIM, dimPercent.coerceIn(0, 92)).apply()
    }

    fun getLauncherStyle(context: Context): String = prefs(context).getString(KEY_LAUNCHER_STYLE, "Default") ?: "Default"
    fun setLauncherStyle(context: Context, style: String) {
        prefs(context).edit().putString(KEY_LAUNCHER_STYLE, style).apply()
    }

    fun getBubbleCustomText(context: Context): String = prefs(context).getString(KEY_BUBBLE_TEXT, "") ?: ""
    fun setBubbleCustomText(context: Context, text: String) {
        prefs(context).edit().putString(KEY_BUBBLE_TEXT, text.trim()).apply()
    }

    fun getBubbleCustomColor(context: Context): String = prefs(context).getString(KEY_BUBBLE_COLOR, "") ?: ""
    fun setBubbleCustomColor(context: Context, colorInput: String) {
        val hex = if (colorInput.isBlank()) "" else resolveColorHex(colorInput, "")
        prefs(context).edit().putString(KEY_BUBBLE_COLOR, hex).apply()
    }

    fun getBubbleSizeDp(context: Context): Int = prefs(context).getInt(KEY_BUBBLE_SIZE_DP, 58).coerceIn(42, 86)
    fun setBubbleSizeDp(context: Context, dpVal: Int) {
        prefs(context).edit().putInt(KEY_BUBBLE_SIZE_DP, dpVal.coerceIn(42, 86)).apply()
    }

    // THEME, COLORS & SHAPES
    fun isDarkMode(context: Context): Boolean = prefs(context).getBoolean(KEY_DARK_MODE, true)
    fun setDarkMode(context: Context, dark: Boolean) {
        prefs(context).edit().putBoolean(KEY_DARK_MODE, dark).apply()
    }

    fun getAccentColorHex(context: Context): String =
        prefs(context).getString(KEY_ACCENT_COLOR, "#2563EB") ?: "#2563EB"

    fun setAccentColorHex(context: Context, colorOrName: String) {
        val resolved = resolveColorHex(colorOrName, "#2563EB")
        prefs(context).edit().putString(KEY_ACCENT_COLOR, resolved).apply()
    }

    fun getCustomBgColor(context: Context): String = prefs(context).getString(KEY_CUSTOM_BG_COLOR, "") ?: ""
    fun setCustomBgColor(context: Context, colorOrName: String) {
        val hex = if (colorOrName.isBlank() || colorOrName.equals("DEFAULT", true)) "" else resolveColorHex(colorOrName, "")
        prefs(context).edit().putString(KEY_CUSTOM_BG_COLOR, hex).apply()
    }

    fun getCustomBarColor(context: Context): String = prefs(context).getString(KEY_CUSTOM_BAR_COLOR, "") ?: ""
    fun setCustomBarColor(context: Context, colorOrName: String) {
        val hex = if (colorOrName.isBlank() || colorOrName.equals("DEFAULT", true)) "" else resolveColorHex(colorOrName, "")
        prefs(context).edit().putString(KEY_CUSTOM_BAR_COLOR, hex).apply()
    }

    fun getBubbleRadiusDp(context: Context): Int = prefs(context).getInt(KEY_BUBBLE_RADIUS_DP, 16).coerceIn(4, 28)
    fun setBubbleRadiusDp(context: Context, radiusDp: Int) {
        prefs(context).edit().putInt(KEY_BUBBLE_RADIUS_DP, radiusDp.coerceIn(4, 28)).apply()
    }

    fun resolveColorHex(input: String, fallback: String = "#2563EB"): String {
        val c = input.trim().lowercase()
        return when {
            c.startsWith("#") && (c.length == 7 || c.length == 9) -> {
                try { Color.parseColor(c); c } catch (_: Exception) { fallback }
            }
            c.contains("purple") || c.contains("violet") -> "#7C3AED"
            c.contains("green") || c.contains("emerald") -> "#16A34A"
            c.contains("red") || c.contains("crimson") -> "#DC2626"
            c.contains("orange") || c.contains("amber") -> "#EA580C"
            c.contains("teal") || c.contains("cyan") -> "#0D9488"
            c.contains("pink") || c.contains("rose") -> "#DB2777"
            c.contains("gold") || c.contains("yellow") -> "#D97706"
            c.contains("black") || c.contains("stealth") -> "#090A0F"
            c.contains("white") || c.contains("light") -> "#F4F6FA"
            c.contains("blue") -> "#2563EB"
            else -> fallback
        }
    }

    fun getFontScale(context: Context): Float = prefs(context).getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.35f)
    fun setFontScale(context: Context, scale: Float) {
        prefs(context).edit().putFloat(KEY_FONT_SCALE, scale.coerceIn(0.85f, 1.35f)).apply()
    }

    fun isShowSubBar(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_SUB_BAR, true)
    fun setShowSubBar(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_SUB_BAR, show).apply()
    }

    fun isShowHeaderRun(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_HEADER_RUN, true)
    fun setShowHeaderRun(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_HEADER_RUN, show).apply()
    }

    fun getHeaderOrder(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_HEADER_ORDER, "RUN,API,PERMS,PANEL") ?: "RUN,API,PERMS,PANEL"
        val items = raw.split(",").map { it.trim().uppercase() }.filter { it in listOf("RUN", "API", "PERMS", "PANEL") }
        return if (items.isEmpty()) listOf("RUN", "API", "PERMS", "PANEL") else items.distinct()
    }

    fun setHeaderOrder(context: Context, order: List<String>) {
        val valid = order.map { it.trim().uppercase() }
            .filter { it in listOf("RUN", "API", "PERMS", "PANEL") }
            .distinct()
            .toMutableList()
        for (def in listOf("RUN", "API", "PERMS", "PANEL")) {
            if (def !in valid) valid.add(def)
        }
        prefs(context).edit().putString(KEY_HEADER_ORDER, valid.joinToString(",")).apply()
    }

    fun getActionBarPosition(context: Context): String =
        prefs(context).getString(KEY_ACTION_BAR_POS, "BOTTOM") ?: "BOTTOM"

    fun setActionBarPosition(context: Context, pos: String) {
        val normalized = if (pos.trim().uppercase() == "TOP") "TOP" else "BOTTOM"
        prefs(context).edit().putString(KEY_ACTION_BAR_POS, normalized).apply()
    }

    fun resetAllVisualDesign(context: Context) {
        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_LOGO)
        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_WALLPAPER)
        ImageUtils.deleteLocalImage(context, ImageUtils.FILE_BUBBLE)
        prefs(context).edit()
            .putString(KEY_APP_DISPLAY_NAME, "WhatsApp AI")
            .putString(KEY_LOGO_EMOJI, "✦")
            .putInt(KEY_WALLPAPER_DIM, 65)
            .putString(KEY_BUBBLE_TEXT, "")
            .putString(KEY_BUBBLE_COLOR, "")
            .putInt(KEY_BUBBLE_SIZE_DP, 58)
            .putBoolean(KEY_DARK_MODE, true)
            .putString(KEY_ACCENT_COLOR, "#2563EB")
            .putString(KEY_CUSTOM_BG_COLOR, "")
            .putString(KEY_CUSTOM_BAR_COLOR, "")
            .putInt(KEY_BUBBLE_RADIUS_DP, 16)
            .putFloat(KEY_FONT_SCALE, 1.0f)
            .putBoolean(KEY_SHOW_SUB_BAR, true)
            .putBoolean(KEY_SHOW_HEADER_RUN, true)
            .putString(KEY_HEADER_ORDER, "RUN,API,PERMS,PANEL")
            .putString(KEY_ACTION_BAR_POS, "BOTTOM")
            .apply()
        removeCustomButton(context, "RESET")
    }

    private fun uiButtonsFile(context: Context): File = File(context.filesDir, "custom_ui_buttons.json")

    fun getCustomButtons(context: Context): List<CustomUiButton> {
        synchronized(uiButtonsLock) {
            val f = uiButtonsFile(context)
            if (!f.exists()) {
                val defaults = defaultActionButtons()
                saveCustomButtonsInternal(context, defaults)
                return defaults
            }
            return try {
                val arr = JSONArray(f.readText())
                val list = mutableListOf<CustomUiButton>()
                for (i in 0 until arr.length()) {
                    list.add(CustomUiButton.fromJson(arr.getJSONObject(i)))
                }
                list
            } catch (_: Exception) {
                val defaults = defaultActionButtons()
                saveCustomButtonsInternal(context, defaults)
                defaults
            }
        }
    }

    private fun saveCustomButtonsInternal(context: Context, list: List<CustomUiButton>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        uiButtonsFile(context).writeText(arr.toString())
    }

    fun addOrUpdateCustomButton(context: Context, label: String, prompt: String, colorInput: String, positionIndex: Int = -1) {
        val cleanLabel = label.trim()
        if (cleanLabel.isEmpty()) return
        val hex = if (colorInput.isBlank()) "" else resolveColorHex(colorInput, "")
        synchronized(uiButtonsLock) {
            val list = getCustomButtons(context).toMutableList()
            val existingIdx = list.indexOfFirst { it.label.equals(cleanLabel, ignoreCase = true) }
            val newBtn = CustomUiButton(
                id = if (existingIdx >= 0) list[existingIdx].id else "btn_${System.currentTimeMillis()}",
                label = cleanLabel,
                commandPrompt = prompt.ifBlank { cleanLabel },
                colorHex = hex
            )
            if (existingIdx >= 0) list.removeAt(existingIdx)
            if (positionIndex in 0..list.size) list.add(positionIndex, newBtn)
            else list.add(newBtn)
            saveCustomButtonsInternal(context, list.take(15))
        }
    }

    fun removeCustomButton(context: Context, query: String): Int {
        val q = query.trim()
        var removed = 0
        synchronized(uiButtonsLock) {
            if (q.equals("ALL", ignoreCase = true)) {
                removed = getCustomButtons(context).size
                saveCustomButtonsInternal(context, emptyList())
            } else if (q.equals("RESET", ignoreCase = true)) {
                val defs = defaultActionButtons()
                saveCustomButtonsInternal(context, defs)
                removed = defs.size
            } else {
                val old = getCustomButtons(context)
                val filtered = old.filterNot { it.label.contains(q, ignoreCase = true) }
                removed = old.size - filtered.size
                saveCustomButtonsInternal(context, filtered)
            }
        }
        return removed
    }

    fun reorderCustomButtons(context: Context, orderedNames: List<String>) {
        synchronized(uiButtonsLock) {
            val current = getCustomButtons(context).toMutableList()
            val result = mutableListOf<CustomUiButton>()
            for (name in orderedNames) {
                val match = current.firstOrNull { it.label.contains(name.trim(), ignoreCase = true) }
                if (match != null && match !in result) {
                    result.add(match)
                    current.remove(match)
                }
            }
            result.addAll(current)
            saveCustomButtonsInternal(context, result)
        }
    }

    private fun defaultActionButtons(): List<CustomUiButton> {
        return listOf(
            CustomUiButton("b1", "Change Logo", "App ka logo image change karo", "#7C3AED"),
            CustomUiButton("b2", "Wallpaper", "Background wallpaper image change karo", ""),
            CustomUiButton("b3", "Status & Rules", "Status aur active rules dikhao", ""),
            CustomUiButton("b4", "+ Naya Agent", "Ek naya specialized agent banao", ""),
            CustomUiButton("b5", "Self-Train Now", "Self-training chalao", "#0D9488")
        )
    }

    // AI BRAIN SETTINGS
    fun getAiProvider(context: Context): Int = prefs(context).getInt(KEY_AI_PROVIDER, 0)
    fun getAiApiKey(context: Context): String = prefs(context).getString(KEY_AI_API_KEY, "") ?: ""
    fun getAiModel(context: Context): String {
        val defaultModel = if (getAiProvider(context) == 0) "gemini-3.5-flash-lite" else "gpt-4o-mini"
        val saved = prefs(context).getString(KEY_AI_MODEL, defaultModel)?.trim() ?: defaultModel
        if (saved.isEmpty() || saved == "gemini-2.5-flash" || saved == "gemini-2.5-flash-lite") {
            return defaultModel
        }
        return saved
    }
    fun getAiEndpoint(context: Context): String {
        return prefs(context).getString(KEY_AI_ENDPOINT, "https://api.openai.com/v1/chat/completions")
            ?: "https://api.openai.com/v1/chat/completions"
    }
    fun hasAiKey(context: Context): Boolean = getAiApiKey(context).trim().length > 8

    fun saveAiSettings(context: Context, provider: Int, apiKey: String, model: String, endpoint: String) {
        prefs(context).edit()
            .putInt(KEY_AI_PROVIDER, provider)
            .putString(KEY_AI_API_KEY, apiKey.trim())
            .putString(KEY_AI_MODEL, model.trim())
            .putString(KEY_AI_ENDPOINT, endpoint.trim())
            .apply()
        notifyStateChanged()
    }

    // BEHAVIOR & EVOLUTION SETTINGS
    fun isExactCopyMode(context: Context): Boolean = prefs(context).getBoolean(KEY_EXACT_COPY_MODE, true)
    fun setExactCopyMode(context: Context, exact: Boolean) {
        prefs(context).edit().putBoolean(KEY_EXACT_COPY_MODE, exact).apply()
        notifyStateChanged()
    }

    fun isAutoEvolveEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_EVOLVE, true)
    fun setAutoEvolveEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_EVOLVE, enabled).apply()
        notifyStateChanged()
    }

    fun isAutoTrainEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_TRAIN, true)
    fun setAutoTrainEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_TRAIN, enabled).apply()
        notifyStateChanged()
    }

    fun getMaxAgents(context: Context): Int = prefs(context).getInt(KEY_MAX_AGENTS, 12).coerceIn(4, 25)
    fun setMaxAgents(context: Context, max: Int) {
        prefs(context).edit().putInt(KEY_MAX_AGENTS, max.coerceIn(4, 25)).apply()
    }

    fun isPureTextOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_PURE_TEXT_ONLY, true)
    fun setPureTextOnly(context: Context, pure: Boolean) {
        prefs(context).edit().putBoolean(KEY_PURE_TEXT_ONLY, pure).apply()
        notifyStateChanged()
    }

    fun getSpawnedCount(context: Context): Int = prefs(context).getInt(KEY_SPAWNED_COUNT, 0)
    fun incrementSpawnedCount(context: Context) {
        prefs(context).edit().putInt(KEY_SPAWNED_COUNT, getSpawnedCount(context) + 1).apply()
    }

    fun getTrainCycles(context: Context): Int = prefs(context).getInt(KEY_TRAIN_CYCLES, 0)
    fun incrementTrainCycles(context: Context) {
        prefs(context).edit().putInt(KEY_TRAIN_CYCLES, getTrainCycles(context) + 1).apply()
    }

    fun getSpeedMs(context: Context): Long = prefs(context).getLong(KEY_SPEED_MS, 450L)
    fun setSpeedMs(context: Context, ms: Long) {
        prefs(context).edit().putLong(KEY_SPEED_MS, ms.coerceIn(300L, 4000L)).apply()
    }

    // SOURCE / TARGET CONFIG
    fun getSourceChat(context: Context): String = prefs(context).getString(KEY_SOURCE_CHAT, "") ?: ""
    fun getSourceAppMode(context: Context): Int = prefs(context).getInt(KEY_SOURCE_APP, 0)
    fun getSourceSender(context: Context): String = prefs(context).getString(KEY_SOURCE_SENDER, "") ?: ""
    fun saveSourceConfig(context: Context, chatName: String, appMode: Int, senderFilter: String) {
        prefs(context).edit()
            .putString(KEY_SOURCE_CHAT, chatName.trim())
            .putInt(KEY_SOURCE_APP, appMode)
            .putString(KEY_SOURCE_SENDER, senderFilter.trim())
            .apply()
        notifyStateChanged()
    }

    fun getTargetChat(context: Context): String = prefs(context).getString(KEY_TARGET_CHAT, "") ?: ""
    fun getTargetPhone(context: Context): String = prefs(context).getString(KEY_TARGET_PHONE, "") ?: ""
    fun getTargetAppMode(context: Context): Int = prefs(context).getInt(KEY_TARGET_APP, 0)
    fun getTargetPrefix(context: Context): String = prefs(context).getString(KEY_TARGET_PREFIX, "") ?: ""
    fun saveTargetConfig(context: Context, chatName: String, phone: String, appMode: Int, prefix: String) {
        val cleanPhone = phone.filter { it.isDigit() }
        prefs(context).edit()
            .putString(KEY_TARGET_CHAT, chatName.trim())
            .putString(KEY_TARGET_PHONE, cleanPhone)
            .putInt(KEY_TARGET_APP, appMode)
            .putString(KEY_TARGET_PREFIX, prefix.trim())
            .apply()
        cachedTargetReply = null
        notifyStateChanged()
    }

    fun hasTargetConfigured(context: Context): Boolean {
        return getTargetChat(context).isNotEmpty() || getTargetPhone(context).length >= 10
    }

    fun getTargetPackage(context: Context): String =
        if (getTargetAppMode(context) == 1) "com.whatsapp.w4b" else "com.whatsapp"

    fun matchesSourcePackage(context: Context, pkg: String): Boolean {
        return when (getSourceAppMode(context)) {
            1 -> pkg == "com.whatsapp"
            2 -> pkg == "com.whatsapp.w4b"
            else -> pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"
        }
    }

    // OPTIONAL KEYWORDS
    fun isKeywordsEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KEYWORDS_ENABLED, false)
    fun setKeywordsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEYWORDS_ENABLED, enabled).apply()
        notifyStateChanged()
    }
    fun getKeywordsRaw(context: Context): String = prefs(context).getString(KEY_KEYWORDS_LINES, "") ?: ""
    fun getKeywordList(context: Context): List<String> {
        return getKeywordsRaw(context).lines().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    }
    fun saveKeywords(context: Context, enabled: Boolean, rawLines: String) {
        val cleaned = rawLines.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        prefs(context).edit()
            .putBoolean(KEY_KEYWORDS_ENABLED, enabled)
            .putString(KEY_KEYWORDS_LINES, cleaned)
            .apply()
        notifyStateChanged()
    }

    // RUNNING STATE
    fun isRunning(context: Context): Boolean = prefs(context).getBoolean(KEY_RUNNING, false)
    fun setRunning(context: Context, running: Boolean) {
        prefs(context).edit().putBoolean(KEY_RUNNING, running).apply()
        addLog(if (running) "AI Swarm STARTED" else "AI Swarm STOPPED")
        notifyStateChanged()
    }

    // USER DO'S & DON'TS RULES
    private fun rulesFile(context: Context): File = File(context.filesDir, "user_custom_rules.json")

    fun getCustomRules(context: Context): List<String> {
        synchronized(rulesLock) {
            val f = rulesFile(context)
            if (!f.exists()) return emptyList()
            return try {
                val arr = JSONArray(f.readText())
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val r = arr.optString(i).trim()
                    if (r.isNotEmpty()) list.add(r)
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun addCustomRule(context: Context, rule: String) {
        val clean = rule.trim()
        if (clean.isEmpty()) return
        synchronized(rulesLock) {
            val list = getCustomRules(context).toMutableList()
            if (list.none { it.equals(clean, ignoreCase = true) }) {
                list.add(0, clean)
            }
            val arr = JSONArray()
            list.take(40).forEach { arr.put(it) }
            rulesFile(context).writeText(arr.toString())
        }
        addLog("Rule Added: ${clean.take(36)}")
        notifyStateChanged()
    }

    fun removeCustomRule(context: Context, query: String): Int {
        val q = query.trim()
        var removedCount = 0
        synchronized(rulesLock) {
            if (q.equals("ALL", ignoreCase = true)) {
                removedCount = getCustomRules(context).size
                rulesFile(context).writeText("[]")
            } else {
                val old = getCustomRules(context)
                val filtered = old.filterNot { it.contains(q, ignoreCase = true) }
                removedCount = old.size - filtered.size
                val arr = JSONArray()
                filtered.forEach { arr.put(it) }
                rulesFile(context).writeText(arr.toString())
            }
        }
        if (removedCount > 0) addLog("Removed $removedCount rule(s)")
        notifyStateChanged()
        return removedCount
    }

    // DYNAMIC AGENT REGISTRY
    private fun agentsFile(context: Context): File = File(context.filesDir, "agents_registry.json")

    fun getAgents(context: Context): List<AgentSpec> {
        synchronized(registryLock) {
            val file = agentsFile(context)
            if (!file.exists()) {
                val defaults = createStarterAgents()
                saveAgentsInternal(context, defaults)
                return defaults
            }
            return try {
                val arr = JSONArray(file.readText())
                val list = mutableListOf<AgentSpec>()
                for (i in 0 until arr.length()) {
                    list.add(AgentSpec.fromJson(arr.getJSONObject(i)))
                }
                if (list.isEmpty()) {
                    val defaults = createStarterAgents()
                    saveAgentsInternal(context, defaults)
                    defaults
                } else {
                    list
                }
            } catch (_: Exception) {
                val defaults = createStarterAgents()
                saveAgentsInternal(context, defaults)
                defaults
            }
        }
    }

    private fun saveAgentsInternal(context: Context, list: List<AgentSpec>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        agentsFile(context).writeText(arr.toString())
    }

    fun upsertAgent(context: Context, agent: AgentSpec) {
        synchronized(registryLock) {
            val list = getAgents(context).toMutableList()
            val idx = list.indexOfFirst { it.id == agent.id }
            if (idx >= 0) {
                list[idx] = agent
            } else {
                val maxAgents = getMaxAgents(context)
                while (list.size >= maxAgents) {
                    val removable = list.filter { it.createdBy != "SYSTEM" }
                        .minByOrNull { it.healthScore() }
                    if (removable != null) {
                        list.remove(removable)
                    } else {
                        break
                    }
                }
                list.add(0, agent)
            }
            saveAgentsInternal(context, list)
        }
        notifyStateChanged()
    }

    fun deleteAgentByQuery(context: Context, nameOrId: String): String? {
        val q = nameOrId.trim()
        if (q.isEmpty()) return null
        var deletedName: String? = null
        synchronized(registryLock) {
            val list = getAgents(context).toMutableList()
            val target = list.firstOrNull {
                it.id.equals(q, ignoreCase = true) ||
                it.name.equals(q, ignoreCase = true) ||
                it.name.contains(q, ignoreCase = true)
            }
            if (target != null) {
                list.remove(target)
                deletedName = target.name
                saveAgentsInternal(context, list)
            }
        }
        if (deletedName != null) {
            addLog("Deleted Agent: $deletedName")
            notifyStateChanged()
        }
        return deletedName
    }

    fun toggleAgentByQuery(context: Context, nameOrId: String, enabled: Boolean): String? {
        val q = nameOrId.trim()
        if (q.isEmpty()) return null
        var matchedName: String? = null
        synchronized(registryLock) {
            val list = getAgents(context).toMutableList()
            val idx = list.indexOfFirst {
                it.id.equals(q, ignoreCase = true) ||
                it.name.equals(q, ignoreCase = true) ||
                it.name.contains(q, ignoreCase = true)
            }
            if (idx >= 0) {
                list[idx] = list[idx].copy(enabled = enabled)
                matchedName = list[idx].name
                saveAgentsInternal(context, list)
            }
        }
        if (matchedName != null) notifyStateChanged()
        return matchedName
    }

    fun recordAgentOutcome(context: Context, agentId: String, success: Boolean): AgentSpec? {
        var updated: AgentSpec? = null
        synchronized(registryLock) {
            val list = getAgents(context).toMutableList()
            val idx = list.indexOfFirst { it.id == agentId }
            if (idx >= 0) {
                val a = list[idx]
                updated = if (success) a.copy(successCount = a.successCount + 1)
                else a.copy(failCount = a.failCount + 1)
                list[idx] = updated!!
                saveAgentsInternal(context, list)
            }
        }
        notifyStateChanged()
        return updated
    }

    private fun createStarterAgents(): List<AgentSpec> {
        return listOf(
            AgentSpec(
                id = "agent_signal_analyst",
                name = "Signal & Data Extractor",
                role = "Real-time Structured Reader",
                specialty = "Reads trading calls, prices, numbers, targets, alerts, or structured updates.",
                triggerHint = "buy, sell, target, sl, price, entry, exit, update, alert, order, nifty, banknifty",
                systemPrompt = "Analyze actionable real-time updates. Obey all user Do's and Don'ts rules strictly. Ignore casual greetings like hi/hello.",
                actionMode = "EXTRACT_DATA",
                version = 1,
                createdBy = "SYSTEM"
            ),
            AgentSpec(
                id = "agent_smart_forwarder",
                name = "Smart Context Agent",
                role = "General Understanding & Relay",
                specialty = "Understands general meaningful messages and applies user Do's and Don'ts rules.",
                triggerHint = "",
                systemPrompt = "Understand the incoming WhatsApp chat message. Check if it obeys all user Do's and Don'ts rules. Set should_act=false if it violates any Don't rule or is empty spam.",
                actionMode = "UNDERSTAND_AND_FORWARD",
                version = 1,
                createdBy = "SYSTEM"
            ),
            AgentSpec(
                id = "agent_summarizer",
                name = "Long Message Summarizer",
                role = "Fast Condenser",
                specialty = "Handles long paragraphs (>180 chars) cleanly.",
                triggerHint = "summary, report, details, notice, announcement",
                systemPrompt = "Process long real-time messages cleanly while respecting all active user rules.",
                actionMode = "SUMMARIZE_AND_FORWARD",
                version = 1,
                createdBy = "SYSTEM"
            )
        )
    }

    // CONVERSATIONAL AI CHAT HISTORY
    private fun chatFile(context: Context): File = File(context.filesDir, "ai_commander_chat.json")

    fun getChatHistory(context: Context): List<ChatTurn> {
        synchronized(chatLock) {
            val f = chatFile(context)
            if (!f.exists()) return emptyList()
            return try {
                val arr = JSONArray(f.readText())
                val list = mutableListOf<ChatTurn>()
                for (i in 0 until arr.length()) {
                    list.add(ChatTurn.fromJson(arr.getJSONObject(i)))
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun appendChatTurn(context: Context, turn: ChatTurn) {
        synchronized(chatLock) {
            val list = getChatHistory(context).toMutableList()
            list.add(turn)
            val trimmed = list.takeLast(60)
            val arr = JSONArray()
            trimmed.forEach { arr.put(it.toJson()) }
            chatFile(context).writeText(arr.toString())
        }
        notifyStateChanged()
    }

    fun clearChatHistory(context: Context) {
        synchronized(chatLock) {
            chatFile(context).writeText("[]")
        }
        notifyStateChanged()
    }

    // SELF-TRAINING MEMORY & PLAYBOOK
    private fun memoryFile(context: Context): File = File(context.filesDir, "training_memory.json")
    private fun playbookFile(context: Context): File = File(context.filesDir, "learned_playbook.txt")

    fun getMemoryRecords(context: Context): List<MemoryRecord> {
        synchronized(memoryLock) {
            val f = memoryFile(context)
            if (!f.exists()) return emptyList()
            return try {
                val arr = JSONArray(f.readText())
                val list = mutableListOf<MemoryRecord>()
                for (i in 0 until arr.length()) {
                    list.add(MemoryRecord.fromJson(arr.getJSONObject(i)))
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun appendMemoryRecord(context: Context, record: MemoryRecord) {
        synchronized(memoryLock) {
            val list = getMemoryRecords(context).toMutableList()
            list.add(0, record)
            val arr = JSONArray()
            list.take(150).forEach { arr.put(it.toJson()) }
            memoryFile(context).writeText(arr.toString())
        }
        notifyStateChanged()
    }

    fun updateMemoryFeedback(context: Context, recordId: String, feedback: String) {
        synchronized(memoryLock) {
            val list = getMemoryRecords(context).map {
                if (it.id == recordId) it.copy(feedback = feedback) else it
            }
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            memoryFile(context).writeText(arr.toString())
        }
        notifyStateChanged()
    }

    fun getLearnedPlaybook(context: Context): String {
        synchronized(memoryLock) {
            val f = playbookFile(context)
            return if (f.exists()) f.readText().trim() else ""
        }
    }

    fun saveLearnedPlaybook(context: Context, playbook: String) {
        synchronized(memoryLock) {
            playbookFile(context).writeText(playbook.trim())
        }
        incrementTrainCycles(context)
        notifyStateChanged()
    }

    // HELPERS & LOGS
    fun recordDetectedChat(pkg: String, chatTitle: String, lastText: String) {
        if (chatTitle.isBlank()) return
        val key = "$pkg|$chatTitle"
        detectedChats[key] = DetectedChat(chatTitle, pkg, lastText.take(40), System.currentTimeMillis())
        notifyStateChanged()
    }

    fun getDetectedChatsList(): List<DetectedChat> = detectedChats.values.sortedByDescending { it.seenAt }

    fun markSentByBot(text: String) {
        val now = System.currentTimeMillis()
        recentlySentTexts.addFirst(Pair(text.trim(), now))
        while (recentlySentTexts.size > 25) recentlySentTexts.pollLast()
    }

    fun wasRecentlySentByBot(text: String): Boolean {
        val now = System.currentTimeMillis()
        val clean = text.trim()
        return recentlySentTexts.any { (sent, ts) ->
            (now - ts) < 60_000L && (sent == clean || sent.endsWith(clean))
        }
    }

    fun addLog(entry: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        recentLogs.addFirst("[$time] $entry")
        while (recentLogs.size > 20) recentLogs.pollLast()
        notifyStateChanged()
    }

    fun normalizeForMatch(value: String): String {
        return value.lowercase().replace(Regex("[^a-z0-9\\u0900-\\u097F]+"), " ").trim()
    }

    fun chatNamesMatch(actualTitle: String, configuredName: String): Boolean {
        if (configuredName.isBlank()) return false
        if (actualTitle.contains(configuredName, ignoreCase = true)) return true
        val normActual = normalizeForMatch(actualTitle)
        val normCfg = normalizeForMatch(configuredName)
        if (normActual.isNotEmpty() && normCfg.isNotEmpty() && normActual.contains(normCfg)) return true
        val digitsActual = actualTitle.filter { it.isDigit() }
        val digitsCfg = configuredName.filter { it.isDigit() }
        if (digitsCfg.length >= 10 && digitsActual.endsWith(digitsCfg.takeLast(10))) return true
        return false
    }

    fun isPureChatText(text: String, hasMediaAttachment: Boolean): Boolean {
        if (hasMediaAttachment) return false
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()

        if (lower.contains("new messages") ||
            lower.contains("checking for new messages") ||
            lower.contains("messages from") ||
            lower.contains("whatsapp web is currently active") ||
            lower.contains("backing up messages")
        ) return false

        for (prefix in mediaPrefixes) {
            if (prefix.length <= 2) {
                if (lower.startsWith(prefix)) return false
            } else {
                if (lower == prefix || lower.startsWith("$prefix ") || lower.startsWith("$prefix:")) return false
            }
        }
        if (lower.endsWith(" pages") && lower.contains("pdf")) return false
        if (fileExtRegex.containsMatchIn(trimmed)) return false
        if (urlRegex.containsMatchIn(trimmed)) return false
        return true
    }

    fun queueOutputForDelivery(text: String) {
        pendingMessages.add(text)
        onMessageQueued?.invoke()
    }
}
