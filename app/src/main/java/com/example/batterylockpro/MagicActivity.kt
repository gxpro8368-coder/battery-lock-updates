package com.example.batterylockpro

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MagicActivity : AppCompatActivity() {
    private var selectedOption = Constants.THEMES[0]
    private var selectedColor = Constants.DEFAULT_ACCENT
    private var bgStyle = 0
    private var clockFont = "Oswald"
    private var useArabicDigits = true
    private var use24h = false
    private var nameShimmer = true
    private var vibrateSwipe = true
    private var secureScreen = false
    private var ttsMuted = false
    private var ttsSpeed = 0.5f
    private var ttsPitch = 1.0f
    private var ringSilentAfterSeconds = 7
    private var soundOnConnect = true
    private var soundOnDisconnect = true
    private var soundOnFull = true
    private var vibrateOnLow = true

    private lateinit var nameInput: EditText
        private lateinit var slideInput: EditText
    private lateinit var ttsConnectInput: EditText
    private lateinit var ttsDisconnectInput: EditText
    private lateinit var ttsFullInput: EditText
    private lateinit var ttsLowInput: EditText
    private lateinit var colorContainer: LinearLayout
    private lateinit var bgRow: LinearLayout
    private lateinit var fontRow: LinearLayout
    private lateinit var pitchRow: LinearLayout
    private lateinit var speedLabel: TextView
    private lateinit var ringSilentLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FeatureManager.get().initialize(applicationContext)
        load()
        buildUi()
    }

    private fun load() {
        val p = Constants.getPrefs(this)
        val savedAccent = p.getInt("theme_color", Constants.DEFAULT_ACCENT)
        val savedDual = p.getBoolean("theme_dual", false)
        val savedBlack = p.getBoolean("theme_black", false)
        selectedOption = Constants.THEMES.firstOrNull {
            it.accent == savedAccent && it.isDual == savedDual && it.isBlack == savedBlack
        } ?: Constants.THEMES.firstOrNull { it.accent == savedAccent } ?: Constants.THEMES[0]
        selectedColor = selectedOption.accent
        bgStyle = p.getInt("bg_style", 0)
        clockFont = p.getString("clock_font", "Oswald") ?: "Oswald"
        useArabicDigits = p.getBoolean("use_arabic_digits", true)
        use24h = p.getBoolean("use_24h", false)
        nameShimmer = p.getBoolean("name_shimmer", true)
        vibrateSwipe = p.getBoolean("vibrate_swipe", true)
        secureScreen = p.getBoolean("secure_screen", false)
        ttsMuted = p.getBoolean("tts_muted", false)
        ttsSpeed = p.getFloat("tts_speed", 0.5f)
        ttsPitch = p.getFloat("tts_pitch", 1.0f)
        ringSilentAfterSeconds = p.getInt("ring_silent_after_seconds", 7).coerceIn(3, 30)
        soundOnConnect = p.getBoolean("sound_on_connect", true)
        soundOnDisconnect = p.getBoolean("sound_on_disconnect", true)
        soundOnFull = p.getBoolean("sound_on_full", true)
        vibrateOnLow = p.getBoolean("vibrate_on_low", true)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.parseColor("#0A0A0C"))
            setPadding(dp(24), dp(50), dp(24), dp(20))
        }

        root.addView(TextView(this).apply {
            text = "›"
            textSize = 32f
            setTextColor(Color.WHITE)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(8))
            setOnClickListener { finish() }
        })
        root.addView(TextView(this).apply {
            text = "الإعدادات"
            textSize = 26f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "SETTINGS"
            textSize = 9f
            setTextColor(selectedColor)
            letterSpacing = 0.4f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(24))
        })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val prefs = Constants.getPrefs(this)

        // ==== النصوص ====
        list.addView(section("النصوص"))

        nameInput = field("الاسم على شاشة القفل", prefs.getString("user_name", "أهلاً بك") ?: "أهلاً بك")
        list.addView(nameInput)

        slideInput = field("نص السحب للفتح", prefs.getString("slide_text", "اسحب للأعلى للفتح") ?: "اسحب للأعلى للفتح")
        list.addView(slideInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // ==== المظهر ====
        list.addView(section("المظهر", dp(28)))

        list.addView(label("لون السمة"))
        colorContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        list.addView(colorContainer)
        rebuildColors()

        list.addView(label("نمط الخلفية", dp(16)))
        bgRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        list.addView(bgRow)
        buildSelector(bgRow, arrayOf("دائري", "انسيابي", "معتم"), bgStyle) { bgStyle = it }

        list.addView(label("خط الساعة", dp(16)))
        fontRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        list.addView(fontRow); rebuildFonts()

        list.addView(toggle("نظام 24 ساعة", use24h, dp(20)) { use24h = it })
        list.addView(toggle("أرقام عربية", useArabicDigits) { useArabicDigits = it })
        list.addView(toggle("لمعان الاسم", nameShimmer) { nameShimmer = it })
        list.addView(toggle("اهتزاز عند السحب", vibrateSwipe) { vibrateSwipe = it })
        list.addView(toggle("منع تصوير الشاشة", secureScreen) { secureScreen = it })

        // ==== الصوت ====
        list.addView(section("الصوت والنطق", dp(28)))

        val testRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        testRow.addView(btn("▶  تجربة الصوت", selectedColor) {
            if (!FeatureManager.get().isTtsReady()) {
                Toast.makeText(this, "جاري تجهيز الصوت... جرّب تاني", Toast.LENGTH_SHORT).show()
            } else {
                FeatureManager.get().testSpeak("تجربة الصوت، واحد اتنين تلاتة")
            }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        testRow.addView(btn("⚙  إعدادات TTS", 0xFF2A2A35.toInt(), true) {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {} }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        list.addView(testRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        list.addView(btn("اختبار اكتمال الشحن", 0xFF2A2A35.toInt(), true) {
            FeatureManager.get().testFullAnnouncement()
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        list.addView(TextView(this).apply {
            text = getTtsStatus()
            textSize = 10f
            setTextColor(0x66FFFFFF)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.START
            setPadding(0, dp(10), 0, dp(14))
            setLineSpacing(4f, 1.0f)
        })

        list.addView(toggle("كتم التنبيهات", ttsMuted) { ttsMuted = it })

        list.addView(label("مدة سكوت الرنة بعد الكلام", dp(16)))
        ringSilentLabel = TextView(this).apply {
            text = "${ringSilentAfterSeconds} ثواني"
            textSize = 14f
            setTextColor(selectedColor)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, 0)
        }
        list.addView(ringSilentLabel)
        list.addView(SeekBar(this).apply {
            max = 27
            progress = ringSilentAfterSeconds - 3
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    ringSilentAfterSeconds = (p + 3).coerceIn(3, 30)
                    ringSilentLabel.text = "${ringSilentAfterSeconds} ثواني"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        list.addView(label("نبرة الصوت", dp(16)))
        pitchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        list.addView(pitchRow); rebuildPitch()

        list.addView(label("سرعة الكلام", dp(16)))
        speedLabel = TextView(this).apply {
            text = "${String.format("%.1f", ttsSpeed)}×"
            textSize = 14f
            setTextColor(selectedColor)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            gravity = Gravity.START
            setPadding(0, dp(4), 0, 0)
        }
        list.addView(speedLabel)
        list.addView(SeekBar(this).apply {
            max = 120
            progress = ((ttsSpeed - 0.2f) / 1.3f * 120).toInt().coerceIn(0, 120)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    ttsSpeed = 0.2f + (p / 120f) * 1.3f
                    speedLabel.text = "${String.format("%.1f", ttsSpeed)}×"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })

        // ==== التنبيهات ====
        list.addView(section("التنبيهات", dp(28)))
        list.addView(toggle("توصيل الشاحن", soundOnConnect) { soundOnConnect = it })
        list.addView(toggle("فصل الشاحن", soundOnDisconnect) { soundOnDisconnect = it })
        list.addView(toggle("اكتمال الشحن", soundOnFull) { soundOnFull = it })
        list.addView(toggle("اهتزاز البطارية الضعيفة", vibrateOnLow) { vibrateOnLow = it })

        // ==== نصوص TTS ====
        list.addView(section("نصوص التنبيهات", dp(28)))
        ttsConnectInput = field("نص توصيل الشاحن", prefs.getString("tts_text_connect", "جاري الشحن") ?: "جاري الشحن")
        ttsDisconnectInput = field("نص فصل الشاحن", prefs.getString("tts_text_disconnect", "تم فصل الشاحن") ?: "تم فصل الشاحن")
        ttsFullInput = field("نص اكتمال الشحن", prefs.getString("tts_text_full", "اكتمل الشحن") ?: "اكتمل الشحن")
        ttsLowInput = field("نص ضعف البطارية", prefs.getString("tts_text_low", "البطارية ضعيفة") ?: "البطارية ضعيفة")
        list.addView(ttsConnectInput)
        list.addView(ttsDisconnectInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        list.addView(ttsFullInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        list.addView(ttsLowInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // Save
        list.addView(TextView(this).apply {
            text = "حفظ الإعدادات"
            textSize = 15f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(18), 0, dp(18))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(selectedColor)
            }
            setOnClickListener { save() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(32) })

        list.addView(Space(this), LinearLayout.LayoutParams(1, dp(30)))

        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun getTtsStatus(): String {
        val fm = FeatureManager.get()
        val parts = mutableListOf<String>()
        parts.add(if (fm.isTtsReady()) "✅ TTS جاهز" else "⏳ TTS قيد التجهيز")
        parts.add(if (fm.isArabicSupported()) "✅ عربي مدعوم" else "⚠️ العربي غير متاح")
        parts.add(if (fm.isPhoneReceiverRegistered()) "✅ مراقبة المكالمات مفعلة" else "❌ مراقبة المكالمات غير مفعلة - امنح صلاحية الهاتف")
        return parts.joinToString("\n")
    }

    private fun rebuildColors() {
        colorContainer.removeAllViews()
        val themes = Constants.THEMES
        val perRow = 5
        var i = 0
        while (i < themes.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            }
            var added = 0
            for (j in 0 until perRow) {
                if (i + j >= themes.size) break
                val opt = themes[i + j]
                added++
                val isSel = opt == selectedOption
                val lum = if (opt.isDual || opt.isBlack) 0.0
                else (0.299 * Color.red(opt.accent) + 0.587 * Color.green(opt.accent) + 0.114 * Color.blue(opt.accent))

                val v = TextView(this).apply {
                    text = if (isSel) "✓" else ""
                    textSize = 14f
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (lum > 165.0) Color.BLACK else Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (opt.isDual) {
                            gradientType = GradientDrawable.LINEAR_GRADIENT
                            orientation = GradientDrawable.Orientation.TL_BR
                            colors = intArrayOf(opt.accent, opt.secondary)
                        } else {
                            setColor(opt.swatchColor)
                        }
                        setStroke(dp(if (isSel) 3 else 1),
                            if (isSel) Color.WHITE else if (opt.isBlack) 0x66FFFFFF else 0x33FFFFFF)
                    }
                    setOnClickListener {
                        selectedOption = opt
                        selectedColor = opt.accent
                        rebuildColors()
                    }
                }
                val lp = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                    rightMargin = dp(12)
                }
                row.addView(v, lp)
            }
            if (added < perRow) {
                val spacerRow = row
                spacerRow.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            colorContainer.addView(row)
            i += perRow
        }
    }

    private fun rebuildPitch() {
        pitchRow.removeAllViews()
        val labels = arrayOf("رجالي", "عادي", "حريمي")
        val values = arrayOf(0.8f, 1.0f, 1.25f)
        labels.forEachIndexed { i, s ->
            val isSel = Math.abs(ttsPitch - values[i]) < 0.05f
            pitchRow.addView(TextView(this).apply {
                text = s
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(if (isSel) Color.BLACK else Color.WHITE)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10).toFloat()
                    setColor(if (isSel) selectedColor else 0x08FFFFFF)
                    setStroke(dp(1), 0x14FFFFFF)
                }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    rightMargin = if (i < 2) dp(8) else 0
                }
                setOnClickListener { ttsPitch = values[i]; rebuildPitch() }
            })
        }
    }

    private fun buildSelector(container: LinearLayout, items: Array<String>, selected: Int, onSelect: (Int) -> Unit) {
        container.removeAllViews()
        items.forEachIndexed { i, s ->
            val isSel = i == selected
            container.addView(TextView(this).apply {
                text = s
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(if (isSel) Color.BLACK else Color.WHITE)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10).toFloat()
                    setColor(if (isSel) selectedColor else 0x08FFFFFF)
                    setStroke(dp(1), 0x14FFFFFF)
                }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    rightMargin = if (i < items.size - 1) dp(8) else 0
                }
                setOnClickListener { onSelect(i); buildSelector(container, items, i, onSelect) }
            })
        }
    }

    private fun rebuildFonts() {
        fontRow.removeAllViews()
        Constants.FONTS.forEach { f ->
            val isSel = clockFont == f
            fontRow.addView(TextView(this).apply {
                text = "12:00"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (isSel) Color.BLACK else Color.WHITE)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10).toFloat()
                    setColor(if (isSel) selectedColor else 0x08FFFFFF)
                    setStroke(dp(1), 0x14FFFFFF)
                }
                setOnClickListener { clockFont = f; rebuildFonts() }
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        }
    }

    private fun section(text: String, topMargin: Int = 0): TextView = TextView(this).apply {
        this.text = text
        textSize = 10f
        setTextColor(0x66FFFFFF)
        letterSpacing = 0.32f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        gravity = Gravity.START
        setPadding(0, 0, 0, dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { this.topMargin = topMargin }
    }

    private fun label(text: String, topMargin: Int = 0): TextView = TextView(this).apply {
        this.text = text
        textSize = 11f
        setTextColor(0x8AFFFFFF.toInt())
        letterSpacing = 0.08f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        gravity = Gravity.START
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { this.topMargin = topMargin }
    }

    private fun toggle(title: String, value: Boolean, topMargin: Int = 0, onChange: (Boolean) -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { this.topMargin = topMargin }
            addView(TextView(this@MagicActivity).apply {
                text = title
                textSize = 13f
                setTextColor(0xD0FFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            addView(Switch(this@MagicActivity).apply {
                isChecked = value
                setOnCheckedChangeListener { _, b -> onChange(b) }
            })
        }
    }

    private fun field(hint: String, value: String): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        setHintTextColor(0x55FFFFFF)
        setTextColor(Color.WHITE)
        textSize = 13f
        inputType = InputType.TYPE_CLASS_TEXT
        gravity = Gravity.START
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(0x08FFFFFF)
            setStroke(dp(1), 0x14FFFFFF)
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun btn(text: String, color: Int, outline: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(if (outline) Color.WHITE else Color.BLACK)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setPadding(dp(10), dp(12), dp(10), dp(12))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(if (outline) 0x08FFFFFF else color)
            setStroke(dp(1), if (outline) 0x22FFFFFF else color)
        }
        setOnClickListener { onClick() }
    }

    private fun save() {
        Constants.getPrefs(this).edit()
            .putString("user_name", nameInput.text.toString())
            .putString("slide_text", slideInput.text.toString())
            .putInt("theme_color", selectedOption.accent)
            .putInt("theme_secondary", selectedOption.secondary)
            .putBoolean("theme_dual", selectedOption.isDual)
            .putBoolean("theme_black", selectedOption.isBlack)
            .putInt("bg_style", bgStyle)
            .putString("clock_font", clockFont)
            .putBoolean("use_arabic_digits", useArabicDigits)
            .putBoolean("use_24h", use24h)
            .putBoolean("name_shimmer", nameShimmer)
            .putBoolean("vibrate_swipe", vibrateSwipe)
            .putBoolean("secure_screen", secureScreen)
            .putBoolean("tts_muted", ttsMuted)
            .putFloat("tts_speed", ttsSpeed)
            .putFloat("tts_pitch", ttsPitch)
            .putInt("ring_silent_after_seconds", ringSilentAfterSeconds)
            .putString("tts_text_connect", ttsConnectInput.text.toString())
            .putString("tts_text_disconnect", ttsDisconnectInput.text.toString())
            .putString("tts_text_full", ttsFullInput.text.toString())
            .putString("tts_text_low", ttsLowInput.text.toString())
            .putBoolean("sound_on_connect", soundOnConnect)
            .putBoolean("sound_on_disconnect", soundOnDisconnect)
            .putBoolean("sound_on_full", soundOnFull)
            .putBoolean("vibrate_on_low", vibrateOnLow)
            .apply()
        FeatureManager.get().applyTtsPrefs()
        Toast.makeText(this, "تم الحفظ ✓", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int = Constants.dp(this, v)
}