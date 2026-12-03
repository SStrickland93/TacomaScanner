package com.tacoma.obdscanner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Drawings of a white double-cab, short-bed midsize pickup with dark fender flares, dark lower
 * bumpers and off-road tires. Coordinates are in units of [s], centred on (cx, cy).
 */
object TruckArt {

    private val white = Color.parseColor("#F1F3F4")
    private val shade = Color.parseColor("#D5DADE")
    private val trim = Color.parseColor("#2A2F34")
    private val glassColor = Color.parseColor("#11161B")
    private val tireColor = Color.parseColor("#0B0D0F")
    private val wheelColor = Color.parseColor("#8E969D")
    private val tailColor = Color.parseColor("#E0473C")
    private val lampColor = Color.parseColor("#CFE3F2")
    private val amberColor = Color.parseColor("#FFA53D")

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun f(color: Int): Paint = fill.apply { this.color = color }

    // ---------------------------------------------------------------- side view (front to the right)

    fun drawSide(c: Canvas, cx: Float, cy: Float, s: Float, outline: Int? = null) {
        fun x(v: Float) = cx + v * s
        fun y(v: Float) = cy + v * s

        val body = Path().apply {
            moveTo(x(-1.00f), y(0.10f))
            lineTo(x(-1.00f), y(-0.14f))     // tailgate
            lineTo(x(-0.33f), y(-0.14f))     // bed rail
            lineTo(x(-0.33f), y(-0.16f))
            lineTo(x(-0.31f), y(-0.36f))     // back of cab
            lineTo(x(0.10f), y(-0.38f))      // roof
            lineTo(x(0.33f), y(-0.17f))      // windshield
            lineTo(x(0.88f), y(-0.15f))      // hood
            lineTo(x(0.97f), y(-0.12f))
            lineTo(x(0.99f), y(-0.06f))      // nose
            lineTo(x(0.99f), y(0.10f))
            close()
        }
        c.drawPath(body, f(white))

        // Lower body shading and rocker step
        c.drawRect(x(-1.0f), y(0.01f), x(0.99f), y(0.10f), f(shade))
        c.drawRect(x(-0.38f), y(0.07f), x(0.40f), y(0.11f), f(trim))

        // Windows (rear door, front door) and mirror
        val rearWin = Path().apply {
            moveTo(x(-0.28f), y(-0.33f)); lineTo(x(-0.04f), y(-0.345f))
            lineTo(x(-0.04f), y(-0.19f)); lineTo(x(-0.28f), y(-0.185f)); close()
        }
        val frontWin = Path().apply {
            moveTo(x(-0.01f), y(-0.35f)); lineTo(x(0.09f), y(-0.355f))
            lineTo(x(0.28f), y(-0.19f)); lineTo(x(-0.01f), y(-0.19f)); close()
        }
        c.drawPath(rearWin, f(glassColor))
        c.drawPath(frontWin, f(glassColor))
        c.drawRect(x(0.24f), y(-0.22f), x(0.30f), y(-0.16f), f(trim))

        // Door seams and handles
        line.color = shade
        line.strokeWidth = s * 0.012f
        c.drawLine(x(-0.025f), y(-0.185f), x(-0.025f), y(0.07f), line)
        c.drawLine(x(0.31f), y(-0.185f), x(0.31f), y(0.07f), line)
        c.drawLine(x(-0.33f), y(-0.185f), x(-0.33f), y(0.07f), line)
        c.drawRect(x(-0.14f), y(-0.14f), x(-0.09f), y(-0.125f), f(trim))
        c.drawRect(x(0.15f), y(-0.14f), x(0.20f), y(-0.125f), f(trim))

        // Lights and grille edge
        c.drawRect(x(-1.0f), y(-0.13f), x(-0.975f), y(-0.02f), f(tailColor))
        val head = Path().apply {
            moveTo(x(0.84f), y(-0.145f)); lineTo(x(0.96f), y(-0.12f))
            lineTo(x(0.975f), y(-0.075f)); lineTo(x(0.87f), y(-0.10f)); close()
        }
        c.drawPath(head, f(lampColor))
        c.drawRect(x(0.82f), y(-0.13f), x(0.845f), y(-0.10f), f(amberColor))
        c.drawRect(x(0.975f), y(-0.10f), x(1.0f), y(0.0f), f(trim))

        // Dark bumpers
        c.drawRect(x(0.80f), y(0.0f), x(1.0f), y(0.13f), f(trim))
        c.drawRect(x(-1.01f), y(0.02f), x(-0.86f), y(0.12f), f(trim))

        if (outline != null) {
            line.color = outline
            line.strokeWidth = s * 0.02f
            c.drawPath(body, line)
        }

        drawWheelSide(c, x(-0.58f), y(0.20f), s)
        drawWheelSide(c, x(0.62f), y(0.20f), s)
    }

    private fun drawWheelSide(c: Canvas, wx: Float, wy: Float, s: Float) {
        // Fender flare
        val r = s * 0.235f
        c.drawArc(RectF(wx - r, wy - r, wx + r, wy + r), 180f, 180f, true, f(trim))
        // Tire, wheel, spokes, hub
        c.drawCircle(wx, wy, s * 0.17f, f(tireColor))
        c.drawCircle(wx, wy, s * 0.10f, f(wheelColor))
        line.color = trim
        line.strokeWidth = s * 0.02f
        for (i in 0 until 6) {
            val a = Math.toRadians(i * 60.0)
            c.drawLine(
                wx, wy,
                wx + (Math.cos(a) * s * 0.09).toFloat(),
                wy + (Math.sin(a) * s * 0.09).toFloat(),
                line,
            )
        }
        c.drawCircle(wx, wy, s * 0.03f, f(trim))
    }

    // ---------------------------------------------------------------- rear view (as seen from behind)

    fun drawRear(c: Canvas, cx: Float, cy: Float, s: Float, outline: Int? = null) {
        fun x(v: Float) = cx + v * s
        fun y(v: Float) = cy + v * s
        val corner = s * 0.05f

        // Tires
        c.drawRoundRect(RectF(x(-0.72f), y(0.20f), x(-0.46f), y(0.52f)), corner, corner, f(tireColor))
        c.drawRoundRect(RectF(x(0.46f), y(0.20f), x(0.72f), y(0.52f)), corner, corner, f(tireColor))

        // Cab
        val cab = Path().apply {
            moveTo(x(-0.53f), y(-0.16f))
            lineTo(x(-0.46f), y(-0.62f))
            lineTo(x(0.46f), y(-0.62f))
            lineTo(x(0.53f), y(-0.16f))
            close()
        }
        c.drawPath(cab, f(white))
        c.drawRoundRect(RectF(x(-0.37f), y(-0.54f), x(0.37f), y(-0.30f)), corner, corner, f(glassColor))

        // Mirrors
        c.drawRect(x(-0.64f), y(-0.36f), x(-0.53f), y(-0.27f), f(trim))
        c.drawRect(x(0.53f), y(-0.36f), x(0.64f), y(-0.27f), f(trim))

        // Bed and tailgate
        val bed = RectF(x(-0.70f), y(-0.18f), x(0.70f), y(0.22f))
        c.drawRoundRect(bed, corner, corner, f(white))
        c.drawRect(x(-0.70f), y(0.12f), x(0.70f), y(0.22f), f(shade))
        line.color = shade
        line.strokeWidth = s * 0.012f
        c.drawLine(x(-0.58f), y(-0.13f), x(-0.58f), y(0.14f), line)
        c.drawLine(x(0.58f), y(-0.13f), x(0.58f), y(0.14f), line)
        c.drawRect(x(-0.08f), y(-0.11f), x(0.08f), y(-0.06f), f(trim))

        // Tail lights
        c.drawRoundRect(RectF(x(-0.69f), y(-0.16f), x(-0.60f), y(0.08f)), corner * 0.5f, corner * 0.5f, f(tailColor))
        c.drawRoundRect(RectF(x(0.60f), y(-0.16f), x(0.69f), y(0.08f)), corner * 0.5f, corner * 0.5f, f(tailColor))

        // Fender flares, bumper, hitch
        c.drawRoundRect(RectF(x(-0.76f), y(0.10f), x(-0.43f), y(0.26f)), corner, corner, f(trim))
        c.drawRoundRect(RectF(x(0.43f), y(0.10f), x(0.76f), y(0.26f)), corner, corner, f(trim))
        c.drawRoundRect(RectF(x(-0.66f), y(0.20f), x(0.66f), y(0.31f)), corner, corner, f(trim))
        c.drawRect(x(-0.045f), y(0.31f), x(0.045f), y(0.38f), f(trim))

        if (outline != null) {
            line.color = outline
            line.strokeWidth = s * 0.02f
            c.drawPath(cab, line)
            c.drawRoundRect(bed, corner, corner, line)
        }
    }
}

/** A small side-view truck for the main screen's header. */
class TruckBadge(context: Context) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        // The side view spans 2 units wide and about 0.75 tall; fit it in the view.
        val s = minOf(w / 2.1f, h / 0.8f)
        TruckArt.drawSide(canvas, w / 2f, h / 2f, s)
    }
}
