package com.example.overlay_screen_recording

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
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
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Lightweight foreground service displaying a draggable floating logo bubble
 * with quick actions for Screenshot, Screen Recording, and Close.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.overlay_screen_recording.ACTION_START"
        const val ACTION_STOP = "com.example.overlay_screen_recording.ACTION_STOP"
        const val ACTION_PROJECTION_REFRESHED =
            "com.example.overlay_screen_recording.ACTION_PROJECTION_REFRESHED"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val CHANNEL_ID = "overlay_capture_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private lateinit var captureManager: ScreenCaptureManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayRoot: LinearLayout? = null
    private var bubbleView: LinearLayout? = null
    private var bubbleIcon: ImageView? = null
    private var bubbleTimerText: TextView? = null
    private var menuView: LinearLayout? = null
    private var recordMenuLabel: TextView? = null
    private var recordMenuIcon: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isMenuOpen = false
    private var isRecording = false
    private var recordingSeconds = 0

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!isRecording) return
            recordingSeconds += 1
            OverlayStateBus.updateRecording(true, recordingSeconds)
            updateBubbleAppearance()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        captureManager = ScreenCaptureManager(this) {
            // Only reset recording state if OS stopped projection during recording;
            // keep the floating overlay alive so it never unexpectedly disappears.
            if (isRecording) {
                isRecording = false
                mainHandler.removeCallbacks(timerRunnable)
                recordingSeconds = 0
                OverlayStateBus.updateRecording(false, 0)
                updateBubbleAppearance()
            }
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServiceCleanly()
            return START_NOT_STICKY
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

        if (intent?.action == ACTION_PROJECTION_REFRESHED) {
            when (intent.getStringExtra(CapturePermissionActivity.EXTRA_PENDING_ACTION)) {
                "screenshot" -> performScreenshot()
                "record" -> startRecording()
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacks(timerRunnable)
        removeOverlay()
        captureManager.releaseProjection()
        OverlayStateBus.updateOverlayRunning(false)
        super.onDestroy()
    }

    private fun showOverlay() {
        val sizePx = dpToPx(OverlayStateBus.iconSizeDp)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = OverlayStateBus.iconAlpha.coerceIn(0.3f, 1.0f)
        }

        // Floating circular bubble with user's custom logo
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

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_overlay_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8))
        }

        val timerText = TextView(this).apply {
            text = "00:00"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
        }

        bubble.addView(
            icon,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )
        bubble.addView(
            timerText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Expandable pill menu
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

        val screenshotBtn = createMenuButton(
            iconRes = android.R.drawable.ic_menu_camera,
            label = "Screenshot",
            tint = Color.parseColor("#FF38BDF8")
        ) {
            toggleMenu(false)
            performScreenshot()
        }

        val (recBtn, recIcon, recLabel) = createRecordMenuButton()
        recordMenuIcon = recIcon
        recordMenuLabel = recLabel

        val closeBtn = createMenuButton(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            label = "Close",
            tint = Color.parseColor("#FF94A3B8")
        ) {
            stopServiceCleanly()
        }

        menu.addView(screenshotBtn)
        menu.addView(recBtn)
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
            x = dpToPx(16)
            y = dpToPx(180)
        }

        attachDragAndTapListener(bubble, params)

        windowManager.addView(root, params)
        overlayRoot = root
        bubbleView = bubble
        bubbleIcon = icon
        bubbleTimerText = timerText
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

    private fun createRecordMenuButton(): Triple<LinearLayout, ImageView, TextView> {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            setOnClickListener {
                toggleMenu(false)
                if (isRecording) {
                    stopRecording()
                } else {
                    startRecording()
                }
            }
        }
        val iv = ImageView(this).apply {
            setImageResource(android.R.drawable.presence_video_online)
            setColorFilter(Color.parseColor("#FFEF4444"))
        }
        val tv = TextView(this).apply {
            text = "Record"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
        }
        container.addView(iv, LinearLayout.LayoutParams(dpToPx(24), dpToPx(24)))
        container.addView(tv)
        return Triple(container, iv, tv)
    }

    private fun attachDragAndTapListener(target: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false
        val touchSlop = dpToPx(8)

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        overlayRoot?.let { windowManager.updateViewLayout(it, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        toggleMenu(!isMenuOpen)
                    }
                    true
                }

                else -> false
            }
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

    private fun performScreenshot() {
        if (!captureManager.hasProjection()) {
            requestProjectionRefresh("screenshot")
            return
        }
        val root = overlayRoot ?: return
        root.visibility = View.GONE
        mainHandler.postDelayed({
            captureManager.takeScreenshot { success, info ->
                root.visibility = View.VISIBLE
                val msg = if (success) {
                    "Screenshot saved: $info"
                } else {
                    "Screenshot failed: $info"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }, 180L)
    }

    private fun startRecording() {
        if (!captureManager.hasProjection()) {
            requestProjectionRefresh("record")
            return
        }
        val started = captureManager.startRecording(
            audioMode = OverlayStateBus.audioMode,
            quality = OverlayStateBus.videoQuality
        )
        if (started) {
            isRecording = true
            recordingSeconds = 0
            OverlayStateBus.updateRecording(true, 0)
            updateBubbleAppearance()
            mainHandler.postDelayed(timerRunnable, 1000L)
            Toast.makeText(this, "Screen recording started", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording() {
        if (!isRecording) return
        isRecording = false
        mainHandler.removeCallbacks(timerRunnable)
        val savedName = captureManager.stopRecordingIfActive()
        recordingSeconds = 0
        OverlayStateBus.updateRecording(false, 0)
        updateBubbleAppearance()
        if (savedName != null) {
            Toast.makeText(this, "Recording saved: $savedName", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateBubbleAppearance() {
        val bubble = bubbleView ?: return
        val icon = bubbleIcon ?: return
        val timer = bubbleTimerText ?: return

        bubble.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (isRecording) {
                setColor(Color.parseColor("#FFDC2626"))
                setStroke(dpToPx(2), Color.WHITE)
            } else {
                setColor(Color.parseColor("#FF1E293B"))
                setStroke(dpToPx(2), Color.parseColor("#FF38BDF8"))
            }
        }

        if (isRecording) {
            icon.visibility = View.GONE
            timer.visibility = View.VISIBLE
            val mins = recordingSeconds / 60
            val secs = recordingSeconds % 60
            timer.text = String.format("%02d:%02d", mins, secs)
            recordMenuLabel?.text = "Stop"
            recordMenuIcon?.setColorFilter(Color.parseColor("#FFFACC15"))
        } else {
            icon.visibility = View.VISIBLE
            timer.visibility = View.GONE
            recordMenuLabel?.text = "Record"
            recordMenuIcon?.setColorFilter(Color.parseColor("#FFEF4444"))
        }
    }

    private fun removeOverlay() {
        overlayRoot?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayRoot = null
    }

    private fun stopServiceCleanly() {
        if (isRecording) {
            stopRecording()
        }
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
            description = "Shown while the floating capture icon is active on screen"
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
            .setContentText("Tap the floating icon to take a screenshot or record")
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
}
