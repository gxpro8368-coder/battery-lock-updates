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
import androidx.core.content.ContextCompat

class LockScreenService : Service() {
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { FeatureManager.get().handleBatteryIntent(intent) }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_USER_PRESENT) showLockIfEnabled()
        }
    }

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("LockScreenService", "created")
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(888, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(888, notification)

        FeatureManager.get().initialize(applicationContext)
        FeatureManager.get().onChargerConnected = { ChargeLineOverlay.show(applicationContext); showLockIfEnabled() }
        FeatureManager.get().onCallIncoming = { caller -> showLockIfEnabled(caller) }

        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
        ContextCompat.registerReceiver(this, screenReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun showLockIfEnabled(callerName: String? = null) {
        if (!Constants.getPrefs(this).getBoolean("lock_enabled", false)) return
        val i = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!callerName.isNullOrBlank()) putExtra("EXTRA_CALLER_NAME", callerName)
        }
        startActivity(i)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // لو إذن المكالمات اتاخد بعد تشغيل الخدمة، سجّل الـ receiver
        FeatureManager.get().initialize(applicationContext)
        return START_STICKY
    }
    override fun onDestroy() {
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("battery_lock_channel", "خدمة الخلفية", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "battery_lock_channel")
                else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Battery Lock PRO").setContentText("الخدمة تعمل في الخلفية")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging).setOngoing(true).build()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        android.util.Log.d("BootReceiver", "got ${intent.action}")
        if (intent.action == "com.example.batterylockpro.TEST_LINE") { ChargeLineOverlay.show(context); return }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON" ||
            intent.action == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            // الخدمة لازم تشتغل دايمًا علشان الإعلانات؛ lock_enabled بيتحكم في شاشة القفل بس
            ContextCompat.startForegroundService(context, Intent(context, LockScreenService::class.java))
        }
    }
}