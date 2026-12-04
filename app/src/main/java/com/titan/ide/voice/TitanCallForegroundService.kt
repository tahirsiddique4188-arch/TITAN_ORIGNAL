package com.titan.ide.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * TitanCallForegroundService v4.2 — Clean Media-Mode Live Voice Foreground Service
 *
 * - Keeps the live voice session alive in background / screen-off using
 *   FOREGROUND_SERVICE_TYPE_MICROPHONE | FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK + PARTIAL_WAKE_LOCK.
 * - Uses a normal CATEGORY_SERVICE notification (NO CallStyle / NO CATEGORY_CALL / NO Phone Call mode)
 *   so volume buttons always control normal Media Volume instead of Phone Call Volume.
 */
class TitanCallForegroundService : Service() {

    companion object {
        private const val TAG = "TitanVoiceService"
        const val CHANNEL_ID = "titan_live_voice_session_v4"
        const val NOTIFICATION_ID = 2026
        const val ACTION_START_CALL = "com.titan.action.START_CALL"
        const val ACTION_END_CALL = "com.titan.action.END_CALL"
        const val ACTION_TOGGLE_MUTE = "com.titan.action.TOGGLE_MUTE"
        const val ACTION_REFRESH_MUTE = "com.titan.action.REFRESH_MUTE"

        @Volatile
        var isCallServiceRunning: Boolean = false
            private set

        @Volatile
        private var callStartedAtMs: Long = 0L

        fun startCall(context: Context) {
            callStartedAtMs = System.currentTimeMillis()
            val intent = Intent(context, TitanCallForegroundService::class.java).apply {
                action = ACTION_START_CALL
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Throwable) {
                Log.e(TAG, "Error starting TitanCallForegroundService: ${e.message}")
            }
        }

        fun updateMuteState(context: Context) {
            if (!isCallServiceRunning) return
            val intent = Intent(context, TitanCallForegroundService::class.java).apply {
                action = ACTION_REFRESH_MUTE
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {}
        }

        fun endCall(context: Context) {
            val intent = Intent(context, TitanCallForegroundService::class.java).apply {
                action = ACTION_END_CALL
            }
            try {
                context.startService(intent)
            } catch (e: Throwable) {
                Log.e(TAG, "Error ending TitanCallForegroundService: ${e.message}")
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Titan:LiveVoiceWakeLock")?.apply {
            setReferenceCounted(false)
            try {
                acquire()
            } catch (_: Throwable) {}
        }
        isCallServiceRunning = true
        Log.i(TAG, "TitanCallForegroundService created (Normal Media Mode — zero Phone Call hijacking)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_END_CALL -> {
                terminateCallService()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                try {
                    TitanLiveCallEngine.toggleMute()
                } catch (_: Throwable) {}
                refreshNotificationSafely()
                return START_STICKY
            }
            ACTION_REFRESH_MUTE -> {
                refreshNotificationSafely()
                return START_STICKY
            }
            else -> {
                if (callStartedAtMs == 0L) callStartedAtMs = System.currentTimeMillis()
                try {
                    val notification = buildLiveVoiceNotification()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                        )
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "Safe startForeground fallback: ${e.message}")
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun refreshNotificationSafely() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildLiveVoiceNotification())
        } catch (_: Throwable) {}
    }

    private fun buildLiveVoiceNotification(): Notification {
        val appIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val appPendingIntent = PendingIntent.getActivity(
            this,
            0,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TitanCallForegroundService::class.java).apply {
            action = ACTION_END_CALL
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, TitanCallForegroundService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePendingIntent = PendingIntent.getService(
            this,
            2,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isMuted = TitanLiveCallEngine.isMuted.value
        val muteLabel = if (isMuted) "Unmute" else "Mute"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Titan Live Voice")
            .setContentText(if (isMuted) "Microphone muted" else "Listening continuously...")
            .setSmallIcon(R.drawable.ic_titan_logo)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_lock_silent_mode,
                    muteLabel,
                    mutePendingIntent
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Stop",
                    stopPendingIntent
                ).build()
            )
            .setOngoing(true)
            .setUsesChronometer(true)
            .setWhen(callStartedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis())
            .setContentIntent(appPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Titan Live Voice",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active Titan continuous live voice session"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    private fun terminateCallService() {
        isCallServiceRunning = false
        callStartedAtMs = 0L
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {}
        wakeLock = null

        try {
            (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {}

        try {
            TitanLiveCallEngine.endLiveCall()
        } catch (_: Throwable) {}

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {}
        stopSelf()
        Log.i(TAG, "TitanCallForegroundService terminated cleanly")
    }

    override fun onDestroy() {
        isCallServiceRunning = false
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {}
        wakeLock = null
        super.onDestroy()
    }
}
