package com.example.batterylockpro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/**
 * دايرة البطارية: ميّة + فقاعات بتشتغل باستمرار طول ما الشاحن موصّل.
 * الأنيميشن معمول بحلقة رسم (postInvalidateOnAnimation) بدل ValueAnimator
 * عشان ميتأثرش بـ "animator duration scale" أو وضع توفير الطاقة.
 */
class BatteryRingView(context: Context) : View(context) {
    var level = 100
    var statusText = "في الاستعداد"
    var useArabic = true
    var accent = Constants.DEFAULT_ACCENT
    var secondary = 0          // اللون التاني للوضع المزدوج
    var isDual = false

    var charging = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                fillFrac = 0f          // الميّة تطلع من تحت لفوق
                bubblesReady = false   // الفقاعات تتولّد من جديد
            }
            invalidate()
        }

    private class Bubble {
        var x = 0f; var y = 0f; var r = 0f; var speed = 0f; var phase = 0f
    }

    private val rnd = java.util.Random(11)
    private val bubbles = Array(14) { Bubble() }
    private var bubblesReady = false
    private val density = resources.displayMetrics.density

    private var lastTime = 0L
    private var wavePhase = 0f
    private var glowT = 0f
    private var glow = 0f
    private var fillFrac = 0f
    private var liquidAlpha = 0f

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0x12FFFFFF; strokeCap = Paint.Cap.ROUND
    }
    private val prog = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val pct = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = Color.WHITE
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }
    private val stat = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = 0x80FFFFFF.toInt()
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val liquidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wavePath = Path()
    private val clipPath = Path()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastTime = 0L
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // ---- الوقت الفعلي بين الفريمات ----
        val now = SystemClock.uptimeMillis()
        val dt = if (lastTime == 0L) 0.016f else ((now - lastTime) / 1000f).coerceIn(0f, 0.05f)
        lastTime = now

        wavePhase = (wavePhase + dt * 2.25f) % 6.2832f
        glowT = (glowT + dt) % 2.2f
        glow = Math.sin((glowT / 2.2f * Math.PI)).toFloat()

        val targetFill = if (charging) level / 100f else fillFrac
        fillFrac += (targetFill - fillFrac) * (dt * 2.5f).coerceAtMost(1f)
        val targetAlpha = if (charging) 1f else 0f
        liquidAlpha += (targetAlpha - liquidAlpha) * (dt * 3f).coerceAtMost(1f)

        val cx = width / 2f
        val cy = height / 2f
        val size = width.coerceAtMost(height).toFloat()
        val r = size / 2f - 14f

        track.strokeWidth = size * 0.035f
        canvas.drawCircle(cx, cy, r, track)

        if (liquidAlpha > 0.01f) drawLiquid(canvas, cx, cy, r, size, dt)

        val sweep = 360f * (level / 100f)
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        if (charging && sweep > 0) {
            glowP.color = (accent and 0x00FFFFFF) or ((25 + 55 * glow).toInt() shl 24)
            glowP.strokeWidth = size * 0.11f
            canvas.drawArc(rect, -90f, sweep, false, glowP)
        }
        if (sweep > 0) {
            val c = if (level > 20) accent else Color.parseColor("#E85A5A")
            val c2 = if (isDual && secondary != 0 && level > 20) secondary else lighten(c, 0.35f)
            prog.strokeWidth = size * 0.055f
            prog.shader = SweepGradient(cx, cy, intArrayOf(c, c2, c), floatArrayOf(0f, 0.5f, 1f))
            canvas.drawArc(rect, -90f, sweep, false, prog)
        }

        pct.textSize = size * 0.26f
        pct.color = if (level > 20) Color.WHITE else Color.parseColor("#E85A5A")
        canvas.drawText(Constants.formatDigits("$level%", useArabic), cx, cy + size * 0.08f, pct)

        stat.textSize = size * 0.052f
        canvas.drawText(statusText, cx, cy + size * 0.22f, stat)

        // حلقة الأنيميشن المستمرة
        postInvalidateOnAnimation()
    }

    private fun drawLiquid(canvas: Canvas, cx: Float, cy: Float, r: Float, size: Float, dt: Float) {
        val innerR = r - size * 0.055f / 2f - 2f * density
        if (fillFrac <= 0.005f || innerR <= 0f) return

        clipPath.reset()
        clipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clipPath)

        val liquidTop = cy + innerR - innerR * 2f * fillFrac

        wavePath.reset()
        wavePath.moveTo(cx - innerR, cy + innerR)
        wavePath.lineTo(cx - innerR, liquidTop)
        val waveAmp = size * 0.022f
        val waveFreq = 5f
        var x = cx - innerR
        while (x <= cx + innerR) {
            val t = (x - cx + innerR) / (2f * innerR)
            val y = liquidTop + Math.sin((t * waveFreq * 6.2832 + wavePhase).toDouble()).toFloat() * waveAmp
            wavePath.lineTo(x, y)
            x += 3f
        }
        wavePath.lineTo(cx + innerR, cy + innerR)
        wavePath.close()

        val a = (0x55 * liquidAlpha).toInt().coerceIn(0, 255)
        if (isDual && secondary != 0) {
            liquidPaint.shader = LinearGradient(
                0f, liquidTop, 0f, cy + innerR,
                (secondary and 0x00FFFFFF) or (a shl 24),
                (accent and 0x00FFFFFF) or (a shl 24),
                Shader.TileMode.CLAMP
            )
        } else {
            liquidPaint.shader = null
            liquidPaint.color = (accent and 0x00FFFFFF) or (a shl 24)
        }
        canvas.drawPath(wavePath, liquidPaint)
        liquidPaint.shader = null

        // ---- الفقاعات ----
        if (!bubblesReady) {
            for (b in bubbles) spawn(b, cx, cy, innerR, liquidTop, anywhere = true)
            bubblesReady = true
        }

        for (b in bubbles) {
            b.y -= b.speed * dt
            if (b.y < liquidTop + b.r) {
                spawn(b, cx, cy, innerR, liquidTop, anywhere = false)
            }
            val bx = b.x + Math.sin((b.y * 0.03f + b.phase).toDouble()).toFloat() * 3f * density
            // الفقاعة تبهت وهي قربت من السطح
            val depth = ((b.y - liquidTop) / (innerR * 0.5f)).coerceIn(0f, 1f)
            bubblePaint.color = Color.argb((150 * depth * liquidAlpha).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawCircle(bx, b.y, b.r, bubblePaint)
        }

        canvas.restoreToCount(save)
    }

    private fun spawn(b: Bubble, cx: Float, cy: Float, innerR: Float, liquidTop: Float, anywhere: Boolean) {
        val bottom = cy + innerR
        b.x = cx + (rnd.nextFloat() * 2 - 1) * (innerR - 8f * density)
        b.y = if (anywhere) liquidTop + rnd.nextFloat() * (bottom - liquidTop) else bottom + rnd.nextFloat() * 20f * density
        b.r = (2f + rnd.nextFloat() * 2.5f) * density
        b.speed = (25f + rnd.nextFloat() * 45f) * density
        b.phase = rnd.nextFloat() * 6.28f
    }

    private fun lighten(color: Int, f: Float): Int {
        val rr = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val gg = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val bl = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.rgb(rr, gg, bl)
    }
}