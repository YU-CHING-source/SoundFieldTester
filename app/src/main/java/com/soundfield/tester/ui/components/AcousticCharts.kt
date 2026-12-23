package com.soundfield.tester.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundfield.tester.dsp.FftProcessor
import com.soundfield.tester.model.RoomModePeak
import com.soundfield.tester.model.Rt60BandResult
import com.soundfield.tester.ui.theme.AcousticColors
import kotlin.math.ln

private const val MIN_DB_DISPLAY = 15f
private const val MAX_DB_DISPLAY = 105f

@Composable
fun ThirdOctaveRtaCanvas(
    levelsSpl: List<Float>,
    peakHoldSpl: List<Float>,
    showPeakHold: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 26.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }

        // Horizontal dB grid lines
        val gridDbs = listOf(20f, 40f, 60f, 80f, 100f)
        for (db in gridDbs) {
            val norm = ((db - MIN_DB_DISPLAY) / (MAX_DB_DISPLAY - MIN_DB_DISPLAY)).coerceIn(0f, 1f)
            val y = topPad + chartH * (1f - norm)
            drawLine(
                color = AcousticColors.Border.copy(alpha = 0.65f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText(
                "${db.toInt()}",
                leftPad - 6.dp.toPx(),
                y + 3.dp.toPx(),
                labelPaint
            )
        }

        val count = levelsSpl.size.coerceAtLeast(1)
        val slotW = chartW / count
        val barW = (slotW * 0.74f).coerceAtLeast(2f)
        val barBrush = Brush.verticalGradient(
            colors = listOf(
                AcousticColors.Coral,
                AcousticColors.Amber,
                AcousticColors.Cyan,
                AcousticColors.Emerald
            ),
            startY = topPad,
            endY = topPad + chartH
        )

        val freqLabelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        val labeledIndices = setOf(2, 5, 8, 11, 14, 17, 20, 23, 26, 29)

        for (i in 0 until count) {
            val xCenter = leftPad + i * slotW + slotW * 0.5f
            val xLeft = xCenter - barW * 0.5f

            val level = levelsSpl.getOrElse(i) { 0f }
            val norm = ((level - MIN_DB_DISPLAY) / (MAX_DB_DISPLAY - MIN_DB_DISPLAY)).coerceIn(0f, 1f)
            val barH = chartH * norm
            val barTop = topPad + chartH - barH

            if (barH > 1f) {
                drawRoundRect(
                    brush = barBrush,
                    topLeft = Offset(xLeft, barTop),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }

            if (showPeakHold && i < peakHoldSpl.size) {
                val pNorm = ((peakHoldSpl[i] - MIN_DB_DISPLAY) / (MAX_DB_DISPLAY - MIN_DB_DISPLAY)).coerceIn(0f, 1f)
                if (pNorm > 0.02f) {
                    val py = topPad + chartH * (1f - pNorm)
                    drawLine(
                        color = AcousticColors.TextPrimary.copy(alpha = 0.85f),
                        start = Offset(xLeft, py),
                        end = Offset(xLeft + barW, py),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            if (i in labeledIndices && i < FftProcessor.THIRD_OCTAVE_LABELS.size) {
                drawContext.canvas.nativeCanvas.drawText(
                    FftProcessor.THIRD_OCTAVE_LABELS[i],
                    xCenter,
                    size.height - 8.dp.toPx(),
                    freqLabelPaint
                )
            }
        }
    }
}

@Composable
fun FftCurveCanvas(
    logSpectrumSpl: List<Float>,
    logPeakSpl: List<Float>,
    showPeakHold: Boolean,
    roomModePeaks: List<RoomModePeak>,
    modifier: Modifier = Modifier,
    height: Dp = 230.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 26.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val logMin = ln(20f)
        val logMax = ln(20000f)
        fun freqToX(freq: Float): Float {
            val frac = ((ln(freq.coerceIn(20f, 20000f)) - logMin) / (logMax - logMin)).coerceIn(0f, 1f)
            return leftPad + frac * chartW
        }

        fun dbToY(db: Float): Float {
            val norm = ((db - MIN_DB_DISPLAY) / (MAX_DB_DISPLAY - MIN_DB_DISPLAY)).coerceIn(0f, 1f)
            return topPad + chartH * (1f - norm)
        }

        // Shade low-frequency room-mode zone (35 Hz - 300 Hz)
        val modeLeft = freqToX(35f)
        val modeRight = freqToX(300f)
        drawRect(
            color = AcousticColors.Amber.copy(alpha = 0.06f),
            topLeft = Offset(modeLeft, topPad),
            size = Size(modeRight - modeLeft, chartH)
        )

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        val freqPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }

        // Horizontal dB lines
        for (db in listOf(20f, 40f, 60f, 80f, 100f)) {
            val y = dbToY(db)
            drawLine(
                color = AcousticColors.Border.copy(alpha = 0.6f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText("${db.toInt()}", leftPad - 6.dp.toPx(), y + 3.dp.toPx(), labelPaint)
        }

        // Vertical log frequency lines
        val freqTicks = listOf(31.5f to "31.5", 63f to "63", 125f to "125", 250f to "250", 500f to "500", 1000f to "1k", 2000f to "2k", 4000f to "4k", 8000f to "8k", 16000f to "16k")
        for ((f, text) in freqTicks) {
            val x = freqToX(f)
            drawLine(
                color = AcousticColors.Border.copy(alpha = 0.4f),
                start = Offset(x, topPad),
                end = Offset(x, topPad + chartH),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText(text, x, size.height - 8.dp.toPx(), freqPaint)
        }

        if (logSpectrumSpl.size >= 2) {
            // Peak hold curve
            if (showPeakHold && logPeakSpl.size == logSpectrumSpl.size) {
                val peakPath = Path()
                for (i in logPeakSpl.indices) {
                    val x = leftPad + (i.toFloat() / (logPeakSpl.lastIndex)) * chartW
                    val y = dbToY(logPeakSpl[i])
                    if (i == 0) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
                }
                drawPath(
                    path = peakPath,
                    color = AcousticColors.Amber.copy(alpha = 0.55f),
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }

            // Live FFT curve + gradient fill
            val linePath = Path()
            val fillPath = Path()
            for (i in logSpectrumSpl.indices) {
                val x = leftPad + (i.toFloat() / (logSpectrumSpl.lastIndex)) * chartW
                val y = dbToY(logSpectrumSpl[i])
                if (i == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, topPad + chartH)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(leftPad + chartW, topPad + chartH)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        AcousticColors.Cyan.copy(alpha = 0.35f),
                        AcousticColors.Cyan.copy(alpha = 0.02f)
                    ),
                    startY = topPad,
                    endY = topPad + chartH
                )
            )
            drawPath(
                path = linePath,
                color = AcousticColors.Cyan,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Room mode peak markers
        for (peak in roomModePeaks) {
            val px = freqToX(peak.frequencyHz)
            val py = dbToY(peak.levelDb)
            drawCircle(
                color = AcousticColors.Coral,
                radius = 4.dp.toPx(),
                center = Offset(px, py)
            )
        }
    }
}

@Composable
fun WaterfallCanvas(
    rows: List<FloatArray>,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 8.dp.toPx()
        val bottomPad = 8.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        if (rows.isEmpty()) return@Canvas

        val maxRows = 48
        val rowH = chartH / maxRows
        val cols = rows.first().size.coerceAtLeast(1)
        val colW = chartW / cols

        for (r in rows.indices) {
            val row = rows[r]
            val y = topPad + r * rowH
            for (c in 0 until cols) {
                val db = row[c]
                val norm = ((db - 20f) / 75f).coerceIn(0f, 1f)
                if (norm > 0.04f) {
                    drawRect(
                        color = heatMapColor(norm),
                        topLeft = Offset(leftPad + c * colW, y),
                        size = Size(colW + 0.6f, rowH + 0.6f)
                    )
                }
            }
        }
    }
}

private fun heatMapColor(t: Float): Color {
    return when {
        t < 0.25f -> {
            val f = t / 0.25f
            Color(red = 0.03f, green = 0.08f + 0.22f * f, blue = 0.18f + 0.35f * f)
        }
        t < 0.55f -> {
            val f = (t - 0.25f) / 0.30f
            Color(red = 0.0f, green = 0.30f + 0.60f * f, blue = 0.53f + 0.45f * f)
        }
        t < 0.80f -> {
            val f = (t - 0.55f) / 0.25f
            Color(red = f, green = 0.90f - 0.20f * f, blue = 0.98f * (1f - f))
        }
        else -> {
            val f = (t - 0.80f) / 0.20f
            Color(red = 1.0f, green = 0.70f * (1f - f), blue = 0.15f * f)
        }
    }
}

@Composable
fun SplTrendCanvas(
    history: List<Float>,
    leqDb: Float,
    modifier: Modifier = Modifier,
    height: Dp = 175.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 40.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 18.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val minDb = 20f
        val maxDb = 110f
        fun dbToY(db: Float): Float {
            val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
            return topPad + chartH * (1f - norm)
        }

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }

        for (db in listOf(30f, 50f, 70f, 90f, 110f)) {
            val y = dbToY(db)
            drawLine(
                color = AcousticColors.Border.copy(alpha = 0.55f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText("${db.toInt()}", leftPad - 6.dp.toPx(), y + 3.dp.toPx(), labelPaint)
        }

        if (leqDb > 1f) {
            val leqY = dbToY(leqDb)
            drawLine(
                color = AcousticColors.Amber.copy(alpha = 0.75f),
                start = Offset(leftPad, leqY),
                end = Offset(leftPad + chartW, leqY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            )
        }

        if (history.size >= 2) {
            val path = Path()
            val fill = Path()
            val maxPoints = 120
            val startXOffset = (maxPoints - history.size).coerceAtLeast(0)
            for (i in history.indices) {
                val x = leftPad + ((startXOffset + i).toFloat() / (maxPoints - 1)) * chartW
                val y = dbToY(history[i])
                if (i == 0) {
                    path.moveTo(x, y)
                    fill.moveTo(x, topPad + chartH)
                    fill.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fill.lineTo(x, y)
                }
            }
            val lastX = leftPad + ((startXOffset + history.lastIndex).toFloat() / (maxPoints - 1)) * chartW
            fill.lineTo(lastX, topPad + chartH)
            fill.close()

            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        AcousticColors.Emerald.copy(alpha = 0.32f),
                        AcousticColors.Emerald.copy(alpha = 0.02f)
                    ),
                    startY = topPad,
                    endY = topPad + chartH
                )
            )
            drawPath(
                path = path,
                color = AcousticColors.Emerald,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun Rt60DecayCanvas(
    edcCurveDb: List<Float>,
    durationSeconds: Float,
    modifier: Modifier = Modifier,
    height: Dp = 175.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 24.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun dbToY(db: Float): Float {
            val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
            return topPad + chartH * (1f - norm)
        }

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        val xPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.dp.toPx()
            textAlign = Paint.Align.CENTER
        }

        // Reference dB lines (0, -20, -40, -60) + highlighted -5 & -25 regression band
        for (db in listOf(0f, -20f, -40f, -60f)) {
            val y = dbToY(db)
            drawLine(
                color = AcousticColors.Border.copy(alpha = 0.6f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText("${db.toInt()}", leftPad - 6.dp.toPx(), y + 3.dp.toPx(), labelPaint)
        }

        for (refDb in listOf(-5f, -25f, -35f)) {
            val y = dbToY(refDb)
            drawLine(
                color = AcousticColors.Amber.copy(alpha = 0.45f),
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
        }

        // Time axis labels
        for (i in 0..4) {
            val frac = i / 4f
            val x = leftPad + frac * chartW
            val tLabel = "${"%.2f".format(durationSeconds * frac)}s"
            drawContext.canvas.nativeCanvas.drawText(tLabel, x, size.height - 6.dp.toPx(), xPaint)
        }

        if (edcCurveDb.size >= 2) {
            val path = Path()
            for (i in edcCurveDb.indices) {
                val x = leftPad + (i.toFloat() / edcCurveDb.lastIndex) * chartW
                val y = dbToY(edcCurveDb[i])
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = AcousticColors.Cyan,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun Rt60OctaveBarsCanvas(
    bands: List<Rt60BandResult>,
    modifier: Modifier = Modifier,
    height: Dp = 175.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(AcousticColors.BgPrimary)
            .border(1.dp, AcousticColors.Border, RoundedCornerShape(12.dp))
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 16.dp.toPx()
        val bottomPad = 26.dp.toPx()

        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val maxSec = maxOf(1.2f, (bands.mapNotNull { it.rt60Seconds }.maxOrNull() ?: 1.0f) * 1.15f)
        fun secToY(s: Float): Float {
            val norm = (s / maxSec).coerceIn(0f, 1f)
            return topPad + chartH * (1f - norm)
        }

        // Ideal listening room target zone (0.25s - 0.50s)
        val idealTop = secToY(0.50f)
        val idealBottom = secToY(0.25f)
        drawRect(
            color = AcousticColors.Emerald.copy(alpha = 0.12f),
            topLeft = Offset(leftPad, idealTop),
            size = Size(chartW, (idealBottom - idealTop).coerceAtLeast(0f))
        )

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        val valuePaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#F0F6FC")
            textSize = 10.dp.toPx()
            textAlign = Paint.Align.CENTER
        }
        val xPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#8B949E")
            textSize = 9.5.dp.toPx()
            textAlign = Paint.Align.CENTER
        }

        for (sec in listOf(0.25f, 0.5f, 0.75f, 1.0f)) {
            if (sec <= maxSec) {
                val y = secToY(sec)
                drawLine(
                    color = AcousticColors.Border.copy(alpha = 0.55f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + chartW, y),
                    strokeWidth = 1.dp.toPx()
                )
                drawContext.canvas.nativeCanvas.drawText("${"%.2f".format(sec)}s", leftPad - 5.dp.toPx(), y + 3.dp.toPx(), labelPaint)
            }
        }

        if (bands.isEmpty()) return@Canvas

        val slotW = chartW / bands.size
        val barW = (slotW * 0.52f).coerceAtLeast(10f)

        for (i in bands.indices) {
            val band = bands[i]
            val xCenter = leftPad + i * slotW + slotW * 0.5f
            val rt = band.rt60Seconds
            if (rt != null) {
                val yTop = secToY(rt)
                val barH = (topPad + chartH - yTop).coerceAtLeast(2f)
                val barColor = when {
                    rt in 0.22f..0.52f -> AcousticColors.Emerald
                    rt < 0.22f -> AcousticColors.Cyan
                    rt <= 0.75f -> AcousticColors.Amber
                    else -> AcousticColors.Coral
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(xCenter - barW * 0.5f, yTop),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "${"%.2f".format(rt)}s",
                    xCenter,
                    (yTop - 5.dp.toPx()).coerceAtLeast(12.dp.toPx()),
                    valuePaint
                )
            } else {
                drawContext.canvas.nativeCanvas.drawText(
                    "—",
                    xCenter,
                    topPad + chartH - 8.dp.toPx(),
                    valuePaint
                )
            }
            drawContext.canvas.nativeCanvas.drawText(
                band.label,
                xCenter,
                size.height - 7.dp.toPx(),
                xPaint
            )
        }
    }
}
