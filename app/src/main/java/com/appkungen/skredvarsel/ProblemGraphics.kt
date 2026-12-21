package com.appkungen.skredvarsel

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.appkungen.varsomwidget.R

private const val EXPOSED = 0xFFD7263D.toInt()
private const val NOT_EXPOSED = 0xFFDADDE2.toInt()

private fun View.dp(v: Float) = v * resources.displayMetrics.density

/** Faregradsskala langs kanten av varselkortet: nivåene over dagens fargelagt, slik Varsom viser det. */
class DangerScaleView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var level: Int = 0
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        if (level !in 1..4) return
        val seg = height / 5f
        for (l in level + 1..5) {
            paint.color = ContextCompat.getColor(context, colorRes(l))
            val top = (5 - l) * seg
            canvas.drawRect(0f, top, width.toFloat(), top + seg, paint)
        }
    }

    private fun colorRes(l: Int) = when (l) {
        2 -> R.color.danger_2; 3 -> R.color.danger_3; 4 -> R.color.danger_4; else -> R.color.danger_5
    }
}

/** Kompassrose med utsatte himmelretninger i rødt. Kode «11110001» = N, NØ, Ø, SØ, S, SV, V, NV. */
class ExpositionRoseView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var code: String = ""
        set(v) { field = v; invalidate() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF8A9099.toInt() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; color = 0xFF5F6670.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        val pad = dp(9f)
        val r = minOf(width, height) / 2f - pad
        val cx = width / 2f; val cy = height / 2f
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        line.strokeWidth = dp(1.5f); ring.strokeWidth = dp(1f)
        for (i in 0 until 8) {
            fill.color = if (code.getOrNull(i) == '1') EXPOSED else NOT_EXPOSED
            canvas.drawArc(oval, -90f - 22.5f + 45f * i, 45f, true, fill)
        }
        for (i in 0 until 8) {
            val a = Math.toRadians(-90.0 - 22.5 + 45.0 * i)
            canvas.drawLine(cx, cy, cx + r * Math.cos(a).toFloat(), cy + r * Math.sin(a).toFloat(), line)
        }
        canvas.drawCircle(cx, cy, r, ring)
        label.textSize = dp(9f)
        val names = resources.getStringArray(R.array.aspects)
        val off = r + pad / 2 + dp(0.5f)
        val fm = label.fontMetrics; val mid = -(fm.ascent + fm.descent) / 2
        canvas.drawText(names[0], cx, cy - off + mid, label)
        canvas.drawText(names[4], cx, cy + off + mid, label)
        canvas.drawText(names[2], cx + off, cy + mid, label)
        canvas.drawText(names[6], cx - off, cy + mid, label)
    }
}

/**
 * Fjellsilhuett med utsatt høyde i rødt.
 * fill: 1 = over høyde 1, 2 = under høyde 1, 3 = mellom høyde 1 og 2, 4 = over høyde 1 og under høyde 2.
 */
class HeightView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var fill: Int = 0
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val mountain = Path().apply {
            moveTo(0f, h); lineTo(w * 0.32f, h * 0.38f); lineTo(w * 0.44f, h * 0.5f)
            lineTo(w * 0.62f, h * 0.08f); lineTo(w, h); close()
        }
        canvas.save(); canvas.clipPath(mountain)
        paint.color = NOT_EXPOSED; canvas.drawRect(0f, 0f, w, h, paint)
        paint.color = EXPOSED
        val upper = h * 0.42f; val lower = h * 0.68f
        when (fill) {
            1 -> canvas.drawRect(0f, 0f, w, upper + (lower - upper) / 2, paint)
            2 -> canvas.drawRect(0f, upper + (lower - upper) / 2, w, h, paint)
            3 -> canvas.drawRect(0f, upper, w, lower, paint)
            4 -> { canvas.drawRect(0f, 0f, w, upper, paint); canvas.drawRect(0f, lower, w, h, paint) }
        }
        canvas.restore()
    }
}

/** Eget ikon per type skredproblem (NVE-type-id). */
object ProblemIcons {
    fun forType(typeId: Int?, name: String?): Int {
        val n = name.orEmpty().lowercase()
        return when {
            typeId == 10 || "fokk" in n || "wind" in n -> R.drawable.ic_problem_wind
            typeId == 30 || typeId == 37 || "vedvarende" in n || "persistent" in n -> R.drawable.ic_problem_layers
            typeId == 45 || typeId == 50 || "våt" in n || "wet" in n -> R.drawable.ic_problem_wet
            typeId == 3 || typeId == 7 || "nysnø" in n || "new snow" in n -> R.drawable.ic_problem_snow
            else -> R.drawable.ic_problem_glide
        }
    }
}
