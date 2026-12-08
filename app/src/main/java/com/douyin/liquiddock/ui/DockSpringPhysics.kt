package com.douyin.liquiddock.ui

import android.os.SystemClock
import android.view.Choreographer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sign
import kotlin.math.sqrt

internal class Spring(var x: Float = 0f) {
    var v = 0f
    var target = x

    fun step(t: Float, z: Float, k: Float): Boolean {
        val n = ceil(t / 0.003f).toInt().coerceAtLeast(1)
        val dt = t / n
        repeat(n) {
            v += ((target - x) * k - 2f * z * sqrt(k) * v) * dt
            x += v * dt
        }
        if (abs(x - target) < 0.0004f && abs(v) < 0.004f) {
            x = target
            v = 0f
            return false
        }
        return true
    }
}

/** Smooth nonlinear rubber-band damping curve for physical overscroll drag. */
internal fun rubberBand(offset: Float, limit: Float): Float {
    if (limit <= 0f || offset == 0f) return 0f
    val mag = abs(offset)
    return sign(offset) * limit * (1f - 1f / (1f + mag / limit))
}

internal class DockSpringPhysics(val redraw: () -> Unit) : Choreographer.FrameCallback {
    val frost = Spring()
    val pos = Spring()
    val press = Spring()
    val sx = Spring(1f)
    val sy = Spring(1f)
    val speed = Spring()
    val fab = Spring()
    val shift = Spring()
    val shiftY = Spring()
    val fabX = Spring()
    val fabY = Spring()
    var held = false
    var lastInput = 0L
    var ratio = 1.194f / 0.856f
    private var previous = 0L
    private var running = false

    fun wake() {
        if (!running) {
            running = true
            previous = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun stop() {
        Choreographer.getInstance().removeFrameCallback(this)
        running = false
    }

    override fun doFrame(time: Long) {
        val dt = if (previous == 0L) 0.016f else ((time - previous) * 1e-9f).coerceIn(0f, 0.064f)
        previous = time

        // Underdamped spring on release for tactile jelly bounce-back.
        val p = pos.step(dt, if (held) 0.88f else 0.60f, if (held) 1600f else 480f)
        val up = held || (p && press.target == 1f)
        press.target = if (up) 1f else 0f
        sx.target = if (up) ratio else 1f
        sy.target = sx.target

        val idle = SystemClock.uptimeMillis() - lastInput >= 90L || !held
        if (idle) speed.target = 0f

        val moving = p or frost.step(dt,1f,160f) or
            press.step(dt, if (up) 0.86f else 0.78f, if (up) 440f else 420f) or
            sx.step(dt, if (up) 0.82f else 0.54f, if (up) 420f else 360f) or
            sy.step(dt, if (up) 0.84f else 0.54f, if (up) 420f else 360f) or
            speed.step(dt, if (idle) 0.60f else 1f, if (idle) 300f else 1800f) or
            fab.step(dt, 0.46f, 340f) or
            shift.step(dt, if (held) 0.82f else 0.50f, if (held) 620f else 320f) or
            shiftY.step(dt, if (held) 0.82f else 0.50f, if (held) 620f else 320f) or
            fabX.step(dt, 0.48f, 320f) or
            fabY.step(dt, 0.48f, 320f)

        redraw()
        if (moving || (!idle && speed.target != 0f)) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            running = false
        }
    }
}
