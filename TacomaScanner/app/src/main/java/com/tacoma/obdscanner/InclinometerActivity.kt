package com.tacoma.obdscanner

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Off-road tilt screen: pitch (nose up/down) and roll (lean left/right) from the head unit's
 * motion sensor. "Set level" records the screen's mounting angle while parked on flat ground.
 */
@SuppressLint("SetTextI18n")
class InclinometerActivity : Activity(), SensorEventListener {

    companion object {
        private val BG = Color.parseColor("#0E1013")
        private val CARD = Color.parseColor("#1C2024")
        private val GREY = Color.parseColor("#9AA3AD")
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val SMOOTHING = 0.08f        // lower = steadier, slower to react
    }

    private lateinit var sensorManager: SensorManager
    private var sensor: Sensor? = null

    private lateinit var rollGauge: TiltGauge
    private lateinit var pitchGauge: TiltGauge
    private lateinit var maxText: TextView
    private lateinit var hintText: TextView

    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var hasReading = false
    private var maxRoll = 0
    private var maxPitch = 0
    private var lastDraw = 0L

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        val s = sensor
        if (s == null) {
            hintText.text = "This device doesn't report a tilt sensor to apps."
        } else {
            sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(event: SensorEvent) {
        // Turn the sensor's axes into screen axes, so it works in any orientation.
        val (x, y) = toScreenAxes(event.values[0], event.values[1])
        val z = event.values[2]
        if (!hasReading) {
            gx = x; gy = y; gz = z
            hasReading = true
        } else {
            gx += SMOOTHING * (x - gx)
            gy += SMOOTHING * (y - gy)
            gz += SMOOTHING * (z - gz)
        }
        val now = System.currentTimeMillis()
        if (now - lastDraw >= 100) {
            lastDraw = now
            update()
        }
    }

    @Suppress("DEPRECATION")
    private fun toScreenAxes(x: Float, y: Float): Pair<Float, Float> =
        when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> Pair(-y, x)
            Surface.ROTATION_180 -> Pair(-x, -y)
            Surface.ROTATION_270 -> Pair(y, -x)
            else -> Pair(x, y)
        }

    // ---------------------------------------------------------------- angles

    /** Raw angles of the screen itself, before the level offset: (roll, pitch) in degrees. */
    private fun rawAngles(): Pair<Float, Float>? {
        if (!hasReading) return null
        val g = sqrt(gx * gx + gy * gy + gz * gz)
        if (g < 1f) return null
        val roll = Math.toDegrees(atan2(-gx.toDouble(), sqrt((gy * gy + gz * gz).toDouble()))).toFloat()
        val pitch = Math.toDegrees(atan2(gz.toDouble(), gy.toDouble())).toFloat()
        return Pair(roll, pitch)
    }

    private fun update() {
        val raw = rawAngles() ?: return
        val prefs = Prefs.of(this)
        val rollSign = if (prefs.getBoolean("tilt_flip_roll", false)) -1f else 1f
        val pitchSign = if (prefs.getBoolean("tilt_flip_pitch", false)) -1f else 1f
        val roll = rollSign * wrap(raw.first - prefs.getFloat("tilt_roll_offset", 0f))
        val pitch = pitchSign * wrap(raw.second - prefs.getFloat("tilt_pitch_offset", 0f))

        rollGauge.angle = roll
        pitchGauge.angle = pitch
        maxRoll = maxOf(maxRoll, abs(roll).roundToInt())
        maxPitch = maxOf(maxPitch, abs(pitch).roundToInt())
        maxText.text = "Max this session:  roll $maxRoll°   ·   pitch $maxPitch°"
        if (!prefs.contains("tilt_roll_offset")) {
            hintText.text = "Park on flat, level ground and tap Set level so the readings start at 0°."
        }
    }

    private fun wrap(a: Float): Float {
        var v = a
        while (v > 180f) v -= 360f
        while (v < -180f) v += 360f
        return v
    }

    // ---------------------------------------------------------------- buttons

    private fun setLevel() {
        AlertDialog.Builder(this)
            .setTitle("Set level")
            .setMessage("Park on flat, level ground with the truck stopped, then tap Set level. This accounts for the angle the screen is mounted at.")
            .setPositiveButton("Set level") { _, _ ->
                val raw = rawAngles()
                if (raw == null) {
                    hintText.text = "No sensor reading yet. Try again in a moment."
                } else {
                    Prefs.of(this).edit()
                        .putFloat("tilt_roll_offset", raw.first)
                        .putFloat("tilt_pitch_offset", raw.second)
                        .apply()
                    maxRoll = 0
                    maxPitch = 0
                    hintText.text = "Level set. Readings are steadiest when stopped or moving slowly."
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun adjust() {
        val prefs = Prefs.of(this)
        val items = arrayOf(
            "Flip pitch (if nose-up shows as nose-down)",
            "Flip roll (if leaning right shows as left)",
        )
        val checked = booleanArrayOf(
            prefs.getBoolean("tilt_flip_pitch", false),
            prefs.getBoolean("tilt_flip_roll", false),
        )
        AlertDialog.Builder(this)
            .setTitle("Adjust directions")
            .setMultiChoiceItems(items, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Save") { _, _ ->
                prefs.edit()
                    .putBoolean("tilt_flip_pitch", checked[0])
                    .putBoolean("tilt_flip_roll", checked[1])
                    .apply()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- layout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(20), dp(12), dp(20), dp(16))
        }

        val gauges = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rollGauge = TiltGauge(this, TiltGauge.Kind.ROLL)
        pitchGauge = TiltGauge(this, TiltGauge.Kind.PITCH)
        gauges.addView(card(rollGauge), LinearLayout.LayoutParams(0, MATCH, 1f))
        gauges.addView(card(pitchGauge), LinearLayout.LayoutParams(0, MATCH, 1f).apply { marginStart = dp(12) })
        root.addView(gauges, LinearLayout.LayoutParams(MATCH, 0, 1f))

        maxText = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            text = "Max this session:  roll 0°   ·   pitch 0°"
        }
        root.addView(maxText, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })

        hintText = TextView(this).apply {
            textSize = 15f
            setTextColor(GREY)
            gravity = Gravity.CENTER
            text = "Readings are steadiest when stopped or moving slowly."
        }
        root.addView(hintText, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addButton(buttons, "Set level") { setLevel() }
        addButton(buttons, "Adjust") { adjust() }
        addButton(buttons, "Reset max") {
            maxRoll = 0
            maxPitch = 0
            update()
        }
        addButton(buttons, "Back") { finish() }
        root.addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })
        return root
    }

    private fun card(v: View): View = LinearLayout(this).apply {
        background = GradientDrawable().apply {
            setColor(CARD)
            cornerRadius = dp(14).toFloat()
        }
        setPadding(dp(8), dp(8), dp(8), dp(8))
        addView(v, LinearLayout.LayoutParams(MATCH, MATCH))
    }

    private fun addButton(parent: LinearLayout, text: String, onClick: () -> Unit) {
        val b = Button(this).apply {
            this.text = text
            textSize = 18f
            setAllCaps(false)
            setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(0, dp(60), 1f)
        if (parent.childCount > 0) lp.marginStart = dp(10)
        parent.addView(b, lp)
    }
}

/** A dial with a truck drawn from behind (roll) or from the side (pitch), tilted to the live angle. */
class TiltGauge(context: Context, private val kind: Kind) : View(context) {

    enum class Kind { ROLL, PITCH }

    var angle = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val green = Color.parseColor("#5BD68A")
    private val amber = Color.parseColor("#FFB347")
    private val red = Color.parseColor("#FF6B5E")
    private val grey = Color.parseColor("#9AA3AD")

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#2C3238")
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = grey
    }
    private val needle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val level = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#4A525A")
        pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#0E1013")
    }
    private val wheel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3A4148")
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = grey
    }

    private fun colorFor(a: Float): Int {
        val v = abs(a)
        return if (kind == Kind.ROLL) {
            when {
                v >= 25f -> red
                v >= 15f -> amber
                else -> green
            }
        } else {
            when {
                v >= 30f -> red
                v >= 20f -> amber
                else -> green
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val textArea = h * 0.30f
        val cx = w / 2f
        val cy = (h - textArea) / 2f + h * 0.02f
        val r = min(w, h - textArea) * 0.44f
        val color = colorFor(angle)

        // Dial with ticks every 10 degrees across the top half
        ring.strokeWidth = r * 0.04f
        canvas.drawCircle(cx, cy, r, ring)
        tick.strokeWidth = r * 0.02f
        for (deg in -60..60 step 10) {
            val len = if (deg % 30 == 0) r * 0.12f else r * 0.07f
            canvas.save()
            canvas.rotate(deg.toFloat(), cx, cy)
            canvas.drawLine(cx, cy - r, cx, cy - r + len, tick)
            canvas.restore()
        }

        // Level reference line
        level.strokeWidth = r * 0.015f
        canvas.drawLine(cx - r * 0.95f, cy, cx + r * 0.95f, cy, level)

        // Truck, tilted to the live angle
        canvas.save()
        canvas.rotate(if (kind == Kind.ROLL) angle else -angle, cx, cy)
        needle.color = color
        needle.strokeWidth = r * 0.04f
        canvas.drawLine(cx, cy - r, cx, cy - r * 0.78f, needle)
        body.color = color
        val s = r * 0.62f
        if (kind == Kind.ROLL) drawRear(canvas, cx, cy, s) else drawSide(canvas, cx, cy, s)
        canvas.restore()

        // Readout
        val shown = angle.roundToInt()
        big.color = color
        big.textSize = textArea * 0.48f
        canvas.drawText("${abs(shown)}°", cx, h - textArea * 0.42f, big)
        small.textSize = textArea * 0.20f
        val label = if (kind == Kind.ROLL) {
            when {
                shown > 0 -> "ROLL · leaning right"
                shown < 0 -> "ROLL · leaning left"
                else -> "ROLL · level"
            }
        } else {
            when {
                shown > 0 -> "PITCH · nose up"
                shown < 0 -> "PITCH · nose down"
                else -> "PITCH · level"
            }
        }
        canvas.drawText(label, cx, h - textArea * 0.08f, small)
    }

    /** Pickup seen from behind. Coordinates are in units of [s], centred on (cx, cy). */
    private fun drawRear(c: Canvas, cx: Float, cy: Float, s: Float) {
        fun x(v: Float) = cx + v * s
        fun y(v: Float) = cy + v * s
        c.drawRoundRect(RectF(x(-0.78f), y(0.05f), x(-0.50f), y(0.42f)), s * 0.06f, s * 0.06f, wheel)
        c.drawRoundRect(RectF(x(0.50f), y(0.05f), x(0.78f), y(0.42f)), s * 0.06f, s * 0.06f, wheel)
        val p = Path().apply {
            moveTo(x(-0.48f), y(-0.62f))
            lineTo(x(0.48f), y(-0.62f))
            lineTo(x(0.56f), y(-0.24f))
            lineTo(x(0.84f), y(-0.24f))
            lineTo(x(0.84f), y(0.16f))
            lineTo(x(-0.84f), y(0.16f))
            lineTo(x(-0.84f), y(-0.24f))
            lineTo(x(-0.56f), y(-0.24f))
            close()
        }
        c.drawPath(p, body)
        c.drawRoundRect(RectF(x(-0.38f), y(-0.55f), x(0.38f), y(-0.32f)), s * 0.04f, s * 0.04f, glass)
        c.drawRect(RectF(x(-0.74f), y(-0.12f), x(-0.58f), y(0.0f)), glass)
        c.drawRect(RectF(x(0.58f), y(-0.12f), x(0.74f), y(0.0f)), glass)
    }

    /** Pickup seen from the side, front to the right. */
    private fun drawSide(c: Canvas, cx: Float, cy: Float, s: Float) {
        fun x(v: Float) = cx + v * s
        fun y(v: Float) = cy + v * s
        val p = Path().apply {
            moveTo(x(-1.0f), y(0.14f))
            lineTo(x(-1.0f), y(-0.22f))
            lineTo(x(-0.18f), y(-0.22f))
            lineTo(x(-0.12f), y(-0.58f))
            lineTo(x(0.34f), y(-0.58f))
            lineTo(x(0.52f), y(-0.24f))
            lineTo(x(0.94f), y(-0.18f))
            lineTo(x(1.0f), y(-0.02f))
            lineTo(x(1.0f), y(0.14f))
            close()
        }
        c.drawPath(p, body)
        val win = Path().apply {
            moveTo(x(-0.05f), y(-0.50f))
            lineTo(x(0.30f), y(-0.50f))
            lineTo(x(0.42f), y(-0.27f))
            lineTo(x(-0.08f), y(-0.27f))
            close()
        }
        c.drawPath(win, glass)
        c.drawCircle(x(-0.60f), y(0.18f), s * 0.21f, wheel)
        c.drawCircle(x(0.62f), y(0.18f), s * 0.21f, wheel)
    }
}
