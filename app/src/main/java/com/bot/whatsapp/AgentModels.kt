package com.bot.whatsapp

import android.app.PendingIntent
import android.app.RemoteInput
import org.json.JSONArray
import org.json.JSONObject

data class CachedReplyAction(
    val chatName: String,
    val pkg: String,
    val pendingIntent: PendingIntent,
    val remoteInput: RemoteInput,
    val cachedAt: Long
)

data class DetectedChat(
    val chatTitle: String,
    val pkg: String,
    val lastText: String,
    val seenAt: Long
) {
    fun appLabel(): String = if (pkg == "com.whatsapp.w4b") "WA Business" else "Normal WA"
}

data class CustomUiButton(
    val id: String,
    val label: String,
    val commandPrompt: String,
    val colorHex: String = ""
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("label", label)
            put("commandPrompt", commandPrompt)
            put("colorHex", colorHex)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): CustomUiButton {
            return CustomUiButton(
                id = obj.optString("id", "btn_${System.currentTimeMillis()}"),
                label = obj.optString("label", "Action"),
                commandPrompt = obj.optString("commandPrompt", ""),
                colorHex = obj.optString("colorHex", "")
            )
        }
    }
}

data class AgentSpec(
    val id: String,
    val name: String,
    val role: String,
    val specialty: String,
    val triggerHint: String,
    val systemPrompt: String,
    val actionMode: String,
    val version: Int = 1,
    val createdBy: String = "SYSTEM",
    val successCount: Int = 0,
    val failCount: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun healthScore(): Int {
        val total = successCount + failCount
        if (total == 0) return 100
        return (successCount * 100) / total
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("name", name)
            put("role", role)
            put("specialty", specialty)
            put("triggerHint", triggerHint)
            put("systemPrompt", systemPrompt)
            put("actionMode", actionMode)
            put("version", version)
            put("createdBy", createdBy)
            put("successCount", successCount)
            put("failCount", failCount)
            put("enabled", enabled)
            put("createdAt", createdAt)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): AgentSpec {
            return AgentSpec(
                id = obj.optString("id", "agent_${System.currentTimeMillis()}"),
                name = obj.optString("name", "Worker Agent"),
                role = obj.optString("role", "Message Processor"),
                specialty = obj.optString("specialty", "General chat understanding"),
                triggerHint = obj.optString("triggerHint", ""),
                systemPrompt = obj.optString("systemPrompt", "Understand the message and follow all active rules."),
                actionMode = obj.optString("actionMode", "UNDERSTAND_AND_FORWARD"),
                version = obj.optInt("version", 1),
                createdBy = obj.optString("createdBy", "SYSTEM"),
                successCount = obj.optInt("successCount", 0),
                failCount = obj.optInt("failCount", 0),
                enabled = obj.optBoolean("enabled", true),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

data class MemoryRecord(
    val id: String,
    val timestamp: Long,
    val sourceApp: String,
    val chatTitle: String,
    val rawMessage: String,
    val understoodIntent: String,
    val handledByAgent: String,
    val outputProduced: String,
    val outcome: String,
    val feedback: String = "NONE"
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("timestamp", timestamp)
            put("sourceApp", sourceApp)
            put("chatTitle", chatTitle)
            put("rawMessage", rawMessage)
            put("understoodIntent", understoodIntent)
            put("handledByAgent", handledByAgent)
            put("outputProduced", outputProduced)
            put("outcome", outcome)
            put("feedback", feedback)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): MemoryRecord {
            return MemoryRecord(
                id = obj.optString("id", "mem_${System.currentTimeMillis()}"),
                timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                sourceApp = obj.optString("sourceApp", "WA"),
                chatTitle = obj.optString("chatTitle", ""),
                rawMessage = obj.optString("rawMessage", ""),
                understoodIntent = obj.optString("understoodIntent", ""),
                handledByAgent = obj.optString("handledByAgent", ""),
                outputProduced = obj.optString("outputProduced", ""),
                outcome = obj.optString("outcome", "SUCCESS"),
                feedback = obj.optString("feedback", "NONE")
            )
        }
    }
}

data class AgentDecision(
    val ok: Boolean,
    val shouldAct: Boolean,
    val understoodIntent: String,
    val outputText: String,
    val confidence: Double,
    val needsNewAgent: Boolean,
    val suggestedSpecialty: String,
    val reason: String
)

data class ChatTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val appliedBadges: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("isUser", isUser)
            put("text", text)
            put("timestamp", timestamp)
            val arr = JSONArray()
            appliedBadges.forEach { arr.put(it) }
            put("appliedBadges", arr)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): ChatTurn {
            val badges = mutableListOf<String>()
            val arr = obj.optJSONArray("appliedBadges")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    badges.add(arr.optString(i))
                }
            }
            return ChatTurn(
                id = obj.optString("id", "turn_${System.currentTimeMillis()}"),
                isUser = obj.optBoolean("isUser", false),
                text = obj.optString("text", ""),
                appliedBadges = badges,
                timestamp = obj.optLong("timestamp", System.currentTimeMillis())
            )
        }
    }
}
