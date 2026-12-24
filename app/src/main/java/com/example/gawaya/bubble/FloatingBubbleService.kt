package com.example.gawaya.bubble

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.gawaya.GawayaApp
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.ui.createLocalizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Optional floating quick-save bubble overlay.
 * Off by default; snaps to screen edge, closes when dragged down to dismiss area,
 * and saves the clipboard link/text on tap.
 */
class FloatingBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var dismissView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var localizedContext: Context? = null

    private fun uiContext(): Context = localizedContext ?: this

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        // Start foreground immediately using default (Arabic) resources, then refresh with saved pref
        localizedContext = createLocalizedContext(this, AppLanguage.AR)
        startForegroundSafe()
        setupViews()
        serviceScope.launch {
            val lang = (application as? GawayaApp)?.repository?.preferences?.getOnce()?.language ?: AppLanguage.AR
            localizedContext = createLocalizedContext(this@FloatingBubbleService, lang)
            (dismissView as? TextView)?.text = uiContext().getString(R.string.bubble_dismiss_label)
            bubbleView?.contentDescription = uiContext().getString(R.string.bubble_title)
        }
    }

    private fun startForegroundSafe() {
        val manager = getSystemService(NotificationManager::class.java)
        val channelId = com.example.gawaya.reminders.ReminderScheduler.BUBBLE_CHANNEL_ID
        val ui = uiContext()
        com.example.gawaya.reminders.ReminderScheduler.ensureNotificationChannel(ui)
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_gawaya_mark)
            .setColor(com.example.gawaya.reminders.ReminderScheduler.BRAND_COLOR)
            .setContentTitle(ui.getString(R.string.app_name))
            .setContentText(ui.getString(R.string.bubble_notification_text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(9401, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(9401, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupViews() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        windowManager = wm
        val density = resources.displayMetrics.density
        val sizePx = (52 * density).toInt()
        val padPx = (14 * density).toInt()

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_gawaya_mark)
            setPadding(padPx, padPx, padPx, padPx)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3D4B2F"))
            }
            contentDescription = uiContext().getString(R.string.bubble_title)
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
        }
        bubbleParams = params
        bubbleView = icon

        // Bottom dismiss label shown only while dragging
        val dismissLabel = TextView(this).apply {
            text = uiContext().getString(R.string.bubble_dismiss_label)
            setTextColor(Color.parseColor("#F6F3EC"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12 * density
                setColor(Color.parseColor("#9B3B2B"))
            }
            visibility = View.GONE
        }
        val dismissParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (40 * density).toInt()
        }
        dismissView = dismissLabel

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        icon.setOnTouchListener { _, event ->
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                        dismissLabel.visibility = View.VISIBLE
                    }
                    params.x = (initialX + dx).coerceIn(0, screenW - sizePx)
                    params.y = (initialY + dy).coerceIn(0, screenH - sizePx)
                    wm.updateViewLayout(icon, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    dismissLabel.visibility = View.GONE
                    if (!moved) {
                        captureClipboardNow()
                    } else if (event.rawY > screenH * 0.84f) {
                        // Dragged to bottom dismiss area
                        serviceScope.launch {
                            (application as? GawayaApp)?.repository?.preferences?.setBubbleEnabled(false)
                            stopSelf()
                        }
                    } else {
                        // Snap to nearest horizontal screen edge
                        val targetX = if (params.x + sizePx / 2 < screenW / 2) {
                            (10 * density).toInt()
                        } else {
                            screenW - sizePx - (10 * density).toInt()
                        }
                        params.x = targetX
                        runCatching { wm.updateViewLayout(icon, params) }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(dismissLabel, dismissParams)
            wm.addView(icon, params)
        }.onFailure {
            stopSelf()
        }
    }

    private fun captureClipboardNow() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()

        if (clipText.isBlank()) {
            Toast.makeText(uiContext(), uiContext().getString(R.string.bubble_empty_toast), Toast.LENGTH_SHORT).show()
            return
        }

        serviceScope.launch {
            val repo = (application as? GawayaApp)?.repository ?: return@launch
            val lang = repo.preferences.getOnce().language
            val ui = createLocalizedContext(this@FloatingBubbleService, lang)
            repo.saveTextOrLink(rawText = clipText)
            Toast.makeText(
                ui,
                ui.getString(R.string.bubble_saved_toast),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bubbleView?.let { runCatching { windowManager?.removeView(it) } }
        dismissView?.let { runCatching { windowManager?.removeView(it) } }
        serviceScope.cancel()
    }

    companion object {
        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBubbleService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBubbleService::class.java))
        }
    }
}
