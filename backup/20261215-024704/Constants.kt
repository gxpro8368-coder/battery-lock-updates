package com.example.batterylockpro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat

class CoreService : Service() {

    companion object {
        private const val TAG = "CoreService"
        private const val CHANNEL_ID = "battery_lock_channel"
        private const val NOTIFICATION_ID = 888
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let { FeatureManager.get().handleBatteryIntent(it) }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> showLockIfEnabled()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat()

        FeatureManager.get().initialize(applicationContext)
        FeatureManager.get().onChargerConnected = { showLockIfEnabled() }
        FeatureManager.get().onCallIncoming = { showLockIfEnabled(it) }

        ContextCompat.registerReceiver(
            this, batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, screenFilter, ContextCompat.RECEIVER_NOT_EXPORTED)

        Log.d(TAG, "CoreService started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // لو إذن المكالمات اتاخد بعد تشغيل الخدمة، سجّل الـ receiver
        FeatureManager.get().initialize(applicationContext)
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        Log.d(TAG, "CoreService stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "خدمة الخلفية",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "خدمة Battery Lock PRO"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Battery Lock PRO")
            .setContentText("الخدمة تعمل في الخلفية")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setOngoing(true)
            .build()
    }

    private fun showLockIfEnabled(callerName: String? = null) {
        val enabled = Constants.getPrefs(this).getBoolean("lock_enabled", false)
        if (!enabled) return
        val i = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            if (!callerName.isNullOrBlank()) putExtra("EXTRA_CALLER_NAME", callerName)
        }
        try {
            startActivity(i)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch LockScreenActivity: ${e.message}")
        }
    }
}