package com.soundfield.tester.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundfield.tester.dsp.SpatialFieldProcessor
import com.soundfield.tester.model.SpatialFieldSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

object HaloPalette {
    val DeepBg = Color(0xFF061326)
    val PanelBg = Color(0xFF0A1D36)
    val GridBlue = Color(0xFF1E4C7A)
    val GridBright = Color(0xFF3474B4)
    val CyanGlow = Color(0xFF2CE8FF)
    val ElectricBlue = Color(0xFF1D8CFF)
    val MagentaFill = Color(0xFFD060F5)
    val MagentaStroke = Color(0xFFF3B5FF)
    val MeterRed = Color(0xFFFF4D6D)
    val MeterCyan = Color(0xFF39D5FF)
    val LabelIce = Color(0xFF8BBCE8)
}

/**
 * 360° Polar Location Haze Radar inspired by NUGEN Halo Vision.
 */
@Composable
fun HaloLocationRadarCanvas(
    spatial: SpatialFieldSnapshot,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(HaloPalette.DeepBg)
            .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(12.dp))
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val radius = (minOf(size.width, size.height) * 0.43f).coerceAtLeast(10f)

        // Outer circular dark face
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0A213F), Color(0xFF030B17)),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )

        // Glowing polar haze clouds per angular sector
        val sectors = spatial.polarHaze
        val count = sectors.size
        if (count > 0) {
            for (i in 0 until count) {
                val intensity = sectors[i].coerceIn(0f, 1f)
                if (intensity <= 0.03f) continue

                // 0 deg = top (12 o'clock), clockwise
                val angleRad = (i * (360.0 / count) - 90.0) * PI / 180.0
                val lobeDist = radius * (0.28f + 0.50f * intensity)
                val lx = cx + (cos(angleRad) * lobeDist).toFloat()
                val ly = cy + (sin(angleRad) * lobeDist).toFloat()
                val cloudRadius = radius * (0.26f + 0.24f * intensity)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HaloPalette.CyanGlow.copy(alpha = 0.26f * intensity),
                            HaloPalette.ElectricBlue.copy(alpha = 0.14f * intensity),
                            Color.Transparent
                        ),
                        center = Offset(lx, ly),
                        radius = cloudRadius
                    ),
                    radius = cloudRadius,
                    center = Offset(lx, ly)
                )
            }
        }

        // Central luminous core proportional to overall acoustic presence
        val avgEnergy = if (sectors.isNotEmpty()) sectors.average().toFloat() else 0f
        if (avgEnergy > 0.04f) {
            val coreR = radius * (0.25f + 0.35f * avgEnergy)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFB3F8FF).copy(alpha = 0.48f * avgEnergy),
                        HaloPalette.CyanGlow.copy(alpha = 0.22f * avgEnergy),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = coreR
                ),
                radius = coreR,
                center = Offset(cx, cy)
            )
        }

        // Concentric radar rings
        for (frac in listOf(0.33f, 0.66f, 1.0f)) {
            drawCircle(
                color = if (frac == 1.0f) HaloPalette.GridBright else HaloPalette.GridBlue.copy(alpha = 0.8f),
                radius = radius * frac,
                center = Offset(cx, cy),
                style = Stroke(width = if (frac == 1.0f) 1.5.dp.toPx() else 1.dp.toPx())
            )
        }

        // Surround speaker-style radial spokes (0°, ±45°, ±120°, 180°)
        val spokeAngles = listOf(-90.0, -45.0, 30.0, 150.0, -135.0)
        for (deg in spokeAngles) {
            val rad = deg * PI / 180.0
            drawLine(
                color = HaloPalette.GridBright.copy(alpha = 0.65f),
                start = Offset(cx, cy),
                end = Offset(
                    cx + (cos(rad) * radius).toFloat(),
                    cy + (sin(rad) * radius).toFloat()
                ),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Dominant direction vector indicator when stereo is active
        if (spatial.isTrueStereo && avgEnergy > 0.08f) {
            val domRad = (spatial.dominantAngleDeg - 90.0) * PI / 180.0
            val dist = radius * (0.25f + 0.62f * avgEnergy)
            val dx = cx + (cos(domRad) * dist).toFloat()
            val dy = cy + (sin(domRad) * dist).toFloat()
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 3.5.dp.toPx(),
                center = Offset(dx, dy)
            )
        }

        // Cardinal spatial labels
        val paint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        drawContext.canvas.nativeCanvas.drawText("C", cx, cy - radius - 4.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("L", cx - radius - 8.dp.toPx(), cy + 3.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("R", cx + radius + 8.dp.toPx(), cy + 3.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("SURR", cx, cy + radius + 11.dp.toPx(), paint)
    }
}

/**
 * Concentric Frequency Haze Scope (inner = Sub/Bass, outer = Presence/Air).
 */
@Composable
fun HaloFrequencyRingsCanvas(
    freqRingHaze: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(HaloPalette.DeepBg)
            .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(12.dp))
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = (minOf(size.width, size.height) * 0.43f).coerceAtLeast(10f)

        drawCircle(
            color = Color(0xFF040D1B),
            radius = maxR,
            center = Offset(cx, cy)
        )

        val ringCount = freqRingHaze.size.coerceAtLeast(1)
        val ringWidth = maxR / ringCount

        // Draw glowing concentric frequency bands from outer to inner
        for (i in ringCount - 1 downTo 0) {
            val energy = freqRingHaze[i].coerceIn(0f, 1f)
            val rMid = (i + 0.55f) * ringWidth
            val ringColor = when (i) {
                0, 1 -> HaloPalette.ElectricBlue
                2, 3 -> HaloPalette.CyanGlow
                else -> Color(0xFF9C7BFF)
            }

            if (energy > 0.03f) {
                drawCircle(
                    color = ringColor.copy(alpha = (0.14f + 0.52f * energy).coerceAtMost(0.75f)),
                    radius = rMid,
                    center = Offset(cx, cy),
                    style = Stroke(width = ringWidth * (0.65f + 0.30f * energy))
                )
            }

            drawCircle(
                color = HaloPalette.GridBlue.copy(alpha = 0.7f),
                radius = (i + 1) * ringWidth,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Crosshair axes
        drawLine(
            color = HaloPalette.GridBlue.copy(alpha = 0.65f),
            start = Offset(cx - maxR, cy),
            end = Offset(cx + maxR, cy),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = HaloPalette.GridBlue.copy(alpha = 0.65f),
            start = Offset(cx, cy - maxR),
            end = Offset(cx, cy + maxR),
            strokeWidth = 1.dp.toPx()
        )

        val paint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        drawContext.canvas.nativeCanvas.drawText("HIGH", cx, cy - maxR - 4.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("LOW", cx, cy + 3.dp.toPx(), paint)
    }
}

/**
 * Halo-style horizontal Phase Correlation & L/R Balance luminous strip.
 */
@Composable
fun HaloCorrelationBarCanvas(
    correlation: Float,
    balance: Float,
    isTrueStereo: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 54.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(HaloPalette.DeepBg)
            .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(10.dp))
    ) {
        val leftPad = 24.dp.toPx()
        val rightPad = 24.dp.toPx()
        val w = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val topY = 12.dp.toPx()
        val barH = 16.dp.toPx()
        val midX = leftPad + w * 0.5f

        // Background meter track
        drawRoundRect(
            color = Color(0xFF040D1B),
            topLeft = Offset(leftPad, topY),
            size = Size(w, barH),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )

        // Correlation glowing cloud (-1 left -> 0 center -> +1 right)
        val corrNorm = ((correlation + 1f) * 0.5f).coerceIn(0f, 1f)
        val corrX = leftPad + corrNorm * w
        val glowColor = when {
            correlation < -0.15f -> HaloPalette.MeterRed
            correlation < 0.35f -> HaloPalette.CyanGlow
            else -> HaloPalette.ElectricBlue
        }

        // Glow band from center (0) to correlation point
        val bandLeft = minOf(midX, corrX)
        val bandW = kotlin.math.abs(corrX - midX).coerceAtLeast(6.dp.toPx())
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(glowColor.copy(alpha = 0.25f), glowColor.copy(alpha = 0.85f)),
                startX = bandLeft,
                endX = bandLeft + bandW
            ),
            topLeft = Offset(bandLeft, topY + 2.dp.toPx()),
            size = Size(bandW, barH - 4.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )

        // Halo bloom around indicator
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.85f), Color.Transparent),
                center = Offset(corrX, topY + barH * 0.5f),
                radius = 16.dp.toPx()
            ),
            radius = 16.dp.toPx(),
            center = Offset(corrX, topY + barH * 0.5f)
        )

        // Center zero tick
        drawLine(
            color = HaloPalette.GridBright,
            start = Offset(midX, topY - 2.dp.toPx()),
            end = Offset(midX, topY + barH + 2.dp.toPx()),
            strokeWidth = 1.2.dp.toPx()
        )

        // L/R Balance marker dot on bottom rail
        if (isTrueStereo) {
            val balX = leftPad + ((balance + 1f) * 0.5f).coerceIn(0f, 1f) * w
            drawCircle(
                color = Color.White,
                radius = 3.dp.toPx(),
                center = Offset(balX, topY + barH * 0.5f)
            )
        }

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        val textY = size.height - 7.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText("-1", leftPad, textY, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("0 (寬廣)", midX, textY, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("+1 (聚焦)", leftPad + w, textY, labelPaint)
    }
}

/**
 * Multi-channel & 6-Band Vertical Segmented Level Meters (cyan body + red headroom zone).
 */
@Composable
fun HaloBandMetersCanvas(
    spatial: SpatialFieldSnapshot,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(HaloPalette.DeepBg)
            .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 14.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 24.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        // Combine 4 spatial channels (L, R, M, S) + 6 frequency bands (SUB..AIR) = 10 vertical meters
        val labels = listOf("L", "R", "MID", "SID") + SpatialFieldProcessor.BAND_LABELS.toList()
        val values = listOf(
            spatial.leftSpl,
            spatial.rightSpl,
            spatial.midSpl,
            spatial.sideSpl
        ) + spatial.bandMetersSpl
        val peaks = listOf(
            spatial.leftSpl,
            spatial.rightSpl,
            spatial.midSpl,
            spatial.sideSpl
        ) + spatial.bandPeaksSpl

        val totalBars = labels.size
        val slotW = chartW / totalBars
        val barW = (slotW * 0.56f).coerceAtLeast(6.dp.toPx())
        val redZoneHeight = chartH * 0.22f

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }

        // Divider between L/R/M/S and 6-band meters
        val dividerX = leftPad + slotW * 4f
        drawLine(
            color = HaloPalette.GridBright.copy(alpha = 0.6f),
            start = Offset(dividerX, topPad),
            end = Offset(dividerX, topPad + chartH),
            strokeWidth = 1.dp.toPx()
        )

        for (i in 0 until totalBars) {
            val cx = leftPad + i * slotW + slotW * 0.5f
            val bx = cx - barW * 0.5f

            // Background meter slot with subtle top red headroom zone (like Halo Vision)
            drawRoundRect(
                color = HaloPalette.MeterRed.copy(alpha = 0.22f),
                topLeft = Offset(bx, topPad),
                size = Size(barW, redZoneHeight),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
            drawRoundRect(
                color = HaloPalette.ElectricBlue.copy(alpha = 0.16f),
                topLeft = Offset(bx, topPad + redZoneHeight + 2.dp.toPx()),
                size = Size(barW, (chartH - redZoneHeight - 2.dp.toPx()).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )

            val norm = ((values.getOrElse(i) { 0f } - 18f) / 82f).coerceIn(0f, 1f)
            val fillH = chartH * norm
            if (fillH > 1f) {
                val fillTop = topPad + chartH - fillH
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            HaloPalette.MeterRed,
                            HaloPalette.CyanGlow,
                            HaloPalette.ElectricBlue
                        ),
                        startY = topPad,
                        endY = topPad + chartH
                    ),
                    topLeft = Offset(bx, fillTop),
                    size = Size(barW, fillH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }

            // Peak cap
            val peakNorm = ((peaks.getOrElse(i) { 0f } - 18f) / 82f).coerceIn(0f, 1f)
            if (peakNorm > 0.03f) {
                val py = topPad + chartH * (1f - peakNorm)
                drawLine(
                    color = Color.White.copy(alpha = 0.9f),
                    start = Offset(bx, py),
                    end = Offset(bx + barW, py),
                    strokeWidth = 1.6.dp.toPx()
                )
            }

            drawContext.canvas.nativeCanvas.drawText(
                labels[i],
                cx,
                size.height - 7.dp.toPx(),
                labelPaint
            )
        }
    }
}

/**
 * Wide Halo-style Magenta-on-Sapphire-Grid Spectrum Analyzer (matching bottom panel of Halo Vision).
 */
@Composable
fun HaloSpectrumCanvas(
    logSpectrumSpl: List<Float>,
    logPeakSpl: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 175.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(HaloPalette.DeepBg)
            .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 10.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 24.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val minDb = 15f
        val maxDb = 105f
        fun dbToY(db: Float): Float {
            val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
            return topPad + chartH * (1f - norm)
        }

        val logMin = ln(20f)
        val logMax = ln(20000f)
        fun freqToX(freq: Float): Float {
            val frac = ((ln(freq.coerceIn(20f, 20000f)) - logMin) / (logMax - logMin)).coerceIn(0f, 1f)
            return leftPad + frac * chartW
        }

        val yPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        val xPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8BBCE8")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }

        // Crisp Halo blue horizontal grid
        for (db in listOf(20f, 40f, 60f, 80f, 100f)) {
            val y = dbToY(db)
            drawLine(
                color = HaloPalette.GridBlue.copy(alpha = 0.7f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText("${db.toInt()}", leftPad - 5.dp.toPx(), y + 3.dp.toPx(), yPaint)
        }

        // Crisp logarithmic vertical grid
        val ticks = listOf(31.5f to "31.5", 63f to "63", 125f to "125", 250f to "250", 500f to "500", 1000f to "1k", 2000f to "2k", 4000f to "4k", 8000f to "8k", 16000f to "16k")
        for ((f, label) in ticks) {
            val x = freqToX(f)
            drawLine(
                color = HaloPalette.GridBlue.copy(alpha = 0.55f),
                start = Offset(x, topPad),
                end = Offset(x, topPad + chartH),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText(label, x, size.height - 6.dp.toPx(), xPaint)
        }

        if (logSpectrumSpl.size >= 2) {
            // Subtle cyan peak envelope
            if (logPeakSpl.size == logSpectrumSpl.size) {
                val peakPath = Path()
                for (i in logPeakSpl.indices) {
                    val x = leftPad + (i.toFloat() / logPeakSpl.lastIndex) * chartW
                    val y = dbToY(logPeakSpl[i])
                    if (i == 0) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
                }
                drawPath(
                    path = peakPath,
                    color = HaloPalette.CyanGlow.copy(alpha = 0.45f),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }

            // Signature Halo magenta-violet filled spectrum body
            val fillPath = Path()
            val strokePath = Path()
            for (i in logSpectrumSpl.indices) {
                val x = leftPad + (i.toFloat() / logSpectrumSpl.lastIndex) * chartW
                val y = dbToY(logSpectrumSpl[i])
                if (i == 0) {
                    strokePath.moveTo(x, y)
                    fillPath.moveTo(x, topPad + chartH)
                    fillPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(leftPad + chartW, topPad + chartH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        HaloPalette.MagentaFill.copy(alpha = 0.78f),
                        Color(0xFF7B3CE0).copy(alpha = 0.42f),
                        Color(0xFF1D4CA8).copy(alpha = 0.14f)
                    ),
                    startY = topPad,
                    endY = topPad + chartH
                )
            )
            drawPath(
                path = strokePath,
                color = HaloPalette.MagentaStroke,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
