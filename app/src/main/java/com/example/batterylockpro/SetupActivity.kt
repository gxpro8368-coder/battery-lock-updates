package com.example.batterylockpro

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * شاشة التجهيز الأولى: بتوجّه المستخدم لتفعيل كل اللي التطبيق محتاجه
 * عشان يشتغل تلقائي بعد تشغيل الجهاز.
 *
 * الاستدعاء:
 *   SetupActivity.maybeLaunch(this)   // أول مرة بس
 *   SetupActivity.open(this)          // من زرار في الإعدادات
 */
class SetupActivity : AppCompatActivity() {

    companion object {
        private const val REQ_NOTIF = 101
        private const val KEY_DONE = "setup_done"
        private const val KEY_AUTOSTART = "setup_autostart_done"
        private const val KEY_NOTIF_ASKED = "setup_notif_asked"

        fun isDone(ctx: Context): Boolean =
            Constants.getPrefs(ctx).getBoolean(KEY_DONE, false)

        fun maybeLaunch(ctx: Context) {
            if (!isDone(ctx)) open(ctx)
        }

        fun open(ctx: Context) {
            val i = Intent(ctx, SetupActivity::class.java)
            if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }
    }

    // شاشات التشغيل التلقائي المعروفة حسب الشركة (محاولة بالترتيب، وأي واحدة مش موجودة بتتخطّى)
    private val autostartTargets = listOf(
        "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity",
        "com.itel.autobootmanager" to "com.itel.autobootmanager.activity.AutoBootMgrActivity",
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.powersaver.PowerSaverSettings",
        "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
    )

    private lateinit var overlayStatus: TextView
    private lateinit var batteryStatus: TextView
    private lateinit var notifStatus: TextView
    private lateinit var autostartStatus: TextView

    private val prefs get() = Constants.getPrefs(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ───────────────────────── الواجهة ─────────────────────────

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 48.dp(), 20.dp(), 32.dp())
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        root.addView(TextView(this).apply {
            text = "تجهيز التطبيق"
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
        root.addView(TextView(this).apply {
            text = "عشان تظهر شاشة الشحن وتشتغل تلقائياً بعد تشغيل الجهاز، فعّل الخطوات التالية:"
            textSize = 13f
            setTextColor(0x99FFFFFF.toInt())
            setPadding(0, 8.dp(), 0, 20.dp())
        })

        // 1) الظهور فوق التطبيقات
        val (s1, c1) = card(root, "الظهور فوق التطبيقات",
            "مطلوب لعرض شاشة الشحن وخط الشحن فوق أي تطبيق.")
        overlayStatus = s1
        c1.addView(btn("فتح الإعداد", true) { openOverlaySettings() }, btnParams())

        // 2) استثناء البطارية
        val (s2, c2) = card(root, "استثناء من توفير البطارية",
            "يمنع النظام من إيقاف خدمة التطبيق في الخلفية.")
        batteryStatus = s2
        c2.addView(btn("فتح الإعداد", true) { requestBatteryExemption() }, btnParams())

        // 3) الإشعارات (أندرويد 13+)
        val (s3, c3) = card(root, "الإشعارات",
            "مطلوب لإشعار الخدمة الدائم (أندرويد 13 وأحدث).")
        notifStatus = s3
        if (Build.VERSION.SDK_INT >= 33) {
            c3.addView(btn("السماح بالإشعارات", true) { requestNotifications() }, btnParams())
        }

        // 4) التشغيل التلقائي
        val (s4, c4) = card(root, "التشغيل التلقائي",
            "فعّل التطبيق في قائمة التشغيل التلقائي ليبدأ بعد إعادة تشغيل الجهاز. " +
            "في أجهزة Infinix وTecno وXiaomi وOppo وVivo وغيرها هذا الخيار منفصل عن إعدادات أندرويد " +
            "(مثلاً في تطبيق Phone Master أو Security). افتح التطبيق مرة بعد تثبيته؛ وإذا أوقفته إجباريًا " +
            "من إعدادات النظام، افتحه يدويًا مرة أخرى للسماح بتشغيله بعد الإقلاع.")
        autostartStatus = s4
        c4.addView(btn("فتح إعدادات التشغيل التلقائي", true) { openAutostartSettings() }, btnParams())
        c4.addView(btn("فعّلته ✓", false) {
            prefs.edit().putBoolean(KEY_AUTOSTART, true).apply()
            refresh()
        }, btnParams())

        root.addView(btn("متابعة", true) {
            prefs.edit().putBoolean(KEY_DONE, true).apply()
            startActivity(Intent(this, BrandIntroActivity::class.java))
            finish()
        }, LinearLayout.LayoutParams(-1, 50.dp()).apply { topMargin = 8.dp() })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0A0C"))
            isFillViewport = true
            addView(root)
        })
    }

    private fun card(parent: LinearLayout, title: String, desc: String): Pair<TextView, LinearLayout> {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp(), 16.dp(), 18.dp(), 16.dp())
            background = roundBg(0x14FFFFFF, 0x1AFFFFFF, 18)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val status = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        head.addView(status)
        c.addView(head)
        c.addView(TextView(this).apply {
            text = desc
            textSize = 12.5f
            setTextColor(0x99FFFFFF.toInt())
            setPadding(0, 8.dp(), 0, 6.dp())
        })
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12.dp() })
        return Pair(status, c)
    }

    private fun btn(label: String, primary: Boolean, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(if (primary) Color.parseColor("#0A0A0C") else Color.WHITE)
        background = roundBg(if (primary) Constants.DEFAULT_ACCENT else 0x22FFFFFF, 0, 12)
        setOnClickListener { onClick() }
    }

    private fun btnParams() = LinearLayout.LayoutParams(-1, 44.dp()).apply { topMargin = 6.dp() }

    private fun roundBg(fill: Int, stroke: Int, radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp * resources.displayMetrics.density
        setColor(fill)
        if (stroke != 0) setStroke(2, stroke)
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    // ───────────────────────── الحالة ─────────────────────────

    private fun refresh() {
        setStatus(overlayStatus, hasOverlay())
        setStatus(batteryStatus, hasBatteryExemption())
        if (Build.VERSION.SDK_INT >= 33) setStatus(notifStatus, hasNotifications())
        else { notifStatus.text = "✓ غير مطلوب"; notifStatus.setTextColor(Color.parseColor("#6FCF97")) }
        setStatus(autostartStatus, prefs.getBoolean(KEY_AUTOSTART, false), pendingText = "⚠ يدوي")
    }

    private fun setStatus(tv: TextView, ok: Boolean, pendingText: String = "⚠ مطلوب") {
        tv.text = if (ok) "✓ تم" else pendingText
        tv.setTextColor(Color.parseColor(if (ok) "#6FCF97" else "#F2C94C"))
    }

    private fun hasOverlay() = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)

    private fun hasBatteryExemption(): Boolean {
        if (Build.VERSION.SDK_INT < 23) return true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun hasNotifications() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    // ───────────────────────── الإجراءات ─────────────────────────

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: Exception) { openAppDetails() }
    }

    private fun requestBatteryExemption() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) { openAppDetails() }
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        if (prefs.getBoolean(KEY_NOTIF_ASKED, false)) {
            // اتطلب قبل كده (غالباً اترفض) → نفتح إعدادات الإشعارات
            try {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            } catch (_: Exception) { openAppDetails() }
        } else {
            prefs.edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private fun openAutostartSettings() {
        for ((pkg, cls) in autostartTargets) {
            try {
                startActivity(Intent().setComponent(ComponentName(pkg, cls)))
                return
            } catch (_: Exception) { /* مش موجودة على الجهاز ده → التالية */ }
        }
        Toast.makeText(this,
            "ابحث عن «التشغيل التلقائي / Autostart» في إعدادات التطبيق أو في تطبيق أمان الجهاز (مثل Phone Master)",
            Toast.LENGTH_LONG).show()
        openAppDetails()
    }

    private fun openAppDetails() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {}
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) refresh()
    }
}