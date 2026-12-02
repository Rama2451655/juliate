package com.rama.riya

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * PREMIUM LIVE BACKGROUND. Deep obsidian with slow-breathing royal-indigo, amethyst, rose-gold, sapphire and
 * aurora-teal light, champagne-gold shafts, flowing aurora curtains, a drifting constellation network that links
 * nearby points, twinkling stars with sparkles, sonar ripples, rotating HUD arcs and an occasional shooting star.
 * Nothing is allocated per frame (shaders are built once and scaled by the canvas) and the animation is capped at
 * ~33 fps and stops by itself when the screen is hidden. AuroraDrawable.animate = false gives a still version.
 */
class AuroraDrawable(private val density: Float) : Drawable() {
    companion object { @Volatile var animate = true }

    private class Glow(val shader: RadialGradient, val fx: Float, val fy: Float, val r: Float, val ax: Float, val ay: Float,
                       val sp: Float, val ph: Float, val alpha: Int, val squash: Float)

    private var w = 0f
    private var h = 0f
    private var t = 7f
    private var t0 = 0L
    private var lastInv = 0L
    private var anim: android.animation.ValueAnimator? = null
    private var overlay: android.graphics.Bitmap? = null
    private var baseShader: LinearGradient? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val screen = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
    private val oval = android.graphics.RectF()

    private fun unit(r: Int, g: Int, b: Int) = RadialGradient(0f, 0f, 1f,
        intArrayOf(Color.argb(255, r, g, b), Color.argb(110, r, g, b), Color.argb(0, r, g, b)), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)

    private val glows = listOf(
        Glow(unit(72, 64, 255), 0.05f, 0.02f, 1.05f, 0.06f, 0.04f, 0.21f, 0.0f, 150, 1f),     // royal indigo
        Glow(unit(170, 90, 250), 1.00f, 0.30f, 0.95f, 0.07f, 0.05f, 0.17f, 1.7f, 140, 1f),    // amethyst
        Glow(unit(236, 130, 150), 0.90f, 0.82f, 0.85f, 0.08f, 0.06f, 0.15f, 3.1f, 105, 1f),   // rose gold
        Glow(unit(36, 214, 186), 0.02f, 1.00f, 1.00f, 0.07f, 0.05f, 0.19f, 4.4f, 100, 1f),    // aurora teal
        Glow(unit(30, 110, 255), 0.45f, 0.55f, 0.55f, 0.15f, 0.10f, 0.27f, 2.2f, 70, 1f),     // sapphire
        Glow(unit(255, 205, 130), 0.70f, 0.08f, 0.40f, 0.10f, 0.05f, 0.23f, 5.0f, 75, 1f),    // champagne gold
        Glow(unit(60, 240, 200), 0.25f, 0.36f, 0.20f, 0.12f, 0.03f, 0.33f, 0.8f, 70, 3.4f),   // aurora curtain teal
        Glow(unit(150, 110, 255), 0.62f, 0.30f, 0.19f, 0.10f, 0.03f, 0.29f, 2.9f, 70, 3.8f),  // aurora curtain violet
        Glow(unit(255, 150, 200), 0.82f, 0.55f, 0.17f, 0.09f, 0.03f, 0.25f, 4.0f, 55, 3.2f)   // aurora curtain rose
    )
    private val shaftLavender = LinearGradient(0f, -1f, 0f, 1f,
        intArrayOf(Color.argb(0, 190, 170, 255), Color.argb(255, 190, 170, 255), Color.argb(0, 190, 170, 255)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    private val shaftGold = LinearGradient(0f, -1f, 0f, 1f,
        intArrayOf(Color.argb(0, 255, 215, 150), Color.argb(255, 255, 215, 150), Color.argb(0, 255, 215, 150)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)

    // constellation network + stars (fixed random layout, motion is computed from time)
    private val rnd = java.util.Random(11L)
    private val nodeN = 30
    private val nbx = FloatArray(nodeN) { rnd.nextFloat() }
    private val nby = FloatArray(nodeN) { rnd.nextFloat() }
    private val nvx = FloatArray(nodeN) { (rnd.nextFloat() - 0.5f) * 0.020f }
    private val nvy = FloatArray(nodeN) { (rnd.nextFloat() - 0.5f) * 0.016f }
    private val nx = FloatArray(nodeN)
    private val ny = FloatArray(nodeN)
    private val starN = 95
    private val sx = FloatArray(starN) { rnd.nextFloat() }
    private val sy = FloatArray(starN) { rnd.nextFloat() }
    private val sr = FloatArray(starN) { 0.5f + rnd.nextFloat() * 1.2f }
    private val sp = FloatArray(starN) { 0.6f + rnd.nextFloat() * 2.2f }
    private val sph = FloatArray(starN) { rnd.nextFloat() * 6.28f }
    private val stint = IntArray(starN) { rnd.nextInt(3) }
    private val sparkN = 9
    private val kx = FloatArray(sparkN) { rnd.nextFloat() }
    private val ky = FloatArray(sparkN) { rnd.nextFloat() }
    private val kr = FloatArray(sparkN) { 5f + rnd.nextFloat() * 8f }
    private val kph = FloatArray(sparkN) { rnd.nextFloat() * 6.28f }

    override fun onBoundsChange(b: Rect) {
        w = b.width().toFloat()
        h = b.height().toFloat()
        overlay = null
        baseShader = if (w > 0f && h > 0f) LinearGradient(0f, 0f, 0f, h,
            intArrayOf(Color.rgb(3, 4, 13), Color.rgb(10, 7, 28), Color.rgb(4, 5, 17)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP) else null
    }

    // ---------------------------------------------------------------- animation clock
    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (visible) startAnim() else stopAnim()
        return changed
    }

    private fun startAnim() {
        if (!animate || anim != null) return
        val a = android.animation.ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1000L
        a.repeatCount = android.animation.ValueAnimator.INFINITE
        a.interpolator = android.view.animation.LinearInterpolator()
        t0 = android.os.SystemClock.uptimeMillis() - (t * 1000f).toLong()
        a.addUpdateListener {
            if (!animate) { stopAnim(); invalidateSelf() }
            else {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastInv >= 30L) { lastInv = now; t = (now - t0) / 1000f; invalidateSelf() }
            }
        }
        anim = a
        a.start()
    }

    private fun stopAnim() { anim?.cancel(); anim = null }

    // ---------------------------------------------------------------- static layer: grid, gold brackets, vignette
    private fun buildOverlay() {
        val bmp: android.graphics.Bitmap = (try { android.graphics.Bitmap.createBitmap(w.toInt(), h.toInt(), android.graphics.Bitmap.Config.ARGB_8888) } catch (e: Throwable) { null }) ?: return
        val c = Canvas(bmp)
        val grid = Paint().apply { color = Color.argb(12, 190, 175, 255); strokeWidth = 1f }
        val step = 44f * density
        var x = 0f
        while (x <= w) { c.drawLine(x, 0f, x, h, grid); x += step }
        var y = 0f
        while (y <= h) { c.drawLine(0f, y, w, y, grid); y += step }
        val br = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * density; strokeCap = Paint.Cap.ROUND; color = Color.argb(150, 255, 214, 150) }
        val m = 12f * density; val l = 22f * density
        c.drawLine(m, m + l, m, m, br); c.drawLine(m, m, m + l, m, br)
        c.drawLine(w - m - l, m, w - m, m, br); c.drawLine(w - m, m, w - m, m + l, br)
        c.drawLine(m, h - m - l, m, h - m, br); c.drawLine(m, h - m, m + l, h - m, br)
        c.drawLine(w - m - l, h - m, w - m, h - m, br); c.drawLine(w - m, h - m, w - m, h - m - l, br)
        val vp = Paint()
        vp.shader = RadialGradient(w * 0.5f, h * 0.5f, Math.hypot(w.toDouble(), h.toDouble()).toFloat() * 0.62f,
            intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(125, 0, 0, 8)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, vp)
        overlay = bmp
    }

    // ---------------------------------------------------------------- frame
    override fun draw(canvas: Canvas) {
        if (w <= 0f || h <= 0f) return
        val tt = t
        // 1) obsidian base
        paint.xfermode = null
        paint.shader = baseShader
        paint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, paint)

        // 2) breathing light orbs and aurora curtains (SCREEN = they add up like real light)
        paint.xfermode = screen
        for (g in glows) {
            val cx = (g.fx + g.ax * Math.sin((tt * g.sp + g.ph).toDouble()).toFloat()) * w
            val cy = (g.fy + g.ay * Math.cos((tt * g.sp * 0.8f + g.ph).toDouble()).toFloat()) * h
            val rr = g.r * w * (1f + 0.07f * Math.sin((tt * 0.6f + g.ph).toDouble()).toFloat())
            paint.shader = g.shader
            paint.alpha = (g.alpha * (0.86f + 0.14f * Math.sin((tt * 0.9f + g.ph * 2f).toDouble()).toFloat())).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(rr, rr * g.squash)
            canvas.drawCircle(0f, 0f, 1f, paint)
            canvas.restore()
        }
        // 3) slow light shafts
        shaft(canvas, shaftLavender, w * 0.98f, -h * 0.02f, 24f + 8f * Math.sin(tt * 0.22).toFloat(), 22f * density, 46 + (18 * Math.sin(tt * 0.7)).toInt())
        shaft(canvas, shaftGold, w * 0.98f, -h * 0.02f, 33f + 6f * Math.sin(tt * 0.18 + 1.0).toFloat(), 7f * density, 40 + (16 * Math.sin(tt * 0.9 + 2.0)).toInt())
        shaft(canvas, shaftLavender, w * 0.02f, h * 1.02f, -148f + 7f * Math.sin(tt * 0.2 + 0.5).toFloat(), 26f * density, 38 + (14 * Math.sin(tt * 0.6 + 1.0)).toInt())
        paint.xfermode = null
        paint.shader = null
        paint.alpha = 255

        // 4) sonar ripples + rotating HUD arcs
        for (k in 0 until 3) {
            val p = ((tt * 0.16f + k / 3f) % 1f)
            stroke.strokeWidth = 1.4f * density
            stroke.color = Color.argb(((1f - p) * 70f).toInt(), 200, 185, 255)
            canvas.drawCircle(w * 0.5f, h * 0.38f, w * (0.08f + 0.62f * p), stroke)
        }
        hud(canvas, w * 0.86f, h * 0.17f, w * 0.34f, 150, tt * 16f + 200f)
        hud(canvas, w * 0.86f, h * 0.17f, w * 0.22f, 120, -tt * 24f + 20f)
        hud(canvas, w * 0.10f, h * 0.90f, w * 0.40f, 125, -tt * 13f + 300f)
        hud(canvas, w * 0.10f, h * 0.90f, w * 0.27f, 100, tt * 21f + 110f)

        // 5) constellation network
        for (i in 0 until nodeN) {
            nx[i] = (((nbx[i] + nvx[i] * tt) % 1f + 1f) % 1f) * w
            ny[i] = (((nby[i] + nvy[i] * tt) % 1f + 1f) % 1f) * h
        }
        val maxD = w * 0.21f
        stroke.strokeWidth = 1f * density
        for (i in 0 until nodeN) for (j in i + 1 until nodeN) {
            val dx = nx[i] - nx[j]; val dy = ny[i] - ny[j]
            val d2 = dx * dx + dy * dy
            if (d2 < maxD * maxD) {
                val a = ((1f - Math.sqrt(d2.toDouble()).toFloat() / maxD) * 85f).toInt()
                stroke.color = Color.argb(a, 190, 170, 255)
                canvas.drawLine(nx[i], ny[i], nx[j], ny[j], stroke)
            }
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(170, 225, 210, 255)
        for (i in 0 until nodeN) canvas.drawCircle(nx[i], ny[i], 1.7f * density, paint)

        // 6) twinkling stars + sparkles
        for (i in 0 until starN) {
            val tw = 0.5f + 0.5f * Math.sin((tt * sp[i] + sph[i]).toDouble()).toFloat()
            val al = (40 + 190 * tw).toInt()
            paint.color = when (stint[i]) { 0 -> Color.argb(al, 255, 255, 255); 1 -> Color.argb(al, 190, 215, 255); else -> Color.argb(al, 255, 220, 190) }
            canvas.drawCircle(sx[i] * w, sy[i] * h, sr[i] * density, paint)
        }
        for (i in 0 until sparkN) {
            val pulse = 0.5f + 0.5f * Math.sin((tt * 1.3f + kph[i]).toDouble()).toFloat()
            val cx = kx[i] * w; val cy = ky[i] * h
            val r = kr[i] * density * (0.6f + 0.5f * pulse)
            stroke.strokeWidth = 1.1f * density
            stroke.color = Color.argb((90 + 150 * pulse).toInt(), 255, 236, 205)
            canvas.drawLine(cx - r * 1.5f, cy, cx + r * 1.5f, cy, stroke)
            canvas.drawLine(cx, cy - r * 1.5f, cx, cy + r * 1.5f, stroke)
            paint.color = Color.argb((120 + 120 * pulse).toInt(), 255, 245, 225)
            canvas.drawCircle(cx, cy, 1.6f * density, paint)
        }

        // 7) shooting star every ~6 s
        val cyc = tt % 6f
        if (cyc < 0.9f) {
            val seed = (tt / 6f).toInt()
            val p = cyc / 0.9f
            val startX = w * (0.25f + 0.65f * (((seed * 0.6180339f) % 1f)))
            val hx = startX - p * w * 0.35f
            val hy = h * 0.04f + p * h * 0.30f
            val dxn = -0.75f; val dyn = 0.66f
            for (k in 0 until 12) {
                val f = k / 12f
                stroke.strokeWidth = (2.4f - 1.6f * f) * density
                stroke.color = Color.argb(((1f - f) * 230f * (1f - p * 0.6f)).toInt(), 255, 236, 205)
                canvas.drawLine(hx - dxn * k * 10f * density, hy - dyn * k * 10f * density, hx - dxn * (k + 1) * 10f * density, hy - dyn * (k + 1) * 10f * density, stroke)
            }
        }

        // 8) grid, gold brackets and vignette
        if (overlay == null) buildOverlay()
        overlay?.let { canvas.drawBitmap(it, 0f, 0f, null) }
    }

    private fun shaft(c: Canvas, sh: LinearGradient, px: Float, py: Float, angle: Float, thick: Float, alpha: Int) {
        paint.shader = sh
        paint.alpha = alpha.coerceIn(0, 255)
        c.save()
        c.translate(px, py)
        c.rotate(angle)
        c.scale(Math.hypot(w.toDouble(), h.toDouble()).toFloat(), thick)
        c.drawRect(-1f, -1f, 1f, 1f, paint)
        c.restore()
    }

    private fun hud(c: Canvas, cx: Float, cy: Float, r: Float, a: Int, sweep: Float) {
        stroke.strokeWidth = 1.2f * density
        stroke.color = Color.argb(a / 2, 190, 175, 255)
        c.drawCircle(cx, cy, r, stroke)
        stroke.strokeWidth = 2.4f * density
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.color = Color.argb(a, 255, 222, 165)
        oval.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, sweep, 70f, false, stroke)
        c.drawArc(oval, sweep + 150f, 28f, false, stroke)
        c.drawArc(oval, sweep + 230f, 12f, false, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Glass, inset and neon-accent surfaces used by every screen. */
object Fx {
    val cyan: Int = Color.rgb(100, 210, 255)

    /** Frosted glass card: translucent white gradient with a thin cyan edge. */
    fun glass(radius: Float, density: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.argb(58, 255, 255, 255), Color.argb(20, 255, 255, 255))).apply {
            cornerRadius = radius
            setStroke(maxOf(1, (density * 1.3f).toInt()), Color.argb(120, 196, 178, 255))
        }

    /** Recessed field / unselected control. */
    fun inset(radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(Color.argb(38, 255, 255, 255))
        cornerRadius = radius
        setStroke(1, Color.argb(30, 255, 255, 255))
    }

    /** Primary button: blue to violet to magenta neon gradient. */
    fun accent(radius: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.rgb(10, 132, 255), Color.rgb(94, 92, 230), Color.rgb(191, 90, 242))).apply {
            cornerRadius = radius
            setStroke(1, Color.argb(100, 255, 255, 255))
        }
}

/** Shown once per app launch. */
object Boot { @Volatile var shown = false }

/**
 * Neon microphone button. A glowing ring turns slowly while the assistant is busy (listening, thinking, speaking)
 * and sits still and dim when it is stopped. The animation loop only runs while something is happening and the window is visible.
 */
class NeonMicView(ctx: android.content.Context) : android.view.View(ctx) {
    @Volatile var mode = "stopped"       // stopped | idle | listening | thinking | speaking
        set(v) { if (field != v) { field = v; if (v == "stopped" || v == "idle") stopLoop() else startLoop(); invalidate() } }

    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.2f * d }
    private val disk = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(150, 8, 10, 26) }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.6f * d; strokeCap = Paint.Cap.ROUND }
    private val body = android.graphics.RectF()
    private val cup = android.graphics.RectF()
    private var sweep: android.graphics.SweepGradient? = null
    private var haze: RadialGradient? = null
    private var angle = 0f
    private var last = 0L
    private var looping = false
    private val frame = object : Runnable {
        override fun run() {
            if (!looping) return
            val now = System.nanoTime()
            if (last != 0L) angle = (angle + (now - last) / 1_000_000_000f * (if (mode == "listening") 110f else 60f)) % 360f
            last = now
            invalidate()
            postOnAnimation(this)
        }
    }

    private fun startLoop() { if (looping || windowVisibility != VISIBLE || !isAttachedToWindow) return; looping = true; last = 0L; postOnAnimation(frame) }
    private fun stopLoop() { looping = false; removeCallbacks(frame) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (mode != "stopped" && mode != "idle") startLoop() }
    override fun onDetachedFromWindow() { stopLoop(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) { if (mode != "stopped" && mode != "idle") startLoop() } else stopLoop()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val cx = w / 2f; val cy = h / 2f
        sweep = android.graphics.SweepGradient(cx, cy,
            intArrayOf(Color.rgb(10, 132, 255), Color.rgb(191, 90, 242), Color.rgb(255, 55, 95), Color.rgb(100, 210, 255), Color.rgb(10, 132, 255)), null)
        haze = RadialGradient(cx, cy, minOf(w, h) / 2f, intArrayOf(Color.argb(120, 100, 150, 255), Color.argb(0, 100, 150, 255)), null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        val r = minOf(w, h) / 2f - 8f * d
        val on = mode != "stopped"
        if (on) { glow.shader = haze; canvas.drawCircle(cx, cy, minOf(w, h) / 2f, glow) }
        canvas.drawCircle(cx, cy, r, disk)
        if (on) {
            ring.shader = sweep
            canvas.save(); canvas.rotate(angle, cx, cy); canvas.drawCircle(cx, cy, r, ring); canvas.restore()
        } else {
            ring.shader = null; ring.color = Color.argb(120, 142, 142, 147)
            canvas.drawCircle(cx, cy, r, ring)
        }
        icon.color = if (on) Color.WHITE else Color.rgb(142, 142, 147)
        val u = r / 10f
        body.set(cx - 2.4f * u, cy - 5.6f * u, cx + 2.4f * u, cy + 1.6f * u)
        canvas.drawRoundRect(body, 2.4f * u, 2.4f * u, icon)
        cup.set(cx - 4.4f * u, cy - 3.2f * u, cx + 4.4f * u, cy + 3.8f * u)
        canvas.drawArc(cup, 0f, 180f, false, icon)
        canvas.drawLine(cx, cy + 3.8f * u, cx, cy + 6.2f * u, icon)
        canvas.drawLine(cx - 2.2f * u, cy + 6.2f * u, cx + 2.2f * u, cy + 6.2f * u, icon)
    }
}
