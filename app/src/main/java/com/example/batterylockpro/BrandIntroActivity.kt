package com.example.batterylockpro

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class BrandIntroActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val openMain = Runnable {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 10, 15)
        window.navigationBarColor = Color.rgb(8, 10, 15)
        setContentView(createContent())
        handler.postDelayed(openMain, 2100L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMain)
        super.onDestroy()
    }

    private fun createContent(): View {
        val gold = Constants.DEFAULT_ACCENT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(28), dp(24), dp(28))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 10, 15), Color.rgb(17, 20, 27), Color.rgb(8, 10, 15))
            )
        }

        val logo = BatteryLockLogoView(this).apply {
            contentDescription = "Battery Lock PRO"
            alpha = 0f
            scaleX = 0.88f
            scaleY = 0.88f
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(220), dp(220)))

        val title = TextView(this).apply {
            text = "BATTERY LOCK"
            textSize = 25f
            letterSpacing = 0.16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            alpha = 0f
        }
        root.addView(title, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(18)
        })

        val pro = TextView(this).apply {
            text = "P R O"
            textSize = 14f
            letterSpacing = 0.3f
            setTextColor(gold)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            alpha = 0f
        }
        root.addView(pro, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(6)
        })

        val tagline = TextView(this).apply {
            text = "حماية ذكية • طاقة مطمئنة"
            textSize = 14f
            setTextColor(0xB8FFFFFF.toInt())
            gravity = Gravity.CENTER
            alpha = 0f
        }
        root.addView(tagline, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(22)
        })

        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(650L).start()
        title.animate().alpha(1f).setStartDelay(220L).setDuration(550L).start()
        pro.animate().alpha(1f).setStartDelay(350L).setDuration(550L).start()
        tagline.animate().alpha(1f).setStartDelay(500L).setDuration(550L).start()
        return root
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private class BatteryLockLogoView(context: android.content.Context) : View(context) {
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22C9A96E }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x66C9A96E
            style = Paint.Style.STROKE
            strokeWidth = dp(1.5f)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Constants.DEFAULT_ACCENT
            style = Paint.Style.STROKE
            strokeWidth = dp(4f)
        }
        private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Constants.DEFAULT_ACCENT
            style = Paint.Style.FILL
        }
        private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = dp(1f)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val scale = resources.displayMetrics.density

            canvas.drawCircle(cx, cy, 78f * scale, glowPaint)
            canvas.drawCircle(cx, cy, 76f * scale, ringPaint)
            canvas.drawCircle(cx, cy, 67f * scale, highlightPaint)

            val body = RectF(cx - 43f * scale, cy - 31f * scale, cx + 43f * scale, cy + 31f * scale)
            canvas.drawRoundRect(body, 11f * scale, 11f * scale, bodyPaint)
            canvas.drawRoundRect(
                cx - 13f * scale, cy - 39f * scale, cx + 13f * scale, cy - 31f * scale,
                3f * scale, 3f * scale, capPaint
            )

            val bolt = Path().apply {
                moveTo(cx + 5f * scale, cy - 20f * scale)
                lineTo(cx - 15f * scale, cy + 3f * scale)
                lineTo(cx - 2f * scale, cy + 3f * scale)
                lineTo(cx - 7f * scale, cy + 21f * scale)
                lineTo(cx + 15f * scale, cy - 5f * scale)
                lineTo(cx + 2f * scale, cy - 5f * scale)
                close()
            }
            canvas.drawPath(bolt, boltPaint)
        }

        private fun dp(value: Float): Float = value * resources.displayMetrics.density
    }
}
