package com.example.batterylockpro

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LockScreenActivity : AppCompatActivity() {
    private var themeColor = Constants.DEFAULT_ACCENT
    private var themeSecondary = 0
    private var themeDual = false
    private var themeBlack = false
    private var useArabicDigits = true
    private var use24h = false
    private var bgStyle = 0
    private var clockFont = "Oswald"
    private var slideText = "اسحب للأعلى للفتح"
    private var userName = "أهلاً بك"
    private var nameShimmer = true
    private var vibrateSwipe = true

    private var lastState = -1
    private var level = 100
    private var temp = 0.0
    private var volt = 0.0
    private var health = "جيدة"
    private var chargeMin = -1

    private lateinit var rootView: FrameLayout
    private lateinit var bgView: BreathingBackgroundView
    private lateinit var pulseView: TouchPulseView
    private lateinit var dateView: TextView
    private lateinit var timeView: TextView
    private lateinit var nameView: ShimmerTextView
    private lateinit var chargeRemainView: TextView
    private lateinit var widgetHolder: FrameLayout
    private lateinit var circleView: BatteryRingView
    private lateinit var tempValue: TextView
    private lateinit var voltValue: TextView
    private lateinit var healthValue: TextView
    private lateinit var callBanner: LinearLayout
    private lateinit var callerNameView: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() { updateTime(); handler.postDelayed(this, 1000) }
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { parseBattery(intent); updateUi() }
    }

    private var touchStartY = 0f
    private var touchStartTime = 0L

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::rootView.isInitialized && ::pulseView.isInitialized) {
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartY = ev.y
                    touchStartTime = System.currentTimeMillis()
                    pulseView.triggerPulse(ev.x, ev.y)
                }
                MotionEvent.ACTION_UP -> {
                    val delta = touchStartY - ev.y
                    val fromBottom = touchStartY > rootView.height * 0.55f
                    val quick = System.currentTimeMillis() - touchStartTime < 2000
                    if (fromBottom && delta > 80 && quick) {
                        unlockNow()
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun unlockNow() {
        if (vibrateSwipe) {
            try {
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION") v.vibrate(30)
                }
            } catch (_: Exception) {}
        }
        startActivity(Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
        finish()
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
        if (Constants.getPrefs(this).getBoolean("secure_screen", false)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        loadSettings()
        buildUi()
        updateTime()
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) parseBattery(sticky)
        updateUi()
        ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        handleIntent(intent) }
    private fun handleIntent(intent: Intent?) {
        val caller = intent?.getStringExtra("EXTRA_CALLER_NAME")
        if (!caller.isNullOrBlank()) showCallerBanner(caller) else hideCallerBanner()
    }
    override fun onResume() { super.onResume(); handler.post(clockRunnable); if (::bgView.isInitialized) bgView.resumeAnim(); if (::nameView.isInitialized && nameShimmer) nameView.resumeAnim() }
    override fun onPause() { super.onPause(); handler.removeCallbacks(clockRunnable); if (::bgView.isInitialized) bgView.pauseAnim(); if (::nameView.isInitialized) nameView.pauseAnim() }
    override fun onDestroy() { try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(screenOffReceiver) } catch (_: Exception) {}; super.onDestroy() }

    private fun loadSettings() {
        val p = Constants.getPrefs(this)
        userName = p.getString("user_name", "أهلاً بك") ?: "أهلاً بك"
        slideText = p.getString("slide_text", "اسحب للأعلى للفتح") ?: "اسحب للأعلى للفتح"
        themeColor = p.getInt("theme_color", Constants.DEFAULT_ACCENT)
        themeSecondary = p.getInt("theme_secondary", 0)
        themeDual = p.getBoolean("theme_dual", false)
        themeBlack = p.getBoolean("theme_black", false)
        useArabicDigits = p.getBoolean("use_arabic_digits", true)
        use24h = p.getBoolean("use_24h", false)
        bgStyle = p.getInt("bg_style", 0)
        clockFont = p.getString("clock_font", "Oswald") ?: "Oswald"
        nameShimmer = p.getBoolean("name_shimmer", true)
        vibrateSwipe = p.getBoolean("vibrate_swipe", true)
    }

    private fun buildUi() {
        rootView = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0A0A0C")) }

        bgView = BreathingBackgroundView(this).apply { accent = themeColor; secondary = themeSecondary; isDual = themeDual; isBlack = themeBlack; style = bgStyle }
        rootView.addView(bgView, FrameLayout.LayoutParams(-1, -1))

        pulseView = TouchPulseView(this).apply { accent = themeColor }
        rootView.addView(pulseView, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28.dp(), 60.dp(), 28.dp(), 110.dp())
        }

        dateView = TextView(this).apply {
            textSize = 13f
            setTextColor(0x7AFFFFFF)
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        content.addView(dateView)
        content.addView(Space(this), LinearLayout.LayoutParams(1, 0).apply { weight = 1f })

        timeView = TextView(this).apply {
            textSize = 96f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            letterSpacing = 0.01f
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            includeFontPadding = false
        }
        content.addView(timeView)

        nameView = ShimmerTextView(this).apply {
            text = userName; textSize = 20f; accent = themeColor; enabledShimmer = nameShimmer
        }
        content.addView(nameView, LinearLayout.LayoutParams(-2, -2).apply { topMargin = 6.dp() })

        chargeRemainView = TextView(this).apply {
            textSize = 11f
            setTextColor((themeColor and 0x00FFFFFF) or 0xCC000000.toInt())
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            visibility = View.GONE
        }
        content.addView(chargeRemainView, LinearLayout.LayoutParams(-2, -2).apply { topMargin = 10.dp() })

        content.addView(Space(this), LinearLayout.LayoutParams(1, 0).apply { weight = 1f })

        widgetHolder = FrameLayout(this)
        circleView = BatteryRingView(this).apply { accent = themeColor; secondary = themeSecondary; isDual = themeDual; isBlack = themeBlack }
        widgetHolder.addView(circleView, FrameLayout.LayoutParams(-1, -1))
        content.addView(widgetHolder, LinearLayout.LayoutParams(220.dp(), 220.dp()))

        // تم إخفاء كروت المعلومات (الحرارة والجهد والحالة)

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val (tChip, tVal) = makeInfoChip("🌡️", "0°", "الحرارة"); tempValue = tVal
        val (vChip, vVal) = makeInfoChip("⚡", "0V", "الجهد"); voltValue = vVal
        val (hChip, hVal) = makeInfoChip("🛡️", "جيدة", "الحالة"); healthValue = hVal
        infoRow.addView(tChip); infoRow.addView(vChip); infoRow.addView(hChip)
        // infoRow visible

        rootView.addView(content, FrameLayout.LayoutParams(-1, -1))

        callBanner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(40.dp(), 40.dp(), 40.dp(), 40.dp())
            background = roundRect(26, 0xEE15151D.toInt(), 0x22FFFFFF)
            visibility = View.GONE
        }
        callBanner.addView(TextView(this).apply { text = "📞"; textSize = 42f; gravity = Gravity.CENTER })
        callBanner.addView(TextView(this).apply {
            text = "مكالمة واردة"; textSize = 13f; setTextColor(themeColor); gravity = Gravity.CENTER
            letterSpacing = 0.14f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 10.dp(), 0, 8.dp())
        })
        callerNameView = TextView(this).apply {
            text = ""; textSize = 28f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); gravity = Gravity.CENTER
        }
        callBanner.addView(callerNameView)
        rootView.addView(callBanner, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = 32.dp(); rightMargin = 32.dp() })

        val bottomHint = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val muted = Constants.getPrefs(this).getBoolean("tts_muted", false)
        val muteBtn = TextView(this).apply {
            text = if (muted) "🔇" else "🔊"
            textSize = 15f; gravity = Gravity.CENTER
            setPadding(14.dp(), 8.dp(), 14.dp(), 8.dp())
            background = roundRect(100, 0x14FFFFFF, 0x28FFFFFF)
            alpha = if (muted) 0.4f else 1f
            setOnClickListener {
                val p = Constants.getPrefs(this@LockScreenActivity)
                val m = !p.getBoolean("tts_muted", false)
                p.edit().putBoolean("tts_muted", m).apply()
                this.text = if (m) "🔇" else "🔊"
                this.alpha = if (m) 0.4f else 1f
            }
        }
        // Muted button removed by user request

        val arrow = TextView(this).apply {
            text = "▲"; textSize = 16f; setTextColor(themeColor); gravity = Gravity.CENTER
            setPadding(0, 16.dp(), 0, 0)
        }
        bottomHint.addView(arrow)
        bottomHint.addView(TextView(this).apply {
            text = slideText; textSize = 11f; setTextColor(0x7AFFFFFF)
            letterSpacing = 0.12f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 6.dp(), 0, 0)
        })
        ValueAnimator.ofFloat(0f, -8f, 0f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { arrow.translationY = it.animatedValue as Float }
            start()
        }
        rootView.addView(bottomHint, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = 32.dp() })


        setContentView(rootView)
    }

    private fun makeInfoChip(icon: String, value: String, label: String): Pair<LinearLayout, TextView> {
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(14.dp(), 10.dp(), 14.dp(), 10.dp())
            background = roundRect(18, 0x14FFFFFF, 0x1AFFFFFF)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 5.dp(); rightMargin = 5.dp() }
        }
        chip.addView(TextView(this).apply { text = icon; textSize = 13f; gravity = Gravity.CENTER })
        val v = TextView(this).apply {
            text = value; textSize = 12f; setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, 6.dp(), 0, 2.dp())
        }
        chip.addView(v)
        chip.addView(TextView(this).apply {
            text = label; textSize = 8f; setTextColor(0x66FFFFFF); gravity = Gravity.CENTER; letterSpacing = 0.08f
        })
        return Pair(chip, v)
    }

    private fun showCallerBanner(name: String) { callerNameView.text = name; callBanner.visibility = View.VISIBLE; widgetHolder.visibility = View.INVISIBLE }
    private fun hideCallerBanner() { callBanner.visibility = View.GONE; widgetHolder.visibility = View.VISIBLE }

    private fun parseBattery(intent: Intent) {
        lastState = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        level = if (scale > 0) lvl * 100 / scale else lvl
        temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
        volt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000.0
        health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "جيدة"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "ساخنة"
            BatteryManager.BATTERY_HEALTH_DEAD -> "تالفة"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "جهد عالي"
            BatteryManager.BATTERY_HEALTH_COLD -> "باردة"
            else -> "جيدة"
        }
        chargeMin = -1
        if (lastState == BatteryManager.BATTERY_STATUS_CHARGING) {
            try {
                val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                val now = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                if (now > 0 && cc > 1000000) {
                    val mah = cc / 1000.0
                    val remain = mah * (100.0 / level.coerceAtLeast(1)) - mah
                    val remH = remain / now
                    if (remH > 0 && remH < 10) chargeMin = (remH * 60).toInt()
                }
            } catch (_: Exception) {}
        }
    }

    private fun updateUi() {
        val charging = lastState == BatteryManager.BATTERY_STATUS_CHARGING
        circleView.level = level; circleView.charging = charging
        circleView.statusText = if (charging) "جاري الشحن" else "في الاستعداد"
        circleView.useArabic = useArabicDigits
        circleView.invalidate()

        tempValue.text = Constants.formatDigits(String.format(Locale.US, "%.1f°", temp), useArabicDigits)
        voltValue.text = Constants.formatDigits(String.format(Locale.US, "%.1fV", volt), useArabicDigits)
        healthValue.text = health

        if (charging) {
            chargeRemainView.visibility = View.VISIBLE
            chargeRemainView.text = if (chargeMin > 0)
                "⚡  ${Constants.formatDigits(chargeMin.toString(), useArabicDigits)} دقيقة متبقية"
            else "⚡  جاري الشحن..."
        } else chargeRemainView.visibility = View.GONE
    }

    private fun updateTime() {
        val now = Date()
        val fmt = if (use24h) "HH:mm" else "hh:mm"
        timeView.text = Constants.formatDigits(SimpleDateFormat(fmt, Locale.US).format(now), useArabicDigits)
        dateView.text = SimpleDateFormat("EEEE  •  d MMMM", Locale("ar")).format(now)
    }

    private fun roundRect(radiusDp: Int, fill: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE; cornerRadius = radiusDp * 3f; setColor(fill); setStroke(2, stroke)
    }
    private fun Int.dp(): Int = Constants.dp(this@LockScreenActivity, this)
}

class BreathingBackgroundView(context: Context) : View(context) {
    var accent = Constants.DEFAULT_ACCENT
    var secondary = 0
    var isDual = false
    var isBlack = false
    var style = 0
    private var progress = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 7000; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { progress = it.animatedValue as Float; invalidate() }; start()
    }
    fun resumeAnim() { if (!anim.isStarted) anim.start() else if (anim.isPaused) anim.resume() }
    fun pauseAnim() { if (anim.isStarted && !anim.isPaused) anim.pause() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(if (isBlack || isDual) Color.BLACK else Color.parseColor("#0A0A0C"))
        val breath = (Math.sin(progress * Math.PI * 2.0).toFloat() + 1f) / 2f
        when (style) {
            2 -> {}
            1 -> {
                val a = (0x20 + 0x15 * breath).toInt().coerceIn(0, 255)
                val c1 = (accent and 0x00FFFFFF) or (a shl 24)
                val c2 = if (isDual && secondary != 0) ((secondary and 0x00FFFFFF) or ((a / 2) shl 24)) else c1
                val p = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                        intArrayOf(Color.TRANSPARENT, c1, Color.TRANSPARENT),
                        floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
            }
            else -> {
                val a = (0x24 + 0x16 * breath).toInt().coerceIn(0, 255)
                val c1 = (accent and 0x00FFFFFF) or (a shl 24)
                val c2 = if (isDual && secondary != 0) ((secondary and 0x00FFFFFF) or ((a / 2) shl 24)) else c1
                val p = Paint().apply {
                    shader = RadialGradient(width / 2f, height * 0.06f, width * 1.3f,
                        intArrayOf(c1, Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
            }
        }
    }
}

class ShimmerTextView(context: Context) : View(context) {
    var text = ""; set(v) { field = v; requestLayout(); invalidate() }
    var textSize = 20f; set(v) { field = v; invalidate() }
    var accent = Constants.DEFAULT_ACCENT
    var enabledShimmer = true

    init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private var fraction = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3200; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { fraction = it.animatedValue as Float; invalidate() }; start()
    }
    fun resumeAnim() { if (enabledShimmer) { if (!anim.isStarted) anim.start() else if (anim.isPaused) anim.resume() } }
    fun pauseAnim() { if (anim.isStarted && !anim.isPaused) anim.pause() }

    override fun onMeasure(w: Int, h: Int) {
        paint.textSize = textSize * resources.displayMetrics.scaledDensity
        setMeasuredDimension((paint.measureText(text) + 64).toInt(), (paint.textSize * 1.55f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.textSize = textSize * resources.displayMetrics.scaledDensity
        val y = height * 0.72f
        if (enabledShimmer) {
            val shift = (fraction * width * 2.5f) - width * 0.5f
            paint.shader = LinearGradient(shift, 0f, shift + width, 0f,
                intArrayOf(0x55FFFFFF, Color.WHITE, accent, Color.WHITE, 0x55FFFFFF),
                floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f), Shader.TileMode.CLAMP)
        } else { paint.shader = null; paint.color = Color.WHITE }
        paint.setShadowLayer(12f, 0f, 0f, accent)
        canvas.drawText(text, width / 2f, y, paint)
    }
}

class TouchPulseView(context: Context) : View(context) {
    var accent = Constants.DEFAULT_ACCENT
    private var cx = 0f; private var cy = 0f; private var r = 0f; private var a = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    fun triggerPulse(x: Float, y: Float) {
        cx = x; cy = y; r = 6f; a = 70
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 480
            addUpdateListener {
                val f = it.animatedValue as Float
                r = 6f + f * 80f; a = (70 * (1f - f)).toInt(); invalidate()
            }; start()
        }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (a > 0) {
            paint.color = (accent and 0x00FFFFFF) or (a shl 24)
            canvas.drawCircle(cx, cy, r, paint)
        }
    }
}

class BatteryRingView(context: Context) : View(context) {
    var level = 100
    var statusText = "في الاستعداد"
    var useArabic = true
    var accent = Constants.DEFAULT_ACCENT
    var charging = false

    private var glow = 0f
    private val glowAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { glow = Math.sin((it.animatedValue as Float) * Math.PI).toFloat(); invalidate() }
        start()
    }

    private var liquidPhase = 0f
    private val liquidAnim = ValueAnimator.ofFloat(0f, 6.2832f).apply {
        duration = 2800; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { liquidPhase = it.animatedValue as Float; if (charging) invalidate() }
        start()
    }

    private class Bubble {
        var x = 0f; var y = 0f; var r = 0f; var speed = 0f; var phase = 0f
    }
    private val rnd = java.util.Random(11)
    private val bubbles = Array(10) { Bubble() }
    private var bubblesReady = false
    private val density = resources.displayMetrics.density

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x12FFFFFF
        strokeCap = Paint.Cap.ROUND
    }
    private val prog = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pct = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }
    private val stat = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = 0x80FFFFFF.toInt()
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val liquidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wavePath = Path()
    private val clipPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val size = width.coerceAtMost(height).toFloat()
        val r = size / 2f - 14f

        track.strokeWidth = size * 0.035f
        canvas.drawCircle(cx, cy, r, track)

        if (charging) drawLiquid(canvas, cx, cy, r, size)

        val sweep = 360f * (level / 100f)
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        if (charging && sweep > 0) {
            glowP.color = (accent and 0x00FFFFFF) or ((25 + 55 * glow).toInt() shl 24)
            glowP.strokeWidth = size * 0.11f
            canvas.drawArc(rect, -90f, sweep, false, glowP)
        }
        if (sweep > 0) {
            val c = if (level > 20) accent else Color.parseColor("#E85A5A")
            prog.strokeWidth = size * 0.055f
            prog.shader = SweepGradient(cx, cy, intArrayOf(c, lighten(c, 0.35f), c), floatArrayOf(0f, 0.5f, 1f))
            canvas.drawArc(rect, -90f, sweep, false, prog)
        }

        pct.textSize = size * 0.26f
        pct.color = if (level > 20) Color.WHITE else Color.parseColor("#E85A5A")
        canvas.drawText(Constants.formatDigits("$level%", useArabic), cx, cy + size * 0.08f, pct)

        stat.textSize = size * 0.052f
        canvas.drawText(statusText, cx, cy + size * 0.22f, stat)
    }

    private fun drawLiquid(canvas: Canvas, cx: Float, cy: Float, r: Float, size: Float) {
        val innerR = r - size * 0.055f / 2f - 2f * density
        val levelFrac = level / 100f
        if (levelFrac <= 0f || innerR <= 0f) return

        clipPath.reset()
        clipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clipPath)

        val liquidTop = cy + innerR - innerR * 2f * levelFrac

        wavePath.reset()
        wavePath.moveTo(cx - innerR, cy + innerR)
        wavePath.lineTo(cx - innerR, liquidTop)
        val waveAmp = size * 0.022f
        val waveFreq = 5f
        var x = cx - innerR
        while (x <= cx + innerR) {
            val t = (x - cx + innerR) / (2f * innerR)
            val y = liquidTop + Math.sin((t * waveFreq * 6.2832 + liquidPhase).toDouble()).toFloat() * waveAmp
            wavePath.lineTo(x, y)
            x += 3f
        }
        wavePath.lineTo(cx + innerR, cy + innerR)
        wavePath.close()

        liquidPaint.color = (accent and 0x00FFFFFF) or 0x55000000
        canvas.drawPath(wavePath, liquidPaint)

        if (!bubblesReady) {
            for (b in bubbles) {
                b.x = cx + (rnd.nextFloat() * 2 - 1) * (innerR - 6f * density)
                b.y = cy + innerR - rnd.nextFloat() * innerR * 2
                b.r = (2f + rnd.nextFloat() * 2.5f) * density
                b.speed = (30f + rnd.nextFloat() * 60f) * density
                b.phase = rnd.nextFloat() * 6.28f
            }
            bubblesReady = true
        }

        val dt = 0.016f
        for (b in bubbles) {
            b.y -= b.speed * dt
            if (b.y < liquidTop - b.r) {
                b.y = cy + innerR + b.r
                b.x = cx + (rnd.nextFloat() * 2 - 1) * (innerR - 6f * density)
            }
            if (b.y < cy + innerR && b.y > liquidTop - b.r) {
                val bx = b.x + Math.sin((b.y * 0.03f + b.phase).toDouble()).toFloat() * 3f * density
                bubblePaint.color = Color.argb(140, 255, 255, 255)
                canvas.drawCircle(bx, b.y, b.r, bubblePaint)
            }
        }

        canvas.restoreToCount(save)
    }

    private fun lighten(color: Int, f: Float): Int {
        val rr = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val gg = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val bl = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.rgb(rr, gg, bl)
    }
}