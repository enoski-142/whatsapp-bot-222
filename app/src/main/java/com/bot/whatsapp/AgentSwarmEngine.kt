package com.bot.whatsapp

import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object AgentSwarmEngine {

    private val workerPool = Executors.newFixedThreadPool(4)
    private val experiencesSinceTrain = AtomicInteger(0)
    @Volatile private var lastDevSpawnAt: Long = 0L

    fun onIncomingMessage(
        context: Context,
        pkg: String,
        chatTitle: String,
        senderName: String,
        rawText: String,
        hasMediaAttachment: Boolean,
        originTag: String
    ) {
        val appTag = if (pkg == "com.whatsapp.w4b") "WAB" else "WA"
        BotConfig.recordDetectedChat(pkg, chatTitle, rawText)

        if (!BotConfig.isRunning(context)) return
        if (!BotConfig.matchesSourcePackage(context, pkg)) return

        val source = BotConfig.getSourceChat(context).trim()
        val target = BotConfig.getTargetChat(context).trim()
        if (source.isEmpty() || !BotConfig.hasTargetConfigured(context)) return

        if (target.isNotEmpty() && pkg == BotConfig.getTargetPackage(context) &&
            BotConfig.chatNamesMatch(chatTitle, target)
        ) return
        if (BotConfig.wasRecentlySentByBot(rawText)) return
        if (!BotConfig.chatNamesMatch(chatTitle, source)) return

        val senderFilter = BotConfig.getSourceSender(context).trim()
        if (senderFilter.isNotEmpty() && !BotConfig.chatNamesMatch(senderName, senderFilter)) {
            BotConfig.skippedCount++
            BotConfig.addLog("Skip (Sender): $senderName")
            return
        }

        if (BotConfig.isPureTextOnly(context) && !BotConfig.isPureChatText(rawText, hasMediaAttachment)) {
            BotConfig.skippedCount++
            BotConfig.addLog("Skip (Media/Link/PDF)")
            return
        }

        if (BotConfig.isKeywordsEnabled(context)) {
            val kws = BotConfig.getKeywordList(context)
            if (kws.isNotEmpty() && kws.none { rawText.contains(it, ignoreCase = true) }) {
                BotConfig.skippedCount++
                BotConfig.addLog("Skip (Keyword not matched)")
                return
            }
        }

        val now = System.currentTimeMillis()
        if (rawText == BotConfig.lastMessage && (now - BotConfig.lastMessageTime) < 10_000L) return
        BotConfig.lastMessage = rawText
        BotConfig.lastMessageTime = now

        workerPool.execute {
            processWithSwarm(context.applicationContext, appTag, chatTitle, rawText, originTag)
        }
    }

    private fun processWithSwarm(
        context: Context,
        appTag: String,
        chatTitle: String,
        rawText: String,
        originTag: String
    ) {
        val agents = BotConfig.getAgents(context).filter { it.enabled }
        val selectedAgent = selectBestAgent(agents, rawText)

        if (!BotConfig.hasAiKey(context)) {
            val prefix = BotConfig.getTargetPrefix(context).trim()
            val finalMsg = if (prefix.isNotEmpty()) "$prefix\n$rawText" else rawText.trim()
            BotConfig.appendMemoryRecord(
                context,
                MemoryRecord(
                    id = "mem_${System.currentTimeMillis()}",
                    timestamp = System.currentTimeMillis(),
                    sourceApp = appTag,
                    chatTitle = chatTitle,
                    rawMessage = rawText,
                    understoodIntent = "Direct relay (Local mode)",
                    handledByAgent = "Local Observer",
                    outputProduced = finalMsg,
                    outcome = "SUCCESS"
                )
            )
            BotConfig.addLog("[$appTag/$originTag] Local Relay -> Target")
            BotConfig.queueOutputForDelivery(finalMsg)
            return
        }

        val customRules = BotConfig.getCustomRules(context)
        val playbook = BotConfig.getLearnedPlaybook(context)
        val memories = BotConfig.getMemoryRecords(context)

        BotConfig.addLog("[${selectedAgent.name}] Reading [$appTag]: ${rawText.take(24)}")
        var activeAgent = selectedAgent
        var decision = AiBrainClient.runAgentInference(
            context, activeAgent, customRules, playbook, memories, chatTitle, rawText
        )

        val agentFailed = !decision.ok || decision.confidence < 0.52 || decision.needsNewAgent
        if (agentFailed) {
            val updated = BotConfig.recordAgentOutcome(context, activeAgent.id, success = false)
            val failCount = updated?.failCount ?: 1
            val canSpawnNow = BotConfig.isAutoEvolveEnabled(context) &&
                (System.currentTimeMillis() - lastDevSpawnAt) > 25_000L

            if (canSpawnNow && (decision.needsNewAgent || failCount >= 2)) {
                lastDevSpawnAt = System.currentTimeMillis()
                val triggerReason = when {
                    decision.needsNewAgent -> "New specialty needed: ${decision.suggestedSpecialty}"
                    else -> "Low confidence (${decision.confidence}) / repeated failures"
                }
                BotConfig.addLog("Developer Agent triggered: ${triggerReason.take(36)}")
                val spawned = AiBrainClient.runDeveloperAgent(
                    context = context,
                    triggerReason = triggerReason,
                    failedAgent = updated,
                    sampleMessage = rawText,
                    existingAgents = BotConfig.getAgents(context),
                    playbook = playbook
                )
                if (spawned != null) {
                    BotConfig.upsertAgent(context, spawned)
                    BotConfig.incrementSpawnedCount(context)
                    BotConfig.addLog("NEW AGENT CREATED: ${spawned.name} (v${spawned.version})")

                    activeAgent = spawned
                    decision = AiBrainClient.runAgentInference(
                        context, activeAgent, customRules, playbook, memories, chatTitle, rawText
                    )
                }
            }
        }

        if (!decision.ok) {
            BotConfig.appendMemoryRecord(
                context,
                MemoryRecord(
                    id = "mem_${System.currentTimeMillis()}",
                    timestamp = System.currentTimeMillis(),
                    sourceApp = appTag,
                    chatTitle = chatTitle,
                    rawMessage = rawText,
                    understoodIntent = "Failed: ${decision.reason}",
                    handledByAgent = activeAgent.name,
                    outputProduced = "",
                    outcome = "FAILED"
                )
            )
            BotConfig.addLog("AI Error (${activeAgent.name}): ${decision.reason.take(36)}")
            return
        }

        BotConfig.recordAgentOutcome(context, activeAgent.id, success = true)

        if (!decision.shouldAct || decision.outputText.isBlank()) {
            BotConfig.skippedCount++
            BotConfig.appendMemoryRecord(
                context,
                MemoryRecord(
                    id = "mem_${System.currentTimeMillis()}",
                    timestamp = System.currentTimeMillis(),
                    sourceApp = appTag,
                    chatTitle = chatTitle,
                    rawMessage = rawText,
                    understoodIntent = decision.understoodIntent,
                    handledByAgent = activeAgent.name,
                    outputProduced = "",
                    outcome = "SKIPPED"
                )
            )
            BotConfig.addLog("[${activeAgent.name}] Skipped: ${decision.understoodIntent.take(28)}")
            maybeAutoTrain(context)
            return
        }

        // Respect Exact Copy Mode vs AI Rewrite Mode
        val chosenBody = if (BotConfig.isExactCopyMode(context)) rawText.trim() else decision.outputText.trim()
        val prefix = BotConfig.getTargetPrefix(context).trim()
        val finalOut = if (prefix.isNotEmpty()) "$prefix\n$chosenBody" else chosenBody

        BotConfig.appendMemoryRecord(
            context,
            MemoryRecord(
                id = "mem_${System.currentTimeMillis()}",
                timestamp = System.currentTimeMillis(),
                sourceApp = appTag,
                chatTitle = chatTitle,
                rawMessage = rawText,
                understoodIntent = decision.understoodIntent,
                handledByAgent = activeAgent.name,
                outputProduced = finalOut,
                outcome = "SUCCESS"
            )
        )

        BotConfig.addLog("[${activeAgent.name}] Understood -> Sending")
        BotConfig.queueOutputForDelivery(finalOut)
        maybeAutoTrain(context)
    }

    private fun selectBestAgent(agents: List<AgentSpec>, rawText: String): AgentSpec {
        if (agents.isEmpty()) {
            return AgentSpec(
                id = "fallback",
                name = "Smart Context Agent",
                role = "General",
                specialty = "General understanding",
                triggerHint = "",
                systemPrompt = "Understand the message and follow all user rules.",
                actionMode = "UNDERSTAND_AND_FORWARD"
            )
        }

        var best: AgentSpec? = null
        var bestScore = -1

        for (a in agents) {
            var score = a.healthScore() / 10
            if (a.createdBy == "DEVELOPER_AGENT") score += 4

            val hints = a.triggerHint.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            var matchedHints = 0
            for (h in hints) {
                if (rawText.contains(h, ignoreCase = true)) matchedHints++
            }
            if (matchedHints > 0) {
                score += matchedHints * 25
            } else if (a.actionMode == "SUMMARIZE_AND_FORWARD" && rawText.length > 180) {
                score += 20
            } else if (hints.isEmpty()) {
                score += 5
            }

            if (score > bestScore) {
                bestScore = score
                best = a
            }
        }
        return best ?: agents.first()
    }

    private fun maybeAutoTrain(context: Context) {
        if (!BotConfig.isAutoTrainEnabled(context) || !BotConfig.hasAiKey(context)) return
        if (experiencesSinceTrain.incrementAndGet() >= 5) {
            experiencesSinceTrain.set(0)
            triggerTrainingAsync(context, null)
        }
    }

    fun triggerTrainingAsync(context: Context, onDone: ((Boolean, String) -> Unit)?) {
        workerPool.execute {
            if (!BotConfig.hasAiKey(context)) {
                onDone?.invoke(false, "Pehle API Key dalein.")
                return@execute
            }
            val memories = BotConfig.getMemoryRecords(context)
            if (memories.isEmpty()) {
                onDone?.invoke(false, "Abhi koi real-time chat data record nahi hua hai.")
                return@execute
            }
            BotConfig.addLog("Trainer Agent: Self-training shuru...")
            val current = BotConfig.getLearnedPlaybook(context)
            val newPlaybook = AiBrainClient.runSelfTrainingCycle(context, current, memories)
            if (!newPlaybook.isNullOrBlank()) {
                BotConfig.saveLearnedPlaybook(context, newPlaybook)
                BotConfig.addLog("Self-Training Complete! Playbook updated.")
                onDone?.invoke(true, "Self-Training complete! Agents ne naye rules seekh liye hain.")
            } else {
                onDone?.invoke(false, "Training failed — API connection check karein.")
            }
        }
    }
}
