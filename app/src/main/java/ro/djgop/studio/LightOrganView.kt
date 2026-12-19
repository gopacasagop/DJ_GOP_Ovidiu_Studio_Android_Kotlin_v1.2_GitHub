package ro.djgop.studio

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

object OrganPalette {
    val modeNames = arrayOf(
        "01. Segmente Neon Multi-Color (50% / 15% Galben / Roșu)",
        "02. Segmente Clasic LED (Albastru → Galben → Roșu)",
        "03. Segmente Verde → Portocaliu + Vârf Roșu",
        "04. Neon Continuu Multi-Color + Vârf Roșu",
        "05. Orizontal Segmente Neon Multi-Color",
        "06. VU-Metre Studio Stereo L/R — Multi-Color",
        "07. VU-Metre Studio Stereo L/R — Albastru 60% / Galben 20% / Roșu 20%",
        "08. VU-Metre Studio Stereo L/R — Verde 60% / Galben 20% / Roșu 20%",
        "09. VU-Metre Studio Stereo L/R — Bleo 60% / Galben 20% / Roșu 20%",
        "10. VU-Metre Studio Stereo L/R — 20% Albastru/Verde/Bleo/Galben/Roșu",
        "11. VU-Metre Studio Stereo L/R — Mov 60% / Galben 20% / Roșu 20%",
        "12. Neon Continuu — Albastru 60% / Galben 20% / Roșu 20%",
        "13. Neon Continuu — Verde 60% / Galben 20% / Roșu 20%",
        "14. Neon Continuu — Bleo 60% / Galben 20% / Roșu 20%",
        "15. Neon Continuu — 20% Albastru/Verde/Bleo/Galben/Roșu"
    )

    val neonBlue = Color.rgb(0, 120, 255)
    val neonBleo = Color.rgb(56, 220, 255)
    val neonCyan = Color.rgb(0, 245, 255)
    val neonGreen = Color.rgb(16, 255, 110)
    val neonPurple = Color.rgb(192, 60, 255)
    val neonYellow = Color.rgb(255, 230, 0)
    val neonOrange = Color.rgb(255, 130, 0)
    val softRed = Color.rgb(185, 45, 55)
    val brightRed = Color.rgb(255, 25, 35)
    val classicBlue = Color.rgb(59, 130, 246)

    fun colorFor(mode: Int, ratio: Float, isTop: Boolean): Int {
        if (isTop) return brightRed
        return when (mode) {
            0, 3, 4, 5 -> when {
                ratio >= 0.65f -> softRed
                ratio >= 0.50f -> neonYellow
                ratio < 0.125f -> neonBlue
                ratio < 0.25f -> neonCyan
                ratio < 0.375f -> neonGreen
                else -> neonPurple
            }
            1 -> when {
                ratio > 0.85f -> softRed
                ratio > 0.65f -> neonOrange
                ratio > 0.45f -> neonYellow
                else -> classicBlue
            }
            2 -> when {
                ratio > 0.80f -> softRed
                ratio > 0.50f -> neonOrange
                else -> neonGreen
            }
            6, 11 -> c602020(ratio, neonBlue)
            7, 12 -> c602020(ratio, neonGreen)
            8, 13 -> c602020(ratio, neonBleo)
            9, 14 -> when {
                ratio >= 0.80f -> brightRed
                ratio >= 0.60f -> neonYellow
                ratio >= 0.40f -> neonBleo
                ratio >= 0.20f -> neonGreen
                else -> neonBlue
            }
            10 -> c602020(ratio, neonPurple)
            else -> neonCyan
        }
    }

    private fun c602020(r: Float, base: Int): Int = when {
        r >= 0.80f -> brightRed
        r >= 0.60f -> neonYellow
        else -> base
    }

    fun isContinuous(mode: Int) = mode == 3 || mode >= 11
    fun isStereoVu(mode: Int) = mode in 5..10
}

class LightOrganView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val numBars = 36
    private val bars = FloatArray(numBars)
    private val peaks = FloatArray(numBars)
    private var peakL = 0f
    private var peakR = 0f
    private var phase = 0.0

    var mode: Int = 0
    var activeLevel: Float = 0f

    fun tick(isPlaying: Boolean, volumeLevel: Float) {
        activeLevel = if (isPlaying) volumeLevel.coerceIn(0.15f, 1f) else 0f
        phase += 0.28
        if (isPlaying) {
            for (i in 0 until numBars) {
                val freqShape = if (i < 6) 1.0f else if (i < 20) 0.88f else 0.72f
                val wave = (0.45 + 0.35 * sin(phase + i * 0.45) + 0.20 * sin(phase * 1.9 - i * 0.27)).toFloat()
                val jitter = Random.nextFloat() * 0.32f
                val target = ((wave * 0.68f + jitter) * freqShape * activeLevel).coerceIn(0.05f, 1f)
                bars[i] = if (target > bars[i]) target else bars[i] * 0.74f + target * 0.26f
                peaks[i] = max(bars[i], (peaks[i] - 0.025f).coerceAtLeast(0f))
            }
            peakL = max(bars.slice(0..11).average().toFloat() * 1.15f, peakL * 0.82f).coerceIn(0f, 1f)
            peakR = max(bars.slice(6..17).average().toFloat() * 1.12f, peakR * 0.82f).coerceIn(0f, 1f)
        } else {
            for (i in 0 until numBars) {
                bars[i] = (bars[i] * 0.72f).let { if (it < 0.01f) 0f else it }
                peaks[i] = (peaks[i] - 0.03f).coerceAtLeast(0f)
            }
            peakL *= 0.75f
            peakR *= 0.75f
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return
        canvas.drawColor(Color.rgb(2, 6, 23))

        if (OrganPalette.isStereoVu(mode)) {
            drawStereoVu(canvas, w, h)
            return
        }

        val pad = 4f
        val gap = 4f
        val barW = max(3f, (w - pad * 2 - gap * (numBars - 1)) / numBars)
        val uh = max(10f, h - pad * 2)

        for (i in 0 until numBars) {
            val x = pad + i * (barW + gap)
            val v = bars[i]
            val pk = peaks[i]

            if (OrganPalette.isContinuous(mode)) {
                val bh = v * uh
                if (bh > 2f) {
                    val slices = max(6, (bh / 4f).toInt())
                    val sh = bh / slices
                    for (s in 0 until slices) {
                        val r = ((s + 0.5f) * sh) / uh
                        paint.color = OrganPalette.colorFor(mode, r, s == slices - 1 && v > 0.15f)
                        canvas.drawRect(x, h - pad - (s + 1) * sh, x + barW, h - pad - s * sh + 1f, paint)
                    }
                }
            } else {
                val segH = 10f
                val segGap = 4f
                val step = segH + segGap
                val maxS = max(1, (uh / step).toInt())
                val actS = (v * maxS).toInt()
                for (s in 0 until actS) {
                    val r = (s + 0.5f) / maxS
                    paint.color = OrganPalette.colorFor(mode, r, s == maxS - 1 || (s == actS - 1 && r >= 0.9f))
                    val bottom = h - pad - s * step
                    canvas.drawRect(x, bottom - segH, x + barW, bottom, paint)
                }
            }

            if (pk > 0.02f) {
                val pkY = max(pad, h - pad - pk * uh)
                paint.color = OrganPalette.brightRed
                canvas.drawRect(x, pkY, x + barW, pkY + 8f, paint)
            }
        }
    }

    private fun drawStereoVu(canvas: Canvas, w: Float, h: Float) {
        val pad = 10f
        val barH = max(18f, (h - pad * 3) / 2f)
        val uw = max(20f, w - pad * 2)
        val lvls = floatArrayOf(peakL, peakR)
        val segs = 38
        val sw = (uw - (segs - 1) * 4f) / segs

        for (c in 0..1) {
            val y = pad + c * (barH + pad)
            paint.color = Color.argb(170, 15, 23, 42)
            canvas.drawRect(pad, y, pad + uw, y + barH, paint)
            val act = (lvls[c] * segs).toInt()
            for (s in 0 until act) {
                paint.color = OrganPalette.colorFor(mode, (s + 0.5f) / segs, s == segs - 1)
                val sx = pad + s * (sw + 4f)
                canvas.drawRect(sx, y + 3f, sx + sw, y + barH - 3f, paint)
            }
        }
    }
}
