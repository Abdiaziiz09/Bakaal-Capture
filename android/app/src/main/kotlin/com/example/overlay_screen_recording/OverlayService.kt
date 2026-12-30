package com.example.overlay_screen_recording

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight foreground service displaying a draggable, edge-snapping floating bubble
 * with quick actions for AI Answers (Full Screen or Region Crop) and Close.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.overlay_screen_recording.ACTION_START"
        const val ACTION_STOP = "com.example.overlay_screen_recording.ACTION_STOP"
        const val ACTION_UPDATE_APPEARANCE =
            "com.example.overlay_screen_recording.ACTION_UPDATE_APPEARANCE"
        const val ACTION_PROJECTION_REFRESHED =
            "com.example.overlay_screen_recording.ACTION_PROJECTION_REFRESHED"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val PREFS_NAME = "bakaal_capture_prefs"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_CARD_X = "answer_card_x"
        private const val KEY_CARD_Y = "answer_card_y"

        private const val CHANNEL_ID = "overlay_capture_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private lateinit var captureManager: ScreenCaptureManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayRoot: LinearLayout? = null
    private var bubbleView: LinearLayout? = null
    private var bubbleIcon: ImageView? = null
    private var menuView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var answerCardView: LinearLayout? = null
    private var answerBodyText: TextView? = null
    private var answerCardParams: WindowManager.LayoutParams? = null
    private var cropSelectorView: RegionSelectorView? = null

    private var isMenuOpen = false
    private var isAnswerInFlight = false
    private var isAnswerCardHiddenByUser = false
    private var pendingCropRect: Rect? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (OverlayStateBus.geminiApiKey.isBlank()) {
            OverlayStateBus.geminiApiKey = prefs.getString("gemini_api_key", "") ?: ""
        }
        OverlayStateBus.answerMode = prefs.getString("answer_mode", "concise") ?: "concise"
        OverlayStateBus.answerLanguage = prefs.getString("answer_language", "English") ?: "English"
        OverlayStateBus.answerFontSizeSp = prefs.getFloat("answer_font_size", 14f)
        OverlayStateBus.answerCardAlpha = prefs.getFloat("answer_card_alpha", 0.94f)

        captureManager = ScreenCaptureManager(this) {
            // Keep the floating overlay alive if OS invalidates single-use projection
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServiceCleanly()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_UPDATE_APPEARANCE) {
            applyAppearance()
            return START_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (intent?.action == ACTION_START || intent?.action == ACTION_PROJECTION_REFRESHED) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            @Suppress("DEPRECATION")
            val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }

            if (resultCode == Activity.RESULT_OK && resultData != null) {
                captureManager.initProjection(resultCode, resultData)
            }
        }

        if (overlayRoot == null) {
            showOverlay()
        }
        OverlayStateBus.updateOverlayRunning(true)
        BakaalTileService.requestTileUpdate(this)

        if (intent?.action == ACTION_PROJECTION_REFRESHED) {
            val pending = intent.getStringExtra(CapturePermissionActivity.EXTRA_PENDING_ACTION)
            if (pending == "answers") {
                triggerManualAnalyze(pendingCropRect)
                pendingCropRect = null
            } else if (pending == "crop") {
                startRegionSelection()
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        removeCropSelector()
        removeOverlay()
        captureManager.releaseProjection()
        OverlayStateBus.updateOverlayRunning(false)
        BakaalTileService.requestTileUpdate(this)
        super.onDestroy()
    }

    private fun showOverlay() {
        val sizePx = dpToPx(OverlayStateBus.iconSizeDp)
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedX = prefs.getInt(KEY_BUBBLE_X, dpToPx(16))
        val savedY = prefs.getInt(KEY_BUBBLE_Y, dpToPx(180))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = OverlayStateBus.iconAlpha.coerceIn(0.1f, 1.0f)
        }

        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF1E293B"))
                setStroke(dpToPx(2), Color.parseColor("#FF38BDF8"))
            }
            elevation = dpToPx(6).toFloat()
        }

        val iconPad = (sizePx * 0.16f).toInt().coerceAtLeast(dpToPx(4))
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_overlay_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(iconPad, iconPad, iconPad, iconPad)
        }

        bubble.addView(
            icon,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(28).toFloat()
                setColor(Color.parseColor("#EE0F172A"))
                setStroke(dpToPx(1), Color.parseColor("#FF334155"))
            }
            elevation = dpToPx(6).toFloat()
        }

        val answersBtn = createMenuButton(
            iconRes = android.R.drawable.ic_menu_help,
            label = "Answers",
            tint = Color.parseColor("#FFA855F7")
        ) {
            toggleMenu(false)
            triggerManualAnalyze(null)
        }

        val cropBtn = createMenuButton(
            iconRes = android.R.drawable.ic_menu_crop,
            label = "Region",
            tint = Color.parseColor("#FF34D399")
        ) {
            toggleMenu(false)
            startRegionSelection()
        }

        val closeBtn = createMenuButton(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            label = "Close",
            tint = Color.parseColor("#FF94A3B8")
        ) {
            stopServiceCleanly()
        }

        menu.addView(answersBtn)
        menu.addView(cropBtn)
        menu.addView(closeBtn)

        val bubbleParams = LinearLayout.LayoutParams(sizePx, sizePx)
        val menuParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dpToPx(8)
        }

        root.addView(bubble, bubbleParams)
        root.addView(menu, menuParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        attachDragAndTapListener(bubble, params)

        windowManager.addView(root, params)
        overlayRoot = root
        bubbleView = bubble
        bubbleIcon = icon
        menuView = menu
        layoutParams = params
    }

    private fun createMenuButton(
        iconRes: Int,
        label: String,
        tint: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(tint)
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
        }
        container.addView(iv, LinearLayout.LayoutParams(dpToPx(24), dpToPx(24)))
        container.addView(tv)
        return container
    }

    private fun attachDragAndTapListener(target: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false
        var longPressTriggered = false
        val touchSlop = dpToPx(8)
        val longPressRunnable = Runnable {
            if (!isDragging) {
                longPressTriggered = true
                toggleMenu(!isMenuOpen)
            }
        }

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    longPressTriggered = false
                    mainHandler.postDelayed(longPressRunnable, 450L)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        params.x = initialX + dx
                        params.y = initialY + dy
                        overlayRoot?.let { windowManager.updateViewLayout(it, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (isDragging) {
                        snapToNearestEdgeAndSave(params)
                    } else if (!longPressTriggered) {
                        if (answerCardView != null) {
                            toggleAnswerCardVisibility()
                        } else {
                            toggleMenu(!isMenuOpen)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    true
                }

                else -> false
            }
        }
    }

    private fun snapToNearestEdgeAndSave(params: WindowManager.LayoutParams) {
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val bubbleW = dpToPx(OverlayStateBus.iconSizeDp)
        val margin = dpToPx(12)

        val centerX = params.x + bubbleW / 2
        params.x = if (centerX < screenW / 2) margin else (screenW - bubbleW - margin).coerceAtLeast(margin)
        params.y = params.y.coerceIn(dpToPx(40), (screenH - bubbleW - dpToPx(60)).coerceAtLeast(dpToPx(40)))

        overlayRoot?.let { windowManager.updateViewLayout(it, params) }

        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_BUBBLE_X, params.x)
            .putInt(KEY_BUBBLE_Y, params.y)
            .apply()
    }

    private fun toggleAnswerCardVisibility() {
        val card = answerCardView ?: return
        if (card.visibility == View.VISIBLE) {
            isAnswerCardHiddenByUser = true
            card.visibility = View.GONE
            if (isMenuOpen) toggleMenu(false)
        } else {
            isAnswerCardHiddenByUser = false
            card.visibility = View.VISIBLE
        }
    }

    private fun toggleMenu(open: Boolean) {
        isMenuOpen = open
        menuView?.visibility = if (open) View.VISIBLE else View.GONE
        overlayRoot?.let { root ->
            layoutParams?.let { params ->
                windowManager.updateViewLayout(root, params)
            }
        }
    }

    private fun requestProjectionRefresh(pendingAction: String) {
        val intent = Intent(this, CapturePermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(CapturePermissionActivity.EXTRA_PENDING_ACTION, pendingAction)
        }
        startActivity(intent)
    }

    private fun startRegionSelection() {
        if (OverlayStateBus.geminiApiKey.isBlank()) {
            showAnswerCard("Gemini API key is not set. Add it in Settings > AI Answers.")
            return
        }
        if (!captureManager.hasProjection() || !captureManager.startLiveCaptureSession()) {
            requestProjectionRefresh("crop")
            return
        }
        removeCropSelector()
        overlayRoot?.visibility = View.GONE
        answerCardView?.visibility = View.GONE

        val selector = RegionSelectorView(this) { rect ->
            removeCropSelector()
            overlayRoot?.visibility = View.VISIBLE
            if (rect != null && rect.width() > 30 && rect.height() > 30) {
                triggerManualAnalyze(rect)
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(selector, params)
        cropSelectorView = selector
    }

    private fun removeCropSelector() {
        cropSelectorView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        cropSelectorView = null
    }

    private fun triggerManualAnalyze(cropRect: Rect?) {
        if (isAnswerInFlight) return
        if (OverlayStateBus.geminiApiKey.isBlank()) {
            showAnswerCard("Gemini API key is not set. Add it in Settings > AI Answers.")
            return
        }
        if (!captureManager.hasProjection() || !captureManager.startLiveCaptureSession()) {
            pendingCropRect = cropRect
            requestProjectionRefresh("answers")
            return
        }

        isAnswerCardHiddenByUser = false
        val root = overlayRoot ?: return
        isAnswerInFlight = true
        root.visibility = View.GONE
        answerCardView?.visibility = View.GONE
        captureManager.flushLiveFrames()

        mainHandler.postDelayed({
            captureManager.grabLiveFrame { bitmap, error ->
                root.visibility = View.VISIBLE
                if (bitmap == null) {
                    isAnswerInFlight = false
                    showAnswerCard("Screen capture failed: ${error ?: "Unknown error"}")
                    return@grabLiveFrame
                }

                val targetBitmap = if (cropRect != null) {
                    cropBitmapSafely(bitmap, cropRect)
                } else {
                    bitmap
                }

                showAnswerCard("Analyzing screen...")

                AnswerEngine.analyzeScreen(
                    bitmap = targetBitmap,
                    apiKey = OverlayStateBus.geminiApiKey,
                    answerMode = OverlayStateBus.answerMode,
                    answerLanguage = OverlayStateBus.answerLanguage
                ) { _, text ->
                    isAnswerInFlight = false
                    if (isAnswerCardHiddenByUser) {
                        answerBodyText?.text = text
                    } else {
                        showAnswerCard(text)
                    }
                }
            }
        }, 120L)
    }

    private fun cropBitmapSafely(source: Bitmap, rect: Rect): Bitmap {
        val left = rect.left.coerceIn(0, source.width - 1)
        val top = rect.top.coerceIn(0, source.height - 1)
        val width = rect.width().coerceIn(1, source.width - left)
        val height = rect.height().coerceIn(1, source.height - top)
        val cropped = Bitmap.createBitmap(source, left, top, width, height)
        if (cropped != source) {
            source.recycle()
        }
        return cropped
    }

    private fun showAnswerCard(text: String) {
        if (answerCardView == null) {
            createAnswerCard()
        }
        answerBodyText?.text = text
        answerCardView?.visibility = View.VISIBLE
    }

    private fun createAnswerCard() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            alpha = OverlayStateBus.answerCardAlpha.coerceIn(0.5f, 1.0f)
            setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(16).toFloat()
                setColor(Color.parseColor("#F00F172A"))
                setStroke(dpToPx(1), Color.parseColor("#FFA855F7"))
            }
            elevation = dpToPx(8).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            this.text = "Bakaal Answers"
            setTextColor(Color.parseColor("#FFD8B4FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }

        val cropBtn = TextView(this).apply {
            this.text = "Crop"
            setTextColor(Color.parseColor("#FFFBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(6), dpToPx(4), dpToPx(6), dpToPx(4))
            setOnClickListener {
                startRegionSelection()
            }
        }

        val analyzeBtn = TextView(this).apply {
            this.text = "Analyze"
            setTextColor(Color.parseColor("#FF34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(6), dpToPx(4), dpToPx(6), dpToPx(4))
            setOnClickListener {
                triggerManualAnalyze(null)
            }
        }

        val copyBtn = TextView(this).apply {
            this.text = "Copy"
            setTextColor(Color.parseColor("#FF38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dpToPx(6), dpToPx(4), dpToPx(6), dpToPx(4))
            setOnClickListener {
                val content = answerBodyText?.text?.toString().orEmpty()
                if (content.isNotBlank()) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Answer", content))
                    Toast.makeText(this@OverlayService, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val closeBtn = TextView(this).apply {
            this.text = "✕"
            setTextColor(Color.parseColor("#FF94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dpToPx(6), dpToPx(4), dpToPx(4), dpToPx(4))
            setOnClickListener {
                removeAnswerCard()
            }
        }

        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(cropBtn)
        header.addView(analyzeBtn)
        header.addView(copyBtn)
        header.addView(closeBtn)

        val body = TextView(this).apply {
            this.text = ""
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, OverlayStateBus.answerFontSizeSp.coerceIn(12f, 20f))
            setPadding(0, dpToPx(8), 0, 0)
            setTextIsSelectable(true)
        }

        val scroll = ScrollView(this).apply {
            addView(body)
        }

        card.addView(header)
        card.addView(scroll, LinearLayout.LayoutParams(dpToPx(290), LinearLayout.LayoutParams.WRAP_CONTENT))

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedCardX = prefs.getInt(KEY_CARD_X, 0)
        val savedCardY = prefs.getInt(KEY_CARD_Y, dpToPx(90))

        val params = WindowManager.LayoutParams(
            dpToPx(318),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = savedCardX
            y = savedCardY
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    answerCardView?.let { windowManager.updateViewLayout(it, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                        .putInt(KEY_CARD_X, params.x)
                        .putInt(KEY_CARD_Y, params.y)
                        .apply()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(card, params)
        answerCardView = card
        answerBodyText = body
        answerCardParams = params
    }

    private fun applyAppearance() {
        val root = overlayRoot
        val bubble = bubbleView
        val icon = bubbleIcon
        val params = layoutParams
        if (root != null && bubble != null && icon != null && params != null) {
            val sizePx = dpToPx(OverlayStateBus.iconSizeDp)
            val iconPad = (sizePx * 0.16f).toInt().coerceAtLeast(dpToPx(4))
            root.alpha = OverlayStateBus.iconAlpha.coerceIn(0.1f, 1.0f)
            bubble.layoutParams = (bubble.layoutParams as LinearLayout.LayoutParams).apply {
                width = sizePx
                height = sizePx
            }
            icon.setPadding(iconPad, iconPad, iconPad, iconPad)
            windowManager.updateViewLayout(root, params)
        }

        answerCardView?.let { card ->
            card.alpha = OverlayStateBus.answerCardAlpha.coerceIn(0.5f, 1.0f)
            answerBodyText?.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                OverlayStateBus.answerFontSizeSp.coerceIn(12f, 20f)
            )
            answerCardParams?.let { cp ->
                windowManager.updateViewLayout(card, cp)
            }
        }
    }

    private fun removeAnswerCard() {
        answerCardView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        answerCardView = null
        answerBodyText = null
        answerCardParams = null
    }

    private fun removeOverlay() {
        removeAnswerCard()
        overlayRoot?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayRoot = null
    }

    private fun stopServiceCleanly() {
        removeCropSelector()
        removeOverlay()
        captureManager.releaseProjection()
        OverlayStateBus.updateOverlayRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bakaal Capture Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shown while the floating AI Answers icon is active on screen"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Bakaal Capture is active")
            .setContentText("Tap the floating icon to analyze questions on screen")
            .setSmallIcon(R.drawable.ic_overlay_logo)
            .setContentIntent(openPending)
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Stop",
                    stopPending
                ).build()
            )
            .setOngoing(true)
            .build()
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    /**
     * Full-screen translucent overlay allowing the user to drag a rectangle around a specific question.
     */
    private class RegionSelectorView(
        context: Context,
        private val onSelected: (Rect?) -> Unit
    ) : View(context) {

        private val dimPaint = Paint().apply {
            color = Color.parseColor("#88000000")
            style = Paint.Style.FILL
        }
        private val borderPaint = Paint().apply {
            color = Color.parseColor("#FF38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 40f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }

        private var startX = 0f
        private var startY = 0f
        private var currX = 0f
        private var currY = 0f
        private var isDrawing = false

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
            if (isDrawing) {
                val left = min(startX, currX)
                val top = min(startY, currY)
                val right = max(startX, currX)
                val bottom = max(startY, currY)
                canvas.drawRect(left, top, right, bottom, borderPaint)
            } else {
                canvas.drawText(
                    "Drag over the question to analyze",
                    width / 2f,
                    height * 0.25f,
                    textPaint
                )
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    currX = event.rawX
                    currY = event.rawY
                    isDrawing = true
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    currX = event.rawX
                    currY = event.rawY
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    isDrawing = false
                    val rect = Rect(
                        min(startX, currX).toInt(),
                        min(startY, currY).toInt(),
                        max(startX, currX).toInt(),
                        max(startY, currY).toInt()
                    )
                    onSelected(rect)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    onSelected(null)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
