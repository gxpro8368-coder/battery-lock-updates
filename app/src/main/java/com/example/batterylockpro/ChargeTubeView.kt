package com.example.batterylockpro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import java.util.Random

/**
 * أنبوب وهمي: بنرسم الفقاقيع بس (من غير جسم الأنبوب ولا الهالة).
 * الألوان: فردي (accent) أو مزدوج (accent من تحت -> secondary من فوق).
 */
class ChargeTubeView(context: Context) : View(context) {
    var accent = Constants.DEFAULT_ACCENT
    var secondary = 0          // اللون التاني
    var isDual = false         // true = ألوان مزدوجة
    var topProvider: () -> Float = { 0f }
    var bottomProvider: () -> Float = { 0f }

    private val density = resources.displayMetrics.density
    var tubeWidthPx = 68f * density

    private var target = 0f
    private var fill = 0f
    private var lastFrame = 0L
    private var running = false

    private class Bubble {
        var x = 0f; var y = 0f; var r = 0f; var speed = 0f; var phase = 0f
    }
    private val rnd = Random(7)
    private val bubbles = Array(22) { Bubble() }
    private var bubblesReady = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    fun setActive(active: Boolean) {
        // أول ما الشاحن يتوصل: الفقاقيع تتولّد من جديد
        if (active && target == 0f) bubblesReady = false
        target = if (active) 1f else 0f
        kick()
    }

    private fun kick() {
        if (!running) {
            running = true
            lastFrame = SystemClock.uptimeMillis()
            postInvalidateOnAnimation()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = false
        kick()
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastFrame).coerceIn(0L, 64L) / 1000f
        lastFrame = now

        fill = if (fill < target) (fill + dt).coerceAtMost(target)
               else (fill - dt / 0.5f).coerceAtLeast(target)

        val top = topProvider()
        val bottom = bottomProvider()
        val len = bottom - top
        if (len > 8f * density && fill > 0f) drawBubblesOnly(canvas, bottom, len, dt)

        if (fill > 0f || fill != target) postInvalidateOnAnimation() else running = false
    }

    private fun drawBubblesOnly(canvas: Canvas, bottom: Float, len: Float, dt: Float) {
        val cx = width / 2f
        val w = tubeWidthPx
        val eased = 1f - Math.pow((1f - fill).toDouble(), 3.0).toFloat()
        val head = bottom - len * eased
        val left = cx - w / 2f
        val right = cx + w / 2f
        val rad = w * 0.28f
        rect.set(left, head, right, bottom)

        val a = fill.coerceIn(0f, 1f)
        val dual = isDual && secondary != 0

        path.reset()
        path.addRoundRect(rect, rad, rad, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(path)

        if (!bubblesReady) {
            for (bb in bubbles) respawn(bb, bottom, w, len, true)
            bubblesReady = true
        }

        for (bb in bubbles) {
            bb.y -= bb.speed * dt
            if (bb.y + bb.r < head) respawn(bb, bottom, w, len, false)

            val bx = cx + bb.x + Math.sin((bb.y * 0.04f + bb.phase).toDouble()).toFloat() * (w * 0.08f)

            // اللون حسب الارتفاع: تحت = accent ، فوق = secondary
            val t = ((bottom - bb.y) / len).coerceIn(0f, 1f)
            val base = if (dual) lerpColor(accent, secondary, t) else accent

            paint.style = Paint.Style.FILL
            paint.color = (base and 0x00FFFFFF) or ((120 * a).toInt() shl 24)
            canvas.drawCircle(bx, bb.y, bb.r, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f * density
            paint.color = (lighten(base, 0.4f) and 0x00FFFFFF) or ((210 * a).toInt() shl 24)
            canvas.drawCircle(bx, bb.y, bb.r, paint)
        }

        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun respawn(bb: Bubble, bottom: Float, w: Float, len: Float, spread: Boolean) {
        bb.r = w * (0.05f + rnd.nextFloat() * 0.10f)
        val maxX = (w / 2f - bb.r - 2f * density).coerceAtLeast(0f)
        bb.x = (rnd.nextFloat() * 2f - 1f) * maxX
        bb.speed = (40f + rnd.nextFloat() * 70f) * density
        bb.phase = rnd.nextFloat() * 6.28f
        bb.y = if (spread) bottom - rnd.nextFloat() * len else bottom + bb.r + rnd.nextFloat() * 20f * density
    }

    private fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun lighten(color: Int, f: Float): Int {
        val rr = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val gg = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val bl = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.rgb(rr, gg, bl)
    }
}