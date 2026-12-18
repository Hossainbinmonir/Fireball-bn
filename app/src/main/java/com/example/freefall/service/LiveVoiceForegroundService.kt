package com.example.freefall.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.freefall.MainActivity
import com.example.freefall.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service keeping Live Voice active with `foregroundServiceType="microphone"`
 * when switching to other apps, updating the ongoing notification and hosting the fallback
 * `TYPE_APPLICATION_OVERLAY` bubble when Accessibility Control is not enabled.
 */
class LiveVoiceForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var overlayBubble: FloatingBubbleOverlay? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_LIVE) {
            LiveBubbleBus.onStopLive?.invoke()
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val initialState = LiveBubbleBus.state.value
        val notification = buildNotification(initialState)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }

        if (collectJob == null) {
            collectJob = serviceScope.launch {
                combine(
                    LiveBubbleBus.state,
                    FreefallAccessibilityService.isConnected
                ) { state, accConnected -> state to accConnected }
                    .collect { (state, accConnected) ->
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIFICATION_ID, buildNotification(state))

                        val canUseOverlay = !accConnected &&
                            FreefallAccessibilityService.current() == null &&
                            Settings.canDrawOverlays(this@LiveVoiceForegroundService)

                        if (state.visible && canUseOverlay) {
                            val bubble = overlayBubble ?: FloatingBubbleOverlay(
                                this@LiveVoiceForegroundService,
                                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            ).also { overlayBubble = it }
                            bubble.showOrUpdate(state)
                        } else {
                            overlayBubble?.hide()
                        }

                        if (!state.visible) {
                            stopSelfCleanly()
                        }
                    }
            }
        } else if (intent?.action == ACTION_REFRESH_OVERLAY) {
            val state = LiveBubbleBus.state.value
            val canUseOverlay = FreefallAccessibilityService.current() == null &&
                Settings.canDrawOverlays(this)
            if (state.visible && canUseOverlay) {
                val bubble = overlayBubble ?: FloatingBubbleOverlay(
                    this,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                ).also { overlayBubble = it }
                bubble.showOrUpdate(state)
            }
        }

        return START_NOT_STICKY
    }

    private fun stopSelfCleanly() {
        overlayBubble?.hide()
        overlayBubble = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Freefall Live Voice",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows active Skydive Live Voice listening and reply status"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(state: LiveBubbleState): Notification {
        val bn = state.isBengali
        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, LiveVoiceForegroundService::class.java).apply {
                action = ACTION_STOP_LIVE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (bn) "ফ্রিফল স্কাইডাইভ লাইভ চালু" else "Freefall Skydive Live Active"
        val status = state.statusLabel.ifBlank { if (bn) "শুনছি…" else "Listening…" }
        val text = if (state.detailText.isNotBlank()) "$status · ${state.detailText}" else status
        val stopLabel = if (bn) "লাইভ বন্ধ করুন" else "Stop Live"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_bubble_stop, stopLabel, stopIntent)
            .build()
    }

    override fun onDestroy() {
        collectJob?.cancel()
        overlayBubble?.hide()
        overlayBubble = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "freefall_live_voice"
        private const val NOTIFICATION_ID = 4401
        const val ACTION_START = "com.example.freefall.action.START_LIVE"
        const val ACTION_STOP_LIVE = "com.example.freefall.action.STOP_LIVE"
        const val ACTION_REFRESH_OVERLAY = "com.example.freefall.action.REFRESH_OVERLAY"

        fun start(context: Context) {
            val intent = Intent(context, LiveVoiceForegroundService::class.java).apply {
                action = ACTION_START
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun refreshOverlay(context: Context) {
            if (!LiveBubbleBus.state.value.visible) return
            val intent = Intent(context, LiveVoiceForegroundService::class.java).apply {
                action = ACTION_REFRESH_OVERLAY
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, LiveVoiceForegroundService::class.java))
            }
        }
    }
}
