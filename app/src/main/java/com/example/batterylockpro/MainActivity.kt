package com.example.batterylockpro

import android.Manifest
import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var isLockEnabled = false
    private var themeColor = Constants.DEFAULT_ACCENT
    private var themeDual = false
    private var themeBlack = false
    private var appliedThemeColor = -1
    private var appliedThemeDual = false
    private var appliedThemeBlack = false
    private var batteryLevel = 0
    private var ramText = "—"

    private lateinit var switchLock: Switch
    private lateinit var statBattery: TextView
    private lateinit var statRam: TextView
    private var updateMenuView: LinearLayout? = null

    private val handler = Handler(Looper.getMainLooper())
    private val updater = object : Runnable {
        override fun run() { updateStats(); handler.postDelayed(this, 10_000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SetupActivity.maybeLaunch(this)
        FeatureManager.get().initialize(applicationContext)
        buildUi()
        requestRuntimePermissions()
        autoRequestSpecialPermissions()
        requestCallScreeningRole()
    }

    override fun onResume() {
        super.onResume()
        loadSettings()
        if (appliedThemeColor != -1 && (appliedThemeColor != themeColor || appliedThemeDual != themeDual || appliedThemeBlack != themeBlack)) {
            appliedThemeColor = themeColor
            appliedThemeDual = themeDual
            appliedThemeBlack = themeBlack
            recreate()
            return
        }
        appliedThemeColor = themeColor
        appliedThemeDual = themeDual
        appliedThemeBlack = themeBlack
        updateStats()
        checkForUpdateOncePerDay()
        handler.removeCallbacks(updater)
        handler.post(updater)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(updater)
    }

    private fun loadSettings() {
        val p = Constants.getPrefs(this)
        isLockEnabled = p.getBoolean("lock_enabled", false)
        themeColor = p.getInt("theme_color", Constants.DEFAULT_ACCENT)
        themeDual = p.getBoolean("theme_dual", false)
        themeBlack = p.getBoolean("theme_black", false)
        if (::switchLock.isInitialized) switchLock.isChecked = isLockEnabled
    }

    private fun checkForUpdateOncePerDay() {
        val now = System.currentTimeMillis()
        val prefs = Constants.getPrefs(this)
        val lastCheck = prefs.getLong("update_last_check", 0L)
        if (now - lastCheck < 24L * 60L * 60L * 1000L) return
        prefs.edit().putLong("update_last_check", now).apply()
        UpdateManager.checkForUpdate(this, object : UpdateManager.Listener {
            override fun onUpdateAvailable(versionName: String) {
                updateMenuView?.visibility = android.view.View.VISIBLE
            }
            override fun onNoUpdate() {
                updateMenuView?.visibility = android.view.View.GONE
            }
            override fun onError(message: String) {}
            override fun onDownloadProgress(percent: Int) {}
            override fun onDownloadComplete() {}
        })
    }

    private fun updateStats() {
        try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            batteryLevel = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        } catch (_: Exception) {}
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            val used = (mi.totalMem - mi.availMem) / (1024.0 * 1024.0 * 1024.0)
            val total = mi.totalMem / (1024.0 * 1024.0 * 1024.0)
            ramText = String.format(Locale.US, "%.1f / %.1f GB", used, total)
        } catch (_: Exception) {}
        if (::statBattery.isInitialized) statBattery.text = "${Constants.formatDigits(batteryLevel.toString(), true)}%"
        if (::statRam.isInitialized) statRam.text = ramText
    }

    private fun buildUi() {
        val p = Constants.getPrefs(this)
        themeColor = p.getInt("theme_color", Constants.DEFAULT_ACCENT)
        themeDual = p.getBoolean("theme_dual", false)
        themeBlack = p.getBoolean("theme_black", false)

        val bg = if (themeBlack || themeDual) Color.BLACK else Color.parseColor("#0A0A0C")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(bg, (themeColor and 0x00FFFFFF) or 0x12000000, bg))
            setPadding(dp(28), dp(64), dp(28), dp(32))
        }

        root.addView(TextView(this).apply {
            text = "Battery Lock"
            textSize = 32f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            letterSpacing = 0.02f
        })
        root.addView(TextView(this).apply {
            text = "P R O"
            textSize = 11f
            setTextColor(themeColor)
            letterSpacing = 0.4f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(4), 0, dp(32))
        })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        list.addView(sectionLabel("STATUS"))
        val b = statCard("البطارية", "0%", "🔋", themeColor); statBattery = b.second
        list.addView(b.first)
        val r = statCard("الذاكرة", ramText, "🧠", themeColor); statRam = r.second
        list.addView(r.first, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        list.addView(sectionLabel("CONTROL", dp(28)))
        val lockCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            background = Constants.glassDrawable(18, 0x0AFFFFFF, 0x14FFFFFF, 2)
        }
        lockCard.addView(TextView(this).apply {
            text = "شاشة القفل"
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        switchLock = Switch(this).apply {
            isChecked = isLockEnabled
            setOnCheckedChangeListener { _, checked -> toggleLock(checked) }
        }
        lockCard.addView(switchLock)
        list.addView(lockCard)
        list.addView(TextView(this).apply {
            text = "عند التفعيل تعمل الخدمة تلقائياً وتظهر شاشة القفل عند الفتح أو الشحن أو المكالمات."
            textSize = 11f
            setTextColor(0x70FFFFFF)
            setPadding(dp(6), dp(12), dp(6), 0)
            setLineSpacing(0f, 1.5f)
        })

        list.addView(sectionLabel("SETTINGS", dp(28)))
        list.addView(menuButton("الشاشة السحرية", "✨", themeColor) {
            startActivity(Intent(this, MagicActivity::class.java))
        })
        updateMenuView = menuButton("تحديث جديد متاح", "⬇️", themeColor) {
            updateMenuView?.visibility = android.view.View.GONE
            UpdateManager.checkAndOfferUpdate(this)
        }.apply {
            visibility = if (Constants.getPrefs(this@MainActivity).getBoolean("update_available", false))
                android.view.View.VISIBLE else android.view.View.GONE
        }
        list.addView(updateMenuView, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        list.addView(menuButton("سياسة الخصوصية", "🛡️", themeColor) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        list.addView(Space(this), LinearLayout.LayoutParams(1, dp(40)))
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun sectionLabel(text: String, topMargin: Int = 0): TextView = TextView(this).apply {
        this.text = text
        textSize = 10f
        setTextColor(0x66FFFFFF)
        letterSpacing = 0.32f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(4), 0, 0, dp(12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { this.topMargin = topMargin }
    }

    private fun statCard(title: String, value: String, icon: String, color: Int): Pair<LinearLayout, TextView> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(22))
            background = Constants.glassDrawable(18, 0x0AFFFFFF, 0x14FFFFFF, 2)
        }
        val iconHolder = TextView(this).apply {
            text = icon; textSize = 20f; gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = Constants.glassDrawable(50, (color and 0x00FFFFFF) or 0x22000000, (color and 0x00FFFFFF) or 0x44000000, 2)
        }
        card.addView(iconHolder)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), 0, 0, 0)
        }
        col.addView(TextView(this).apply {
            text = title; textSize = 12f; setTextColor(0x8AFFFFFF.toInt())
            letterSpacing = 0.06f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        val v = TextView(this).apply {
            text = value; textSize = 24f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setPadding(0, dp(2), 0, 0)
        }
        col.addView(v)
        card.addView(col)
        return Pair(card, v)
    }

    private fun menuButton(title: String, icon: String, color: Int, onClick: () -> Unit): LinearLayout {
        val btn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(22))
            background = Constants.glassDrawable(18, 0x0AFFFFFF, 0x14FFFFFF, 2)
            setOnClickListener { onClick() }
        }
        btn.addView(TextView(this).apply { text = icon; textSize = 18f; setPadding(0, 0, dp(18), 0) })
        btn.addView(TextView(this).apply {
            text = title; textSize = 15f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        btn.addView(TextView(this).apply { text = "›"; textSize = 22f; setTextColor(0x55FFFFFF) })
        return btn
    }

    private fun toggleLock(value: Boolean) {
        if (value) autoRequestSpecialPermissions()
        Constants.getPrefs(this).edit().putBoolean("lock_enabled", value).apply()
        if (value) {
            ContextCompat.startForegroundService(this, Intent(this, LockScreenService::class.java))
            Toast.makeText(this, "تم التفعيل ✓", Toast.LENGTH_SHORT).show()
        } else {
            stopService(Intent(this, LockScreenService::class.java))
            Toast.makeText(this, "تم الإيقاف", Toast.LENGTH_SHORT).show()
        }
        isLockEnabled = value
    }

    private fun autoRequestSpecialPermissions() {
        if (!Settings.canDrawOverlays(this)) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                @Suppress("BatteryLife")
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        } catch (_: Exception) {}
    }

    private fun requestCallScreeningRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return
                if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    val intent = rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    startActivityForResult(intent, 555)
                }
            } catch (_: Exception) {}
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 555) {
            FeatureManager.get().initialize(applicationContext)
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            perms.add(Manifest.permission.READ_PHONE_STATE)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED)
            perms.add(Manifest.permission.READ_CALL_LOG)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            perms.add(Manifest.permission.READ_CONTACTS)
        if (perms.isNotEmpty()) ActivityCompat.requestPermissions(this, perms.toTypedArray(), 100)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        FeatureManager.get().initialize(applicationContext)
    }

    private fun dp(v: Int): Int = Constants.dp(this, v)
}