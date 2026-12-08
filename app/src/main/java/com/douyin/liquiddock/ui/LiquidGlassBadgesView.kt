package com.douyin.liquiddock.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.os.SystemClock
import android.view.*
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.*

internal enum class GlassShape { CIRCLE, CAPSULE }
internal data class GlassTarget(
    val view: View,
    val shape: GlassShape,
    val minHeightDp: Float = 38f,
    val horizontalPadDp: Float = 14f,
    val clearBackground: Boolean = true,
)

/** Decorative liquid-glass underlay with tactile 2D rubber-band drag damping & jelly spring rebound. */
internal class LiquidGlassBadgesView(context: Context) : View(context) {
    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun dispatchTouchEvent(event: MotionEvent) = false

    private val d = resources.displayMetrics.density
    private val pos = IntArray(2)
    private val origin = IntArray(2)
    private val visibleRect = Rect()
    private val empty = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var capture: BackdropCapture? = null
    private var root: View? = null
    private var excluded = emptySet<View>()
    private var optics: Optics? = null
    private var lastCapture = -100L
    private var lastFrame = 0L
    private val backgrounds = mutableMapOf<View, Drawable>()
    private val slots = Array(8) { Slot() }
    private var count = 0
    var title: View? = null

    private var touchX = Float.NaN
    private var touchY = Float.NaN
    private var startX = 0f
    private var startY = 0f
    private var down: Slot? = null

    fun observeTouch(e: MotionEvent) {
        touchX = e.rawX
        touchY = e.rawY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = null
                startX = touchX
                startY = touchY
                if (isShown) {
                    getLocationOnScreen(origin)
                    val lx = touchX - origin[0]
                    val ly = touchY - origin[1]
                    for (i in 0 until count) {
                        val s = slots[i]
                        if (s.opacity <= 0.02f) continue
                        val padHit = 6f * d
                        if (lx >= s.rect.left - padHit && lx <= s.rect.right + padHit &&
                            ly >= s.rect.top - padHit && ly <= s.rect.bottom + padHit
                        ) {
                            down = s
                            s.press.target = 1f
                            s.dx.target = 0f
                            s.dy.target = 0f
                            invalidate()
                            break
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val s = down ?: return
                s.dx.target = rubberBand((touchX - startX) * 0.55f, 11f * d)
                s.dy.target = rubberBand((touchY - startY) * 0.55f, 9f * d)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                down?.let {
                    it.press.target = 0f
                    it.dx.target = 0f
                    it.dy.target = 0f
                }
                down = null
                invalidate()
            }
        }
    }

    private inner class Slot {
        var target: GlassTarget? = null
        val press = Spring()
        val dx = Spring()
        val dy = Spring()
        var baseSx = 1f
        var baseSy = 1f
        var baseTx = 0f
        var baseTy = 0f
        var appliedSx = 1f
        var appliedSy = 1f
        var appliedTx = 0f
        var appliedTy = 0f
        val rect = RectF()
        val drawRect = RectF()
        val local = RectF()
        val contents = RectF()
        var icon: View? = null
        var iconRank = -1
        val shadow = Shadow()
        var path = Path()
        var node: RenderNode? = null
        var opacity = 0f
        var pressed = false

        fun resetTransform() {
            val v = target?.view ?: return
            if (appliedSx != 1f || appliedSy != 1f || appliedTx != 0f || appliedTy != 0f) {
                if (abs(v.scaleX - baseSx * appliedSx) < 0.002f) v.scaleX = baseSx
                if (abs(v.scaleY - baseSy * appliedSy) < 0.002f) v.scaleY = baseSy
                if (abs(v.translationX - (baseTx + appliedTx)) < 0.5f) v.translationX = baseTx
                if (abs(v.translationY - (baseTy + appliedTy)) < 0.5f) v.translationY = baseTy
            }
            appliedSx = 1f; appliedSy = 1f; appliedTx = 0f; appliedTy = 0f
            press.x = 0f; press.v = 0f; press.target = 0f
            dx.x = 0f; dx.v = 0f; dx.target = 0f
            dy.x = 0f; dy.v = 0f; dy.target = 0f
        }

        fun applyTransform(v: View, sx: Float, sy: Float, tx: Float, ty: Float) {
            if (abs(v.scaleX - baseSx * appliedSx) > 0.002f) baseSx = v.scaleX / appliedSx.coerceAtLeast(0.01f)
            if (abs(v.scaleY - baseSy * appliedSy) > 0.002f) baseSy = v.scaleY / appliedSy.coerceAtLeast(0.01f)
            if (abs(v.translationX - (baseTx + appliedTx)) > 0.5f) baseTx = v.translationX - appliedTx
            if (abs(v.translationY - (baseTy + appliedTy)) > 0.5f) baseTy = v.translationY - appliedTy
            appliedSx = sx; appliedSy = sy; appliedTx = tx; appliedTy = ty
            v.scaleX = baseSx * sx
            v.scaleY = baseSy * sy
            v.translationX = baseTx + tx
            v.translationY = baseTy + ty
        }
    }

    fun setBackdropSource(contentRoot: View, ignoredViews: Set<View>) {
        if (root === contentRoot && excluded == ignoredViews) return
        capture?.close()
        capture = null
        root = contentRoot
        excluded = ignoredViews.toSet()
        lastCapture = -100L
        invalidate()
    }

    private fun collectPlates(v: View, depth: Int, out: MutableSet<View>) {
        if (depth > 4) return
        if (v !is TextView) out += v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) collectPlates(v.getChildAt(i), depth + 1, out)
        }
    }

    private fun isClearableBg(bg: Drawable): Boolean {
        return bg is ColorDrawable || bg is GradientDrawable || bg is ShapeDrawable ||
            bg is RippleDrawable || bg is InsetDrawable || bg is StateListDrawable || bg is LayerDrawable
    }

    fun setTargets(targets: List<GlassTarget>) {
        val n = min(slots.size, targets.size)
        var changed = count != n
        for (i in slots.indices) {
            val s = slots[i]
            val t = targets.getOrNull(i)
            if (t != s.target) {
                if (down === s) down = null
                s.resetTransform()
                s.target = t
                changed = true
            }
        }
        count = n
        val plates = mutableSetOf<View>()
        for (i in 0 until n) {
            val t = targets[i]
            if (!t.clearBackground) continue
            collectPlates(t.view, 0, plates)
            var p = t.view.parent as? ViewGroup
            repeat(3) {
                val g = p ?: return@repeat
                if (g.clipChildren) g.clipChildren = false
                if (g.clipToPadding) g.clipToPadding = false
                if (g.javaClass.simpleName.contains("UnClickable") ||
                    (g.width > 0 && g.width <= t.view.width + 16 && g.height > 0 && g.height <= t.view.height + 16)
                ) {
                    plates += g
                }
                p = g.parent as? ViewGroup
            }
        }
        for (v in backgrounds.keys - plates) {
            val old = backgrounds.remove(v)
            if (v.background == null) v.background = old
        }
        for (v in plates) {
            val bg = v.background ?: continue
            if (isClearableBg(bg)) {
                backgrounds[v] = bg
                v.background = null
                changed = true
            }
        }
        if (changed) invalidate()
    }

    private fun inspect(s: Slot, v: View) {
        if (v.visibility != VISIBLE || v.alpha <= 0.02f || v.width <= 0 || v.height <= 0) return
        s.pressed = s.pressed || v.isPressed
        val name = v.javaClass.simpleName
        val rank = when {
            name.contains("AvatarImageWithVerify") -> 4
            v is ImageView -> 3
            v is ViewGroup && v.contentDescription != null -> 1
            else -> 0
        }
        if (rank > s.iconRank || (rank == s.iconRank && rank == 3 && v.width * v.height > (s.icon?.let { it.width * it.height } ?: 0))) {
            s.iconRank = rank
            s.icon = v
        }
        if (v is ImageView || (v is TextView && v.text.isNotBlank())) {
            v.getLocationOnScreen(pos)
            var w = v.width.toFloat()
            var x = pos[0].toFloat() - s.appliedTx
            val y = pos[1].toFloat() - s.appliedTy
            if (v is TextView) {
                val layout = v.layout
                if (layout != null && layout.lineCount == 1) {
                    x += (v.compoundPaddingLeft + layout.getLineLeft(0)) * s.appliedSx
                    w = layout.getLineWidth(0)
                }
            }
            s.contents.union(x, y, x + w * s.appliedSx, y + v.height * s.appliedSy)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) inspect(s, v.getChildAt(i))
    }

    /** Called by the controller before drawing, so host transform changes never happen during capture. */
    fun updateGeometry() {
        if (!isShown || alpha <= 0.01f || windowVisibility != VISIBLE) return
        getLocationOnScreen(origin)
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) * 0.001f).coerceIn(0.001f, 0.05f)
        lastFrame = now
        var active = false
        var moving = false
        for (i in 0 until count) {
            val s = slots[i]
            val t = s.target ?: continue
            val v = t.view
            val old = s.opacity
            s.opacity = 0f
            if (!v.isShown || v.width <= 0 || v.height <= 0 || !v.getGlobalVisibleRect(visibleRect)) {
                s.resetTransform()
                if (old != 0f) invalidate()
                continue
            }
            var p: View? = v
            var a = 1f
            while (p != null && p !== title) {
                a *= p.alpha
                p = p.parent as? View
            }
            if (a <= 0.02f) {
                s.resetTransform()
                if (old != 0f) invalidate()
                continue
            }
            s.opacity = a
            active = true
            s.contents.setEmpty()
            s.iconRank = -1
            s.icon = null
            s.pressed = s === down
            inspect(s, v)

            val anchor = if (t.shape == GlassShape.CIRCLE) s.icon ?: v else v
            anchor.getLocationOnScreen(pos)
            var cx = (pos[0] - s.appliedTx) + anchor.width * s.appliedSx / 2f - origin[0]
            var cy = (pos[1] - s.appliedTy) + anchor.height * s.appliedSy / 2f - origin[1]
            val h: Float
            val w: Float
            if (t.shape == GlassShape.CIRCLE) {
                h = t.minHeightDp * d
                w = h
            } else {
                val have = !s.contents.isEmpty
                h = t.minHeightDp * d
                val contentW = if (have) s.contents.width() / s.appliedSx.coerceAtLeast(0.01f) else (v.width - v.paddingLeft - v.paddingRight).toFloat()
                w = max(h, contentW + 2f * t.horizontalPadDp * d)
                if (have) {
                    cx = s.contents.centerX() - origin[0]
                    cy = s.contents.centerY() - origin[1]
                }
            }
            s.rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

            val isHeld = s === down
            s.press.target = if (s.pressed) 1f else 0f
            if (!isHeld) {
                s.dx.target = 0f
                s.dy.target = 0f
            }
            moving = s.press.step(dt, 0.46f, 340f) or moving
            moving = s.dx.step(dt, if (isHeld) 0.80f else 0.44f, if (isHeld) 620f else 300f) or moving
            moving = s.dy.step(dt, if (isHeld) 0.80f else 0.44f, if (isHeld) 620f else 300f) or moving

            val pullX = (abs(s.dx.x) / (11f * d)).coerceIn(0f, 1.3f)
            val pullY = (abs(s.dy.x) / (9f * d)).coerceIn(0f, 1.3f)
            val zoom = 1f + 0.075f * s.press.x
            val sx = zoom * (1f + pullX * 0.06f - pullY * 0.035f)
            val sy = zoom * (1f - pullX * 0.035f + pullY * 0.06f)

            val dw = w * sx
            val dh = h * sy
            val dcx = cx + s.dx.x
            val dcy = cy + s.dy.x
            s.drawRect.set(dcx - dw / 2f, dcy - dh / 2f, dcx + dw / 2f, dcy + dh / 2f)
            s.applyTransform(v, sx, sy, s.dx.x, s.dy.x)
        }
        if (active && (moving || now - lastCapture >= 33)) invalidate()
        if (moving) postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        if (!isShown || alpha <= 0.01f || capture?.isCapturing == true || (0 until count).none { slots[it].opacity > 0.02f }) return
        val hw = Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated
        val now = SystemClock.uptimeMillis()
        if (hw && capture == null) root?.let { capture = BackdropCapture(this, it, excluded) }
        if (now - lastCapture >= 33) {
            if (hw) capture?.record()
            lastCapture = now
        }
        if (hw && Build.VERSION.SDK_INT >= 33 && optics == null) optics = Optics()
        for (i in 0 until count) {
            val s = slots[i]
            if (s.opacity <= 0.02f) continue
            val r = if (s.drawRect.isEmpty) s.rect else s.drawRect
            val w = r.width().roundToInt().coerceAtLeast(1)
            val h = r.height().roundToInt().coerceAtLeast(1)
            val node = if (hw) s.node ?: RenderNode("glass badge $i").also { s.node = it } else null
            if (w.toFloat() != s.local.width() || h.toFloat() != s.local.height() || (node != null && node.width != w)) {
                s.local.set(0f, 0f, w.toFloat(), h.toFloat())
                s.path = outline(s.local)
                if (node != null) {
                    node.setPosition(0, 0, w, h)
                    val op = optics
                    node.setRenderEffect(
                        if (op != null) op.effect(op.base, s.local, d, 0f, s.local, empty)
                        else RenderEffect.createBlurEffect(h * 0.1f, h * 0.1f, Shader.TileMode.CLAMP)
                    )
                }
            }
            s.shadow.draw(c, r, s.opacity)
            c.save()
            if (s.opacity < 0.995f) c.saveLayerAlpha(r.left - 2f, r.top - 2f, r.right + 2f, r.bottom + 2f, (s.opacity * 255).roundToInt())
            c.translate(r.left, r.top)
            c.clipPath(s.path)
            if (node != null) {
                val page = capture?.backdropNode
                val rc = node.beginRecording()
                try {
                    rc.translate(-r.left, -r.top)
                    if (page != null) rc.drawRenderNode(page) else rc.drawColor(0xff2c2e33.toInt())
                } finally {
                    node.endRecording()
                }
                c.drawRenderNode(node)
                if (optics == null) {
                    paint.style = Paint.Style.FILL
                    paint.color = 0x3d000000
                    c.drawPath(s.path, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1.2f * d
                    paint.color = 0x57ffffff
                    c.drawPath(s.path, paint)
                    paint.style = Paint.Style.FILL
                }
            } else {
                paint.style = Paint.Style.FILL
                paint.color = 0xd832343a.toInt()
                c.drawPath(s.path, paint)
            }
            if (s.press.x > 0.01f) {
                val v = s.press.x.coerceIn(0f, 1f)
                val hl = optics?.highlight
                if (hl != null && !touchX.isNaN()) {
                    hl.setFloatUniform("size", w.toFloat(), h.toFloat())
                    hl.setFloatUniform("radius", 1.4f * min(w, h))
                    hl.setFloatUniform("position", (touchX - origin[0] - r.left).coerceIn(0f, w.toFloat()), (touchY - origin[1] - r.top).coerceIn(0f, h.toFloat()))
                    hl.setColorUniform("color", Color.argb((0.14f * v * 255).toInt(), 255, 255, 255))
                    paint.shader = hl
                    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                    paint.shader = null
                } else {
                    c.drawColor(Color.argb((0.12f * v * 255).toInt(), 255, 255, 255), PorterDuff.Mode.SRC_OVER)
                }
            }
            c.restore()
            if (s.opacity < 0.995f) c.restore()
        }
    }

    fun release() {
        down = null
        for (s in slots) {
            s.resetTransform()
            s.target = null
            s.node?.discardDisplayList()
            s.node = null
        }
        count = 0
        backgrounds.forEach { (v, bg) -> if (v.background == null) v.background = bg }
        backgrounds.clear()
        capture?.close()
        capture = null
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    private class Shadow {
        private var bmp: Bitmap? = null
        private val p = Paint(3)
        private var key = Triple(0, 0, 0)
        fun draw(c: Canvas, r: RectF, alpha: Float) {
            val w = r.width().roundToInt()
            val ht = r.height().roundToInt()
            val pad = ceil(ht * 0.42f).toInt()
            val k = Triple(w, ht, pad)
            if (w < 1 || ht < 1) return
            if (key != k) {
                key = k
                val b = Bitmap.createBitmap(w + 2 * pad, ht + 2 * pad, Bitmap.Config.ARGB_8888)
                val cc = Canvas(b)
                val rect = RectF(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + ht).toFloat())
                cc.clipOutPath(outline(rect))
                fun layer(blur: Float, a: Float, yOff: Float) {
                    val s = RectF(rect)
                    s.offset(0f, yOff * ht)
                    p.color = Color.argb((255 * a).roundToInt(), 0, 0, 0)
                    p.maskFilter = BlurMaskFilter(max(0.8f, blur * ht), BlurMaskFilter.Blur.NORMAL)
                    cc.drawRoundRect(s, s.height() / 2f, s.height() / 2f, p)
                }
                layer(0.18f, 0.13f, 0.06f)
                layer(0.06f, 0.11f, 0.024f)
                layer(0.02f, 0.09f, 0.008f)
                p.maskFilter = null
                bmp = b
            }
            p.color = Color.WHITE
            p.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
            bmp?.let { c.drawBitmap(it, r.left - pad, r.top - pad, p) }
        }
    }
}
