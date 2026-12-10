package com.bot.whatsapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiBrainClient {

    fun testConnection(context: Context): Pair<Boolean, String> {
        if (!BotConfig.hasAiKey(context)) {
            return Pair(false, "API Key blank hai — upar 'API' par tap karke apni Gemini key dalein.")
        }
        return try {
            val reply = callLlm(
                context = context,
                systemPrompt = "Reply with strictly one short line: CONNECTED_OK",
                userPrompt = "Ping test"
            )
            if (reply != null) {
                Pair(true, "AI Connected! (${BotConfig.getAiModel(context)}): ${reply.take(60)}")
            } else {
                Pair(false, "AI se empty response mila. API key ya model name check karein.")
            }
        } catch (e: Exception) {
            Pair(false, "Connection Error: ${e.message}")
        }
    }

    fun runCommanderChat(
        context: Context,
        userPrompt: String,
        recentChatTurns: List<ChatTurn>
    ): Pair<String, JSONArray> {
        val agents = BotConfig.getAgents(context)
        val rules = BotConfig.getCustomRules(context)
        val keywords = BotConfig.getKeywordList(context)
        val playbook = BotConfig.getLearnedPlaybook(context)
        val uiButtons = BotConfig.getCustomButtons(context)

        val stateSnapshot = buildString {
            append("CURRENT UNIVERSAL APP & DESIGN STATE:\n")
            append("- App Header Title: '${BotConfig.getAppDisplayName(context)}', Logo Emoji: '${BotConfig.getLogoEmoji(context)}', Custom Logo Photo Set: ${ImageUtils.hasLocalImage(context, ImageUtils.FILE_LOGO)}\n")
            append("- Home Screen Launcher Icon Style: '${BotConfig.getLauncherStyle(context)}' (Available: Default, Stealth, Emerald, Gold, Purple, Minimal)\n")
            append("- Chat Wallpaper Image Set: ${ImageUtils.hasLocalImage(context, ImageUtils.FILE_WALLPAPER)}, Dim Overlay: ${BotConfig.getWallpaperDim(context)}%\n")
            append("- Floating Bubble: CustomText='${BotConfig.getBubbleCustomText(context)}', Color='${BotConfig.getBubbleCustomColor(context)}', Size=${BotConfig.getBubbleSizeDp(context)}dp, CustomPhotoSet=${ImageUtils.hasLocalImage(context, ImageUtils.FILE_BUBBLE)}\n")
            append("- UI Theme: ${if (BotConfig.isDarkMode(context)) "Black Dark" else "Light White"}, Accent: ${BotConfig.getAccentColorHex(context)}, BubbleRadius: ${BotConfig.getBubbleRadiusDp(context)}dp, FontScale: ${BotConfig.getFontScale(context)}\n")
            append("- UI Layout: ActionBarPosition=${BotConfig.getActionBarPosition(context)}, ShowSubBar=${BotConfig.isShowSubBar(context)}, ShowHeaderRun=${BotConfig.isShowHeaderRun(context)}, HeaderOrder=${BotConfig.getHeaderOrder(context).joinToString(" -> ")}\n")
            append("- Custom Shortcut Buttons (${uiButtons.size}): ${uiButtons.joinToString(", ") { it.label }}\n")
            append("- Bot Running: ${BotConfig.isRunning(context)} | Exact Copy Mode: ${BotConfig.isExactCopyMode(context)} | Pure Text Only: ${BotConfig.isPureTextOnly(context)}\n")
            append("- Source Chat: '${BotConfig.getSourceChat(context)}' | Target Chat: '${BotConfig.getTargetChat(context)}' | Target Phone: '${BotConfig.getTargetPhone(context)}'\n")
            append("- Keywords (${keywords.size}): ${keywords.joinToString(", ")}\n")
            append("- Active Do's & Don'ts Rules (${rules.size}):\n")
            if (rules.isEmpty()) append("  (None yet)\n")
            else rules.forEachIndexed { idx, r -> append("  ${idx + 1}. $r\n") }

            append("- Active Agents (${agents.size}):\n")
            agents.forEach { a ->
                append("  * ${a.name} [enabled=${a.enabled}, by=${a.createdBy}]: ${a.specialty}\n")
            }
            if (playbook.isNotEmpty()) {
                append("- Self-Trained Playbook:\n$playbook\n")
            }
        }

        val historyText = recentChatTurns.takeLast(8).joinToString("\n") { turn ->
            val who = if (turn.isUser) "User" else "AI Commander"
            "$who: ${turn.text}"
        }

        val sysPrompt = """
You are the UNIVERSAL AI COMMANDER & LIVE APP ARCHITECT inside the user's Android app.
Reply warmly in the user's exact language/style (Hinglish, Hindi, or English).
Through natural chat commands, the user can change ANYTHING in this app:
- Upload/pick a custom Logo image, Chat Background Wallpaper image, or Floating Bubble image from their phone gallery (using PICK_IMAGE action)!
- Change the Home Screen App Launcher Icon style (Default, Stealth, Emerald, Gold, Purple, Minimal), App Title, Logo Emoji, Floating Bubble text/size/color, Theme colors, Chat bubble shape, Font size, Button positions, and Custom Buttons!
- Add/remove Do's & Don'ts rules, create/delete AI agents, configure Source/Target WhatsApp chats, toggle Exact Copy mode, or run Self-Training.

$stateSnapshot

Recent Chat History:
$historyText

Respond ONLY with valid JSON (no markdown fences) in this exact schema:
{
  "reply": "Clear, direct reply confirming the update in the user's language",
  "actions": [
    // Include 0 or more actions from below:
    // 1. Open Phone Gallery to pick an image: {"type": "PICK_IMAGE", "target": "LOGO or WALLPAPER or BUBBLE"}
    // 2. Update App Brand Name / Emoji / Remove Logo: {"type": "SET_BRAND", "app_name": "New Name", "logo_emoji": "🚀", "clear_logo_image": false}
    // 3. Configure or Remove Wallpaper: {"type": "SET_WALLPAPER", "dim_percent": 65, "clear_wallpaper": false}
    // 4. Switch Home Screen Launcher Icon: {"type": "SET_LAUNCHER_ICON", "style": "Default or Stealth or Emerald or Gold or Purple or Minimal"}
    // 5. Customize Floating Bubble: {"type": "SET_BUBBLE", "text": "BOT", "color": "purple/green/black/blue or empty", "size_dp": 58, "clear_bubble_image": false}
    // 6. Theme, Colors & Bubble Shape: {"type": "SET_THEME", "dark_mode": true, "accent_color": "#2563EB", "bg_color": "", "bar_color": "", "bubble_radius_dp": 16}
    // 7. Arrange Layout & Header: {"type": "SET_LAYOUT", "action_bar_position": "TOP or BOTTOM", "show_sub_bar": true, "show_header_run": true, "header_order": ["RUN", "API", "PERMS", "PANEL"], "font_scale": 1.0}
    // 8. Add/Update Shortcut Button: {"type": "ADD_BUTTON", "label": "Label", "prompt": "Command", "color": "purple/green/blue or empty", "position": -1}
    // 9. Remove/Reset Buttons: {"type": "REMOVE_BUTTON", "label_query": "Button name or ALL or RESET"}
    // 10. Reorder Buttons: {"type": "REORDER_BUTTONS", "order": ["First", "Second"]}
    // 11. Reset All Visual Design: {"type": "RESET_ALL_DESIGN"}
    // 12. Add Do/Don't Rule: {"type": "ADD_RULE", "rule_text": "rule"}
    // 13. Remove Rule: {"type": "REMOVE_RULE", "rule_query": "keyword or ALL"}
    // 14. Create Agent: {"type": "CREATE_AGENT", "name": "Name", "role": "Role", "specialty": "Specialty", "trigger_hint": "keywords", "system_prompt": "Instructions", "action_mode": "UNDERSTAND_AND_FORWARD"}
    // 15. Delete Agent: {"type": "DELETE_AGENT", "agent_name": "name"}
    // 16. Toggle Agent: {"type": "TOGGLE_AGENT", "agent_name": "name", "enabled": true}
    // 17. Set Source Chat: {"type": "SET_SOURCE", "chat_name": "Name", "app_mode": 0, "sender": ""}
    // 18. Set Target Chat/Phone: {"type": "SET_TARGET", "chat_name": "Name", "phone": "91...", "app_mode": 0, "prefix": ""}
    // 19. Set Keywords: {"type": "SET_KEYWORDS", "enabled": true, "keywords": ["k1", "k2"]}
    // 20. Exact Copy Mode: {"type": "SET_EXACT_COPY", "exact_copy": true}
    // 21. Pure Text Only: {"type": "SET_PURE_TEXT", "pure_text_only": true}
    // 22. Start/Stop Bot: {"type": "SET_BOT_RUNNING", "running": true}
    // 23. Self-Train Now: {"type": "RUN_SELF_TRAIN"}
    // 24. Test Paste Now: {"type": "TEST_PASTE"}
  ]
}
""".trimIndent()

        val raw = callLlm(context, sysPrompt, userPrompt)
            ?: return Pair("AI se response nahi mila. Internet ya API key check karein.", JSONArray())

        val json = extractJsonObject(raw)
        if (json == null) {
            return Pair(raw.trim(), JSONArray())
        }
        val reply = json.optString("reply", "Update complete!").trim()
        val actions = json.optJSONArray("actions") ?: JSONArray()
        return Pair(reply, actions)
    }

    fun runAgentInference(
        context: Context,
        agent: AgentSpec,
        customRules: List<String>,
        playbook: String,
        recentMemories: List<MemoryRecord>,
        chatTitle: String,
        rawMessage: String
    ): AgentDecision {
        val rulesBlock = buildString {
            if (customRules.isNotEmpty()) {
                append("MANDATORY USER DO'S & DON'TS RULES (MUST OBEY):\n")
                customRules.forEachIndexed { idx, r -> append("${idx + 1}. $r\n") }
                append("\n")
            }
            if (playbook.isNotEmpty()) {
                append("SELF-LEARNED PLAYBOOK:\n")
                append(playbook.take(1200))
                append("\n\n")
            }
            val useful = recentMemories.take(5)
            if (useful.isNotEmpty()) {
                append("RECENT EXPERIENCES & FEEDBACK:\n")
                for (m in useful) {
                    append("- Input: \"${m.rawMessage.take(70)}\" -> Outcome=${m.outcome} | Feedback=${m.feedback}\n")
                }
            }
        }

        val exactMode = BotConfig.isExactCopyMode(context)
        val outputInstruction = if (exactMode) {
            "IMPORTANT: Exact-Copy Mode is ON. If should_act is true, set output_text to the EXACT original message word-for-word without rewriting."
        } else {
            "Produce a clean, understandable output_text following the agent's specialty and all user rules."
        }

        val sysPrompt = buildString {
            append("You are an autonomous micro-agent inside a real-time Android WhatsApp AI system.\n")
            append("Agent Name: ${agent.name}\n")
            append("Role: ${agent.role}\n")
            append("Specialty: ${agent.specialty}\n")
            append("Instructions: ${agent.systemPrompt}\n")
            append("$outputInstruction\n\n")
            append(rulesBlock)
            append("\nRespond ONLY with valid JSON (no markdown fences):\n")
            append("{\n")
            append("  \"should_act\": true or false,\n")
            append("  \"understood_intent\": \"short 5-10 word summary of what message means\",\n")
            append("  \"output_text\": \"final message text\",\n")
            append("  \"confidence\": 0.0 to 1.0,\n")
            append("  \"needs_new_agent\": true or false,\n")
            append("  \"suggested_specialty\": \"specialty needed if needs_new_agent is true\",\n")
            append("  \"reason\": \"short explanation\"\n")
            append("}")
        }

        val userPrompt = "Incoming Chat: $chatTitle\nReal-time Message: $rawMessage"

        return try {
            val raw = callLlm(context, sysPrompt, userPrompt)
                ?: return AgentDecision(false, false, "No AI reply", "", 0.0, false, "", "Empty LLM output")
            val json = extractJsonObject(raw)
                ?: return AgentDecision(false, false, "Parse error", raw.trim(), 0.4, false, "", "Non-JSON response")

            AgentDecision(
                ok = true,
                shouldAct = json.optBoolean("should_act", true),
                understoodIntent = json.optString("understood_intent", "Processed message"),
                outputText = json.optString("output_text", rawMessage).trim(),
                confidence = json.optDouble("confidence", 0.85),
                needsNewAgent = json.optBoolean("needs_new_agent", false),
                suggestedSpecialty = json.optString("suggested_specialty", ""),
                reason = json.optString("reason", "")
            )
        } catch (e: Exception) {
            AgentDecision(false, false, "API Error", "", 0.0, false, "", e.message ?: "Error")
        }
    }

    fun runDeveloperAgent(
        context: Context,
        triggerReason: String,
        failedAgent: AgentSpec?,
        sampleMessage: String,
        existingAgents: List<AgentSpec>,
        playbook: String
    ): AgentSpec? {
        val existingSummary = existingAgents.joinToString("\n") {
            "- ${it.name} (v${it.version}, Health=${it.healthScore()}%, Specialty=${it.specialty})"
        }

        val sysPrompt = """
You are the DEVELOPER AGENT (Meta-Architect) inside an Android Multi-Agent AI system.
Design a brand-new specialized Agent Blueprint as STRICT JSON ONLY (no markdown):
{
  "name": "Short clear agent name (2-4 words)",
  "role": "Short role title",
  "specialty": "1-sentence description of what real-time messages this agent excels at",
  "trigger_hint": "comma-separated lowercase keywords/patterns",
  "system_prompt": "Clear instructions for understanding and filtering messages",
  "action_mode": "UNDERSTAND_AND_FORWARD"
}

Existing Agents:
$existingSummary

Playbook:
${playbook.take(600)}
""".trimIndent()

        val userPrompt = buildString {
            append("Trigger Reason: $triggerReason\n")
            if (failedAgent != null) append("Weak Agent: ${failedAgent.name}\n")
            if (sampleMessage.isNotBlank()) append("Requirement / Sample Data: $sampleMessage\n")
        }

        return try {
            val raw = callLlm(context, sysPrompt, userPrompt) ?: return null
            val json = extractJsonObject(raw) ?: return null
            val name = json.optString("name", "").trim()
            if (name.isEmpty()) return null

            val nextVer = (failedAgent?.version ?: 0) + 1
            AgentSpec(
                id = "dev_agent_${System.currentTimeMillis()}",
                name = name,
                role = json.optString("role", "AI Specialist"),
                specialty = json.optString("specialty", "Auto-created specialist agent"),
                triggerHint = json.optString("trigger_hint", ""),
                systemPrompt = json.optString("system_prompt", "Understand the message and follow all rules."),
                actionMode = json.optString("action_mode", "UNDERSTAND_AND_FORWARD"),
                version = nextVer,
                createdBy = "DEVELOPER_AGENT"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun runSelfTrainingCycle(
        context: Context,
        currentPlaybook: String,
        memories: List<MemoryRecord>
    ): String? {
        if (memories.isEmpty()) return null
        val dataBlock = memories.take(25).joinToString("\n") { m ->
            "- Chat[${m.chatTitle}] Raw=\"${m.rawMessage.take(80)}\" | Intent=\"${m.understoodIntent}\" | Outcome=${m.outcome} | Feedback=${m.feedback}"
        }
        val sysPrompt = """
You are the SELF-TRAINING AGENT inside a real-time WhatsApp AI system.
Analyze recent real-time messages, agent outcomes, and user feedback (GOOD/BAD).
Produce a compact LEARNED PLAYBOOK (max 6 bullet points) summarizing what patterns to accept, what noise to skip, and user preferences.
Return ONLY the clean bullet-point playbook text.
""".trimIndent()

        val userPrompt = "Previous Playbook:\n${currentPlaybook.ifEmpty { "(None)" }}\n\nRecent Data:\n$dataBlock"
        return try {
            callLlm(context, sysPrompt, userPrompt)?.trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun callLlm(context: Context, systemPrompt: String, userPrompt: String): String? {
        val provider = BotConfig.getAiProvider(context)
        val apiKey = BotConfig.getAiApiKey(context).trim()
        val model = BotConfig.getAiModel(context).trim()
        if (apiKey.isEmpty()) return null

        return if (provider == 0) {
            callGeminiRest(apiKey, model, systemPrompt, userPrompt)
        } else {
            callOpenAiCompatibleRest(BotConfig.getAiEndpoint(context), apiKey, model, systemPrompt, userPrompt)
        }
    }

    private fun callGeminiRest(apiKey: String, model: String, systemPrompt: String, userPrompt: String): String? {
        val urlStr = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.25)
                put("maxOutputTokens", 1100)
            })
        }

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()

        if (code !in 200..299) {
            throw RuntimeException("HTTP $code: ${body.take(180)}")
        }

        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        if (parts.length() == 0) return null
        return parts.getJSONObject(0).optString("text", "").trim()
    }

    private fun callOpenAiCompatibleRest(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String
    ): String? {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userPrompt))

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.25)
        }

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()

        if (code !in 200..299) {
            throw RuntimeException("HTTP $code: ${body.take(180)}")
        }

        val root = JSONObject(body)
        val choices = root.optJSONArray("choices") ?: return null
        if (choices.length() == 0) return null
        return choices.getJSONObject(0).optJSONObject("message")?.optString("content", "")?.trim()
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            JSONObject(cleaned.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }
}
