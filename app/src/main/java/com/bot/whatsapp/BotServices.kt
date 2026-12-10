package com.bot.whatsapp

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.abs

class BotForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val activeAgents = BotConfig.getAgents(this).count { it.enabled }
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("WhatsApp bot AI Swarm Active")
            .setContentText("$activeAgents micro-agents running")
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {}

        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WhatsAppBot::AiSwarmLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WhatsApp AI Agent Swarm Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "wa_bot_ai_fg_channel"
        private const val NOTIF_ID = 1002
    }
}

class BotNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        BotConfig.isNotificationListenerConnected = true
        BotConfig.addLog("Observer Agent: Notification Reader Connected!")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        BotConfig.isNotificationListenerConnected = false
    }

    @Suppress("DEPRECATION")
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim() ?: ""
        val baseTitle = if (convTitle.isNotEmpty()) {
            convTitle
        } else if (rawTitle.contains(": ")) {
            rawTitle.substringBefore(": ").trim()
        } else {
            rawTitle
        }
        val chatTitle = baseTitle
            .replace(Regex("\\s*\\(\\d+\\s+messages?\\)$", RegexOption.IGNORE_CASE), "")
            .trim()

        if (chatTitle.isEmpty()) return

        var messageText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
        if (bigText.length > messageText.length) messageText = bigText

        var senderName = rawTitle
        var hasMedia = extras.get(Notification.EXTRA_PICTURE) != null || extras.containsKey("android.picture")

        val msgArray = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!msgArray.isNullOrEmpty()) {
            val lastBundle = msgArray.lastOrNull() as? Bundle
            if (lastBundle != null) {
                val uriObj = lastBundle.get("uri")
                val mimeType = lastBundle.getString("type")
                if (uriObj != null || !mimeType.isNullOrEmpty()) hasMedia = true
                val bundleText = lastBundle.getCharSequence("text")?.toString()?.trim()
                if (!bundleText.isNullOrEmpty()) messageText = bundleText
                val bundleSender = lastBundle.getCharSequence("sender")?.toString()?.trim()
                if (!bundleSender.isNullOrEmpty()) senderName = bundleSender
            }
        }

        if (convTitle.isNotEmpty() && messageText.contains(": ") && msgArray.isNullOrEmpty()) {
            val parts = messageText.split(": ", limit = 2)
            if (parts.size == 2) {
                senderName = parts[0].trim()
                messageText = parts[1].trim()
            }
        }

        BotConfig.recordDetectedChat(pkg, chatTitle, messageText)

        val targetChat = BotConfig.getTargetChat(applicationContext)
        val targetPkg = BotConfig.getTargetPackage(applicationContext)
        if (targetChat.isNotEmpty() && pkg == targetPkg && BotConfig.chatNamesMatch(chatTitle, targetChat)) {
            cacheReplyAction(chatTitle, pkg, notif)
            return
        }

        if (messageText.isEmpty()) return

        AgentSwarmEngine.onIncomingMessage(
            context = applicationContext,
            pkg = pkg,
            chatTitle = chatTitle,
            senderName = senderName,
            rawText = messageText,
            hasMediaAttachment = hasMedia,
            originTag = "Notif"
        )
    }

    private fun cacheReplyAction(chatTitle: String, pkg: String, notif: Notification) {
        val actions = notif.actions ?: return
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { it.allowFreeFormInput } ?: continue
            val pi = action.actionIntent ?: continue
            BotConfig.cachedTargetReply = CachedReplyAction(
                chatName = chatTitle,
                pkg = pkg,
                pendingIntent = pi,
                remoteInput = textInput,
                cachedAt = System.currentTimeMillis()
            )
            BotConfig.addLog("Lock-mode silent reply hooked!")
            return
        }
    }
}

class WhatsAppAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var isProcessing = false
    private var bubbleContainer: FrameLayout? = null
    private var bubbleTextView: TextView? = null
    private var bubbleImageView: ImageView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var pocketCoverView: TextView? = null
    private var windowManager: WindowManager? = null

    private var observedChatKey: String = ""
    private var lastObservedScreenText: String = ""

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT || intent?.action == Intent.ACTION_SCREEN_ON) {
                handler.postDelayed({ processNextMessage() }, 600L)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        BotConfig.isAccessibilityConnected = true
        BotConfig.addLog("Executor Agent: Screen Engine Connected!")
        setupFloatingBubble()
        registerUnlockReceiver()

        BotConfig.onMessageQueued = { handler.post { processNextMessage() } }
        BotConfig.onBubbleStateChanged = { handler.post { updateBubbleState() } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (isProcessing || event == null) return
        if (!BotConfig.isRunning(applicationContext)) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        if (!BotConfig.matchesSourcePackage(applicationContext, pkg)) return

        val sourceChat = BotConfig.getSourceChat(applicationContext)
        if (sourceChat.isEmpty()) return

        val root = findWhatsAppRoot(pkg) ?: return
        findEntryBox(root, pkg) ?: return

        val headerTitle = readChatHeaderTitle(root, pkg) ?: return
        if (!BotConfig.chatNamesMatch(headerTitle, sourceChat)) return

        val targetChat = BotConfig.getTargetChat(applicationContext)
        if (targetChat.isNotEmpty() && pkg == BotConfig.getTargetPackage(applicationContext) &&
            BotConfig.chatNamesMatch(headerTitle, targetChat)
        ) return

        val latestMsg = readBottomIncomingMessage(root, pkg) ?: return
        val chatKey = "$pkg|$headerTitle"

        if (chatKey != observedChatKey) {
            observedChatKey = chatKey
            lastObservedScreenText = latestMsg
            BotConfig.recordDetectedChat(pkg, headerTitle, latestMsg)
            return
        }

        if (latestMsg != lastObservedScreenText) {
            lastObservedScreenText = latestMsg
            AgentSwarmEngine.onIncomingMessage(
                context = applicationContext,
                pkg = pkg,
                chatTitle = headerTitle,
                senderName = headerTitle,
                rawText = latestMsg,
                hasMediaAttachment = false,
                originTag = "Screen"
            )
        }
    }

    override fun onInterrupt() {
        isProcessing = false
    }

    override fun onDestroy() {
        super.onDestroy()
        BotConfig.isAccessibilityConnected = false
        BotConfig.onMessageQueued = null
        BotConfig.onBubbleStateChanged = null
        try { unregisterReceiver(unlockReceiver) } catch (_: Exception) {}
        removePocketCover()
        bubbleContainer?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
    }

    private fun registerUnlockReceiver() {
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(unlockReceiver, filter)
            }
        } catch (_: Exception) {}
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun setupFloatingBubble() {
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            val size = dp(BotConfig.getBubbleSizeDp(applicationContext))

            val container = FrameLayout(this).apply {
                elevation = dp(6).toFloat()
            }
            val imgView = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            val txtView = TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            container.addView(imgView)
            container.addView(txtView)

            val params = WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(16)
                y = dp(240)
            }

            var startX = 0
            var startY = 0
            var touchX = 0f
            var touchY = 0f
            var downTime = 0L
            var lastTapTime = 0L

            container.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        downTime = System.currentTimeMillis()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - touchX).toInt()
                        params.y = startY + (event.rawY - touchY).toInt()
                        try { windowManager?.updateViewLayout(container, params) } catch (_: Exception) {}
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = abs(event.rawX - touchX)
                        val dy = abs(event.rawY - touchY)
                        val now = System.currentTimeMillis()
                        val duration = now - downTime
                        if (dx < 18 && dy < 18) {
                            if (duration > 550L) {
                                val openApp = Intent(applicationContext, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                startActivity(openApp)
                            } else if (now - lastTapTime < 350L) {
                                lastTapTime = 0L
                                togglePocketBlackScreen()
                            } else {
                                lastTapTime = now
                                val next = !BotConfig.isRunning(applicationContext)
                                BotConfig.setRunning(applicationContext, next)
                                updateBubbleState()
                                if (next) processNextMessage()
                            }
                        }
                        true
                    }
                    else -> false
                }
            }

            bubbleContainer = container
            bubbleImageView = imgView
            bubbleTextView = txtView
            bubbleParams = params
            updateBubbleState()
            windowManager?.addView(container, params)
        } catch (_: Exception) {}
    }

    private fun togglePocketBlackScreen() {
        if (pocketCoverView != null) {
            removePocketCover()
            BotConfig.addLog("Pocket Black-Screen OFF")
            return
        }
        try {
            if (!BotConfig.isRunning(applicationContext)) {
                BotConfig.setRunning(applicationContext, true)
                updateBubbleState()
            }
            var lastTap = 0L
            val cover = TextView(this).apply {
                setBackgroundColor(Color.BLACK)
                setTextColor(Color.parseColor("#333333"))
                gravity = Gravity.CENTER
                textSize = 12f
                text = "POCKET LOCK MODE ACTIVE\n(Screen Off Look — Bot Running)\n\nDouble-tap anywhere to exit"
                setOnClickListener {
                    val now = System.currentTimeMillis()
                    if (now - lastTap < 400L) {
                        removePocketCover()
                        BotConfig.addLog("Pocket Black-Screen OFF")
                    } else {
                        lastTap = now
                    }
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE
            )
            windowManager?.addView(cover, params)
            pocketCoverView = cover
            BotConfig.addLog("Pocket Black-Screen ON")
        } catch (_: Exception) {}
    }

    private fun removePocketCover() {
        pocketCoverView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        pocketCoverView = null
    }

    private fun updateBubbleState() {
        val running = BotConfig.isRunning(applicationContext)
        val count = BotConfig.getAgents(applicationContext).count { it.enabled }
        val customTxt = BotConfig.getBubbleCustomText(applicationContext)
        val customCol = BotConfig.getBubbleCustomColor(applicationContext)
        val bmp = ImageUtils.loadLocalBitmap(applicationContext, ImageUtils.FILE_BUBBLE)

        val sizePx = dp(BotConfig.getBubbleSizeDp(applicationContext))
        val p = bubbleParams
        val c = bubbleContainer
        if (p != null && c != null && (p.width != sizePx || p.height != sizePx)) {
            p.width = sizePx
            p.height = sizePx
            try { windowManager?.updateViewLayout(c, p) } catch (_: Exception) {}
        }

        val ringColor = if (running) Color.parseColor("#16A34A") else Color.parseColor("#DC2626")
        val fillColor = if (customCol.isNotEmpty()) {
            try { Color.parseColor(customCol) } catch (_: Exception) { ringColor }
        } else {
            ringColor
        }

        bubbleContainer?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(dp(3), if (bmp != null) ringColor else Color.WHITE)
        }

        if (bmp != null) {
            bubbleImageView?.visibility = android.view.View.VISIBLE
            bubbleImageView?.setImageBitmap(bmp)
            bubbleTextView?.text = ""
        } else {
            bubbleImageView?.visibility = android.view.View.GONE
            val label = if (customTxt.isNotEmpty()) customTxt else "AI:$count"
            bubbleTextView?.text = if (running) "$label
ON" else "$label
OFF"
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly() {
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "WhatsAppBot::AutoWake"
            )
            wl.acquire(10_000L)
        } catch (_: Exception) {}
    }

    private fun trySendViaCachedReply(message: String): Boolean {
        val cached = BotConfig.cachedTargetReply ?: return false
        val targetPkg = BotConfig.getTargetPackage(applicationContext)
        if (cached.pkg != targetPkg) return false

        return try {
            val fillIn = Intent()
            val results = Bundle().apply {
                putCharSequence(cached.remoteInput.resultKey, message)
            }
            RemoteInput.addResultsToIntent(arrayOf(cached.remoteInput), fillIn, results)
            cached.pendingIntent.send(applicationContext, 0, fillIn)
            BotConfig.markSentByBot(message)
            BotConfig.forwardedCount++
            BotConfig.addLog("Sent (Lock/Silent): ${message.take(26)}")
            true
        } catch (_: Exception) {
            BotConfig.cachedTargetReply = null
            false
        }
    }

    private fun findWhatsAppRoot(pkg: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == pkg) return active
        try {
            val allWindows = windows
            if (allWindows != null) {
                for (w in allWindows) {
                    val r = w.root
                    if (r != null && r.packageName?.toString() == pkg) return r
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private fun processNextMessage() {
        if (isProcessing || !BotConfig.isRunning(applicationContext)) return
        val message = BotConfig.pendingMessages.peek() ?: return

        val pkg = BotConfig.getTargetPackage(applicationContext)
        val targetChat = BotConfig.getTargetChat(applicationContext).trim()
        val targetPhone = BotConfig.getTargetPhone(applicationContext).trim()
        if (targetChat.isEmpty() && targetPhone.length < 10) return

        val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val isLocked = km.isKeyguardLocked
        val isScreenOn = pm.isInteractive

        if (isLocked) {
            if (trySendViaCachedReply(message)) {
                BotConfig.pendingMessages.poll()
                handler.postDelayed({ processNextMessage() }, 300L)
                return
            }
            BotConfig.addLog("PIN locked — queued (Double-tap bubble for Pocket Mode)")
            return
        }

        if (!isScreenOn) {
            if (trySendViaCachedReply(message)) {
                BotConfig.pendingMessages.poll()
                handler.postDelayed({ processNextMessage() }, 300L)
                return
            }
            wakeScreenBriefly()
            handler.postDelayed({ processNextMessage() }, 850L)
            return
        }

        BotConfig.pendingMessages.poll()
        isProcessing = true
        val speedMs = BotConfig.getSpeedMs(applicationContext)

        val currentRoot = findWhatsAppRoot(pkg)
        if (currentRoot != null && targetChat.isNotEmpty()) {
            val entry = findEntryBox(currentRoot, pkg)
            val header = readChatHeaderTitle(currentRoot, pkg)
            if (entry != null && header != null && BotConfig.chatNamesMatch(header, targetChat)) {
                pasteAndSend(pkg, entry, message, speedMs)
                return
            }
        }

        if (targetPhone.length >= 10) {
            try {
                val directIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://api.whatsapp.com/send?phone=$targetPhone")
                ).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(directIntent)
                handler.postDelayed({
                    waitForDirectChatAndSend(pkg, message, 0, speedMs)
                }, (speedMs + 350L))
                return
            } catch (_: Exception) {}
        }

        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent == null) {
            BotConfig.addLog("Target WhatsApp app nahi mila")
            isProcessing = false
            return
        }
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        startActivity(launchIntent)

        handler.postDelayed({
            findTargetChatAndSend(pkg, targetChat, message, 0, false, false, false, speedMs)
        }, (speedMs + 250L))
    }

    private fun waitForDirectChatAndSend(pkg: String, message: String, attempt: Int, speedMs: Long) {
        if (attempt > 8) {
            BotConfig.addLog("Direct chat screen nahi khuli")
            finishCurrentMessage(speedMs)
            return
        }
        val root = findWhatsAppRoot(pkg)
        if (root != null) {
            val entry = findEntryBox(root, pkg)
            if (entry != null) {
                pasteAndSend(pkg, entry, message, speedMs)
                return
            }
        }
        handler.postDelayed({ waitForDirectChatAndSend(pkg, message, attempt + 1, speedMs) }, speedMs.coerceAtLeast(450L))
    }

    private fun findTargetChatAndSend(
        pkg: String,
        targetChat: String,
        message: String,
        attempt: Int,
        justOpenedTarget: Boolean,
        searchTriggered: Boolean,
        searchTyped: Boolean,
        speedMs: Long
    ) {
        if (attempt > 10) {
            BotConfig.addLog("Target chat nahi mili: $targetChat")
            finishCurrentMessage(speedMs)
            return
        }

        val root = findWhatsAppRoot(pkg)
        if (root == null) {
            handler.postDelayed({
                findTargetChatAndSend(pkg, targetChat, message, attempt + 1, justOpenedTarget, searchTriggered, searchTyped, speedMs)
            }, speedMs.coerceAtLeast(450L))
            return
        }

        val entryBox = findEntryBox(root, pkg)
        if (entryBox != null) {
            val header = readChatHeaderTitle(root, pkg) ?: ""
            if (justOpenedTarget || BotConfig.chatNamesMatch(header, targetChat)) {
                pasteAndSend(pkg, entryBox, message, speedMs)
                return
            } else {
                performGlobalAction(GLOBAL_ACTION_BACK)
                handler.postDelayed({
                    findTargetChatAndSend(pkg, targetChat, message, attempt + 1, false, false, false, speedMs)
                }, speedMs.coerceAtLeast(450L))
                return
            }
        }

        val searchInput = findSearchInputBox(root, pkg)
        if (searchInput != null) {
            val currentQuery = searchInput.text?.toString()?.trim() ?: ""
            if (!searchTyped || !currentQuery.equals(targetChat, ignoreCase = true)) {
                searchInput.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, targetChat)
                }
                searchInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                handler.postDelayed({
                    findTargetChatAndSend(pkg, targetChat, message, attempt + 1, false, true, true, speedMs)
                }, (speedMs + 300L).coerceAtLeast(650L))
                return
            } else {
                val searchRect = Rect()
                searchInput.getBoundsInScreen(searchRect)
                val resultNode = findChatRowInTree(root, targetChat, minTopY = searchRect.bottom + 10)
                if (resultNode != null && clickNodeOrParent(resultNode)) {
                    handler.postDelayed({
                        findTargetChatAndSend(pkg, targetChat, message, attempt + 1, true, true, true, speedMs)
                    }, (speedMs + 250L).coerceAtLeast(600L))
                    return
                }
            }
        }

        val directRow = findChatRowInTree(root, targetChat, minTopY = dp(100))
        if (directRow != null && clickNodeOrParent(directRow)) {
            handler.postDelayed({
                findTargetChatAndSend(pkg, targetChat, message, attempt + 1, true, searchTriggered, searchTyped, speedMs)
            }, (speedMs + 250L).coerceAtLeast(600L))
            return
        }

        if (!searchTriggered) {
            val searchBtn = findSearchTrigger(root, pkg)
            if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                handler.postDelayed({
                    findTargetChatAndSend(pkg, targetChat, message, attempt + 1, false, true, false, speedMs)
                }, (speedMs + 200L).coerceAtLeast(550L))
                return
            }
        }

        val chatsTab = findNodeByTextOrDesc(root, "Chats")
        if (chatsTab != null && !chatsTab.isSelected) clickNodeOrParent(chatsTab)

        handler.postDelayed({
            findTargetChatAndSend(pkg, targetChat, message, attempt + 1, false, searchTriggered, searchTyped, speedMs)
        }, speedMs.coerceAtLeast(500L))
    }

    private fun pasteAndSend(pkg: String, entryBox: AccessibilityNodeInfo, message: String, speedMs: Long) {
        entryBox.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        entryBox.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
        }
        val setOk = entryBox.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!setOk) {
            try {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("wa_bot_msg", message))
                entryBox.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {}
        }

        val clickDelay = (speedMs / 2).coerceAtLeast(220L)
        handler.postDelayed({
            val root = findWhatsAppRoot(pkg)
            val sendBtn = findSendButton(root, pkg, entryBox)
            if (sendBtn != null && clickNodeOrParent(sendBtn)) {
                BotConfig.markSentByBot(message)
                BotConfig.forwardedCount++
                BotConfig.addLog("Delivered: ${message.take(28)}")
            } else {
                BotConfig.addLog("Send button nahi mila")
            }
            finishCurrentMessage(speedMs)
        }, clickDelay)
    }

    private fun finishCurrentMessage(speedMs: Long) {
        handler.postDelayed({
            isProcessing = false
            if (BotConfig.pendingMessages.isNotEmpty()) processNextMessage()
        }, speedMs.coerceAtLeast(350L))
    }

    private fun findEntryBox(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId("$pkg:id/entry")?.firstOrNull()?.let { return it }
        val screenH = resources.displayMetrics.heightPixels
        var found: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (found != null) return@traverseTree
            val cls = node.className?.toString() ?: ""
            if (cls.contains("EditText", ignoreCase = true)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val id = node.viewIdResourceName ?: ""
                val hint = node.hintText?.toString()?.lowercase() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                val isSearch = id.contains("search", ignoreCase = true) || hint.contains("search") || desc.contains("search")
                if (!isSearch && rect.bottom > (screenH * 0.45)) found = node
            }
        }
        return found
    }

    private fun findSearchInputBox(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val ids = listOf("$pkg:id/search_src_text", "$pkg:id/search_input", "$pkg:id/search_bar_text")
        for (id in ids) root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.let { return it }
        val screenH = resources.displayMetrics.heightPixels
        var found: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (found != null) return@traverseTree
            val cls = node.className?.toString() ?: ""
            if (cls.contains("EditText", ignoreCase = true)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.top < (screenH * 0.35)) found = node
            }
        }
        return found
    }

    private fun findSearchTrigger(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        val ids = listOf("$pkg:id/menuitem_search", "$pkg:id/my_search_bar", "$pkg:id/search_bar", "$pkg:id/search_icon")
        for (id in ids) root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.let { return it }
        val screenH = resources.displayMetrics.heightPixels
        var found: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (found != null) return@traverseTree
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.top < (screenH * 0.30)) {
                val text = node.text?.toString()?.lowercase() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                if (desc == "search" || desc.contains("search") || text.contains("search") || text.contains("meta ai")) {
                    found = node
                }
            }
        }
        return found
    }

    private fun findSendButton(root: AccessibilityNodeInfo?, pkg: String, entryBox: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root == null) return null
        root.findAccessibilityNodeInfosByViewId("$pkg:id/send")?.firstOrNull()?.let { return it }
        var byDesc: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (byDesc != null) return@traverseTree
            val desc = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            if (desc == "send" || desc == "send message" || desc == "bhejein") byDesc = node
        }
        if (byDesc != null) return byDesc
        val entryRect = Rect()
        entryBox.getBoundsInScreen(entryRect)
        var rightBtn: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (rightBtn != null) return@traverseTree
            if (node.isClickable) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (r.left >= entryRect.right - dp(10) && r.top <= entryRect.bottom && r.bottom >= entryRect.top) {
                    rightBtn = node
                }
            }
        }
        return rightBtn
    }

    private fun readChatHeaderTitle(root: AccessibilityNodeInfo, pkg: String): String? {
        val ids = listOf("$pkg:id/conversation_contact_name", "$pkg:id/toolbar_title")
        for (id in ids) {
            val txt = root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.text?.toString()?.trim()
            if (!txt.isNullOrEmpty()) return txt
        }
        val topLimit = dp(125)
        var best: String? = null
        traverseTree(root) { node ->
            if (best != null) return@traverseTree
            val txt = node.text?.toString()?.trim() ?: return@traverseTree
            if (txt.isEmpty() || txt.equals("WhatsApp", ignoreCase = true) || txt.equals("WhatsApp Business", ignoreCase = true)) {
                return@traverseTree
            }
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.top in 1..topLimit && r.bottom <= topLimit + dp(30)) best = txt
        }
        return best
    }

    private fun readBottomIncomingMessage(root: AccessibilityNodeInfo, pkg: String): String? {
        val nodes = root.findAccessibilityNodeInfosByViewId("$pkg:id/message_text") ?: return null
        val screenW = resources.displayMetrics.widthPixels
        var bestText: String? = null
        var maxBottom = -1
        for (node in nodes) {
            val txt = node.text?.toString()?.trim() ?: continue
            if (txt.isEmpty()) continue
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.left < (screenW * 0.28) && r.bottom > maxBottom) {
                maxBottom = r.bottom
                bestText = txt
            }
        }
        return bestText
    }

    private fun findChatRowInTree(root: AccessibilityNodeInfo, targetChat: String, minTopY: Int): AccessibilityNodeInfo? {
        var bestMatch: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (bestMatch != null) return@traverseTree
            val cls = node.className?.toString() ?: ""
            if (cls.contains("EditText", ignoreCase = true)) return@traverseTree
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.top < minTopY || r.height() <= 0) return@traverseTree
            val txt = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            if ((txt.isNotEmpty() && BotConfig.chatNamesMatch(txt, targetChat)) ||
                (desc.isNotEmpty() && BotConfig.chatNamesMatch(desc, targetChat))
            ) {
                bestMatch = node
            }
        }
        return bestMatch
    }

    private fun findNodeByTextOrDesc(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        traverseTree(root) { node ->
            if (found != null) return@traverseTree
            val txt = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            if (txt.equals(label, ignoreCase = true) || desc.equals(label, ignoreCase = true)) found = node
        }
        return found
    }

    private fun traverseTree(node: AccessibilityNodeInfo?, visitor: (AccessibilityNodeInfo) -> Unit) {
        if (node == null) return
        visitor(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) traverseTree(child, visitor)
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 7) {
            if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = current.parent
            depth++
        }
        return false
    }
}
