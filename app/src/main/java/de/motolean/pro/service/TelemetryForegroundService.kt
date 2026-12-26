package de.motolean.pro.service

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
import android.os.PowerManager
import de.motolean.pro.MotoLeanApp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import de.motolean.pro.MainActivity
import de.motolean.pro.R

class TelemetryForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        (application as MotoLeanApp).telemetryModel.onForegroundServiceStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE) {
            (application as MotoLeanApp).telemetryModel.pauseFromNotification()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val text = intent?.getStringExtra(EXTRA_STATUS_TEXT)
            ?: "Aufzeichnung läuft – Schräglage & GPS aktiv"
        val notification = buildNotification(text)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            val lock = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MotoLean:Recording").apply {
                    setReferenceCounted(false)
                    wakeLock = this
                }
            if (!lock.isHeld) lock.acquire()
            (application as MotoLeanApp).telemetryModel.onForegroundServiceReady()
        } catch (_: Exception) {
            (application as MotoLeanApp).telemetryModel.onForegroundServiceFailure()
            stopSelf()
        }
        // Never restart an orphaned notification after process death.
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = Intent(this, TelemetryForegroundService::class.java).apply { action = ACTION_PAUSE }
        val pause = PendingIntent.getService(this, 1, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("MotoLean Pro • Aufzeichnung aktiv")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification_lean)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .addAction(R.drawable.ic_notification_lean, "Pausieren", pause)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "motolean_recording_channel"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_START = "de.motolean.pro.action.START_REC"
        private const val ACTION_PAUSE = "de.motolean.pro.action.PAUSE_REC"
        private const val ACTION_STOP = "de.motolean.pro.action.STOP_REC"
        private const val EXTRA_STATUS_TEXT = "extra_status_text"

        fun start(context: Context, statusText: String = "Schräglage & GPS werden aufgezeichnet"): Boolean {
            val intent = Intent(context, TelemetryForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS_TEXT, statusText)
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TelemetryForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.stopService(intent)
            } catch (_: Throwable) {
            }
        }
    }
}
