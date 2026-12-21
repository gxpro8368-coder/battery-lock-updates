package com.example.batterylockpro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import java.util.Random

/** أنبوب عريض بيطلع من تحت لحد حلقة البطارية، وجواه فقاقيع بتجري لفوق. */
class ChargeTubeView(context: Context) : View(context) {
    var accent = Constants.DEFAULT_ACCENT
    var topProvider: () -> Float = { 0f }
    var bottomProvider: () -> Float = { 0f }

    private val density = resources.displayMetrics.density
    var tubeWidthPx = 26f * density

    private var target = 0f
    private var fill = 0f
    private var lastFrame = 0L
    private var running = false

    private class Bubble {
        var x = 0f; var y = 0f; var r = 0f; var speed = 0f; var phase = 0f
    }
    private val rnd = Random(7)
    private val bubbles = Array(14) { Bubble() }
    private var bubblesReady = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    fun setActive(active: Boolean) {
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

        // طلوع الأنبوب: ثانية تقريبًا، والنزول نص ثانية
        fill = if (fill < target) (fill + dt).coerceAtMost(target)
               else (fill - dt / 0.5f).coerceAtLeast(target)

        val top = topProvider()
        val bottom = bottomProvider()
        val len = bottom - top
        if (len > 8f * density && fill > 0f) drawTube(canvas, bottom, len, dt)

        if (fill > 0f || fill != target) postInvalidateOnAnimation() else running = false
    }

    private fun drawTube(canvas: Canvas, bottom: Float, len: Float, dt: Float) {
        val cx = width / 2f
        val w = tubeWidthPx
        val eased = 1f - Math.pow((1f - fill).toDouble(), 3.0).toFloat()
        val head = bottom - len * eased
        val left = cx - w / 2f
        val right = cx + w / 2f
        val rad = 5f * density
        rect.set(left, head, right, bottom)

        val r = Color.red(accent); val g = Color.green(accent); val b = Color.blue(accent)
        val a = fill.coerceIn(0f, 1f)

        // هالة حوالين الأنبوب
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.argb((55 * a).toInt(), r, g, b)
        canvas.drawRoundRect(left - 9f * density, head, right + 9f * density, bottom, rad * 2f, rad * 2f, paint)
        paint.color = Color.argb((90 * a).toInt(), r, g, b)
        canvas.drawRoundRect(left - 4f * density, head, right + 4f * density, bottom, rad * 1.5f, rad * 1.5f, paint)

        // جسم الأنبوب: غامق عند الأطراف وفاتح في النص
        paint.shader = LinearGradient(
            left, 0f, right, 0f,
            intArrayOf(accent, lighten(accent, 0.35f), accent),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        paint.alpha = (235 * a).toInt()
        canvas.drawRoundRect(rect, rad, rad, paint)
        paint.shader = null

        // الفقاقيع، مقصوصة جوه حدود الأنبوب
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
            val bx = cx + bb.x + Math.sin((bb.y * 0.04f + bb.phase).toDouble()).toFloat() * 2f * density
            paint.style = Paint.Style.FILL
            paint.color = Color.argb((95 * a).toInt(), 255, 255, 255)
            canvas.drawCircle(bx, bb.y, bb.r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * density
            paint.color = Color.argb((170 * a).toInt(), 255, 255, 255)
            canvas.drawCircle(bx, bb.y, bb.r, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun respawn(bb: Bubble, bottom: Float, w: Float, len: Float, spread: Boolean) {
        bb.r = (2f + rnd.nextFloat() * 3f) * density
        val maxX = (w / 2f - bb.r - 2f * density).coerceAtLeast(0f)
        bb.x = (rnd.nextFloat() * 2f - 1f) * maxX
        bb.speed = (35f + rnd.nextFloat() * 55f) * density
        bb.phase = rnd.nextFloat() * 6.28f
        bb.y = if (spread) bottom - rnd.nextFloat() * len else bottom + bb.r + rnd.nextFloat() * 20f * density
    }

    private fun lighten(color: Int, f: Float): Int {
        val rr = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val gg = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val bl = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.rgb(rr, gg, bl)
    }
}