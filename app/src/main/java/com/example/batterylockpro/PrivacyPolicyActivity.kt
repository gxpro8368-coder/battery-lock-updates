package com.example.batterylockpro

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class PrivacyPolicyActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val accent = 0xFFC9A96E.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0A0A0C"))
            setPadding(dp(28), dp(60), dp(28), dp(30))
        }

        root.addView(TextView(this).apply {
            text = "‹"
            textSize = 32f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(20))
            setOnClickListener { finish() }
        })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(40), 0, dp(40))
        }

        // Hero section
        col.addView(TextView(this).apply {
            text = "✦"
            textSize = 40f
            setTextColor(accent)
            gravity = Gravity.CENTER
            setShadowLayer(30f, 0f, 0f, accent)
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        })

        col.addView(TextView(this).apply {
            text = "حقوق الملكية"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            letterSpacing = 0.05f
            gravity = Gravity.CENTER
            setPadding(0, dp(30), 0, dp(8))
        })

        col.addView(TextView(this).apply {
            text = "INTELLECTUAL  PROPERTY"
            textSize = 9f
            setTextColor(0x55FFFFFF)
            letterSpacing = 0.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(50))
        })

        // Info card
        col.addView(infoCard("هذا التطبيق بجميع مكوناته البرمجية وتصميماته الإبداعية هو ملكية فكرية حصرية للمطور. يُمنع منعاً باتاً نسخ أو تقليد أو إعادة توزيع التطبيق دون إذن كتابي مسبق."))

        // Designer credit
        col.addView(Space(this), LinearLayout.LayoutParams(1, dp(70)))

        col.addView(TextView(this).apply {
            text = "DESIGNED & DEVELOPED BY"
            textSize = 9f
            setTextColor(0x55FFFFFF)
            letterSpacing = 0.4f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(20))
        })

        val devName = TextView(this).apply {
            text = "عبدالله محمود"
            textSize = 40f
            setTextColor(accent)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            letterSpacing = 0.02f
            gravity = Gravity.CENTER
            setShadowLayer(28f, 0f, 0f, accent)
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }
        col.addView(devName)

        // Breathing glow on name
        ValueAnimator.ofFloat(0.9f, 1.0f, 0.9f).apply {
            duration = 3200
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { devName.alpha = it.animatedValue as Float }
            start()
        }

        col.addView(TextView(this).apply {
            text = "ABDULLAH  MAHMOUD"
            textSize = 11f
            setTextColor(0x77FFFFFF)
            letterSpacing = 0.45f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
        })

        // Divider
        col.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, accent, Color.TRANSPARENT)
            )
        }, LinearLayout.LayoutParams(dp(240), dp(1)).apply {
            topMargin = dp(30)
            bottomMargin = dp(50)
        })

        // Privacy card
        col.addView(infoCard("نحن نلتزم بحماية خصوصيتك. لا يقوم التطبيق بجمع أو مشاركة أي بيانات شخصية، وجميع العمليات تتم محلياً على جهازك لضمان أعلى مستويات الأمان والسرية."))

        col.addView(TextView(this).apply {
            text = "©  ٢٠٢٦  —  ALL RIGHTS RESERVED"
            textSize = 9f
            setTextColor(0x44FFFFFF)
            letterSpacing = 0.3f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, dp(50), 0, 0)
        })

        scroll.addView(col)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun infoCard(text: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(26), dp(26), dp(26), dp(26))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(0x06FFFFFF)
            setStroke(dp(1), 0x14FFFFFF)
        }
        addView(TextView(this@PrivacyPolicyActivity).apply {
            this.text = text
            textSize = 13f
            setTextColor(0xC0FFFFFF.toInt())
            gravity = Gravity.CENTER
            setLineSpacing(6f, 1.0f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
    }

    private fun dp(v: Int): Int = Constants.dp(this, v)
}