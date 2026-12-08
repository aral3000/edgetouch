package id.edgetouch.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class EdgeTouchService : AccessibilityService() {

    companion object {
        private const val CHANNEL_ID = "edgetouch_keepalive"
        private const val NOTIF_ID = 1

        @Volatile
        var instance: EdgeTouchService? = null
            private set
    }

    private lateinit var windowManager: WindowManager
    private lateinit var audioManager: AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: EdgeOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        startKeepAliveForeground()
        RustBridge.ensureInit(this)
        RustBridge.nativeSetExpanded(false)

        windowManager = getSystemService(WindowManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)

        overlayView?.let { old ->
            runCatching { windowManager.removeView(old) }
        }

        val view = EdgeOverlayView(
            context = this,
            onExpandRequested = {
                RustBridge.nativeSetExpanded(true)
                syncOverlayLayout()
            },
            onCollapseRequested = {
                RustBridge.nativeSetExpanded(false)
                syncOverlayLayout()
            },
            onActionSelected = { actionId ->
                executeAction(actionId)
            }
        )

        val cfg = RustBridge.getConfig()
        val params = WindowManager.LayoutParams(
            view.handleWindowWidthPx,
            view.handleWindowHeightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = gravityForSide(cfg.side)
            x = 0
            y = RustBridge.nativeComputeWindowY(
                usableScreenHeight(),
                view.handleWindowHeightPx,
                view.stripWindowHeightPx
            )
        }

        view.applyState(cfg)
        overlayView = view
        layoutParams = params
        windowManager.addView(view, params)
    }

    fun onConfigUpdated() {
        mainHandler.post { syncOverlayLayout() }
    }

    private fun syncOverlayLayout() {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val cfg = RustBridge.getConfig()

        view.applyState(cfg)
        params.width = if (cfg.isExpanded) view.stripWindowWidthPx else view.handleWindowWidthPx
        params.height = if (cfg.isExpanded) view.stripWindowHeightPx else view.handleWindowHeightPx
        params.gravity = gravityForSide(cfg.side)
        params.y = RustBridge.nativeComputeWindowY(
            usableScreenHeight(),
            view.handleWindowHeightPx,
            view.stripWindowHeightPx
        )

        if (view.isAttachedToWindow) {
            windowManager.updateViewLayout(view, params)
        }
    }

    private fun executeAction(actionId: Int) {
        val packed = RustBridge.nativeOnActionClick(actionId)
        if (packed < 0) return

        val actualAction = packed and 0xFF
        val delayMs = (packed ushr 8).toLong()

        syncOverlayLayout()

        when (actualAction) {
            0 -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            1 -> triggerScreenshot(delayMs)
            2 -> audioManager.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_RAISE,
                AudioManager.USE_DEFAULT_STREAM_TYPE,
                AudioManager.FLAG_SHOW_UI
            )
            3 -> audioManager.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_LOWER,
                AudioManager.USE_DEFAULT_STREAM_TYPE,
                AudioManager.FLAG_SHOW_UI
            )
            4 -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        }
    }

    private fun triggerScreenshot(delayMs: Long) {
        val view = overlayView
        view?.visibility = View.INVISIBLE
        mainHandler.postDelayed({
            val ok = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            mainHandler.postDelayed({
                overlayView?.visibility = View.VISIBLE
                if (!ok) {
                    Toast.makeText(
                        this,
                        "Tunggu sebentar sebelum screenshot lagi",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }, 200L)
        }, delayMs)
    }

    @SuppressLint("RtlHardcoded")
    private fun gravityForSide(side: Int): Int =
        Gravity.TOP or if (side == 0) Gravity.LEFT else Gravity.RIGHT

    private fun usableScreenHeight(): Int {
        val metrics = windowManager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        return (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncOverlayLayout()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: accessibilityEventTypes is empty.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    private fun startKeepAliveForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "EdgeTouch Aktif",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("EdgeTouch aktif")
            .setContentText("Garis tepi siap digunakan")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
        startForeground(NOTIF_ID, notif)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        layoutParams = null
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }
}
