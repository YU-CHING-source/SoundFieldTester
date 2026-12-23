package com.soundfield.tester.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundfield.tester.model.RtaViewStyle
import com.soundfield.tester.model.SmoothingSpeed
import com.soundfield.tester.ui.components.FftCurveCanvas
import com.soundfield.tester.ui.components.MetricBox
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.components.ThirdOctaveRtaCanvas
import com.soundfield.tester.ui.components.WaterfallCanvas
import com.soundfield.tester.ui.components.formatFrequencySplit
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState

@Composable
fun RtaScreen(
    state: SoundFieldUiState,
    onSelectViewStyle: (RtaViewStyle) -> Unit,
    onSelectSmoothing: (SmoothingSpeed) -> Unit,
    onTogglePeakHold: () -> Unit,
    onResetPeakHold: () -> Unit
) {
    val (peakFreqVal, peakFreqUnit) = formatFrequencySplit(state.peakFrequencyHz)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Key numeric telemetry (fixed-height MetricBox + separated Hz/kHz unit prevents layout jumps)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricBox(
                label = "主峰頻率 (Peak)",
                value = peakFreqVal,
                unit = peakFreqUnit,
                accentColor = AcousticColors.Cyan,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "主峰音壓",
                value = "${"%.1f".format(state.peakLevelSpl)}",
                unit = "dB",
                accentColor = AcousticColors.Emerald,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "整體音壓 (${state.frequencyWeighting.label})",
                value = "${"%.1f".format(state.currentSplDb)}",
                unit = "dB",
                accentColor = AcousticColors.Amber,
                modifier = Modifier.weight(1f)
            )
        }

        // Chart view selector + Main Spectrum Display
        SectionCard(
            title = "即時頻譜分析 (20 Hz – 20 kHz)",
            subtitle = "選擇顯示模式：1/3 倍頻程柱狀圖、細緻 FFT 曲線或疊加瀑布圖"
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RtaViewStyle.entries.forEach { style ->
                    OptionPill(
                        label = style.label,
                        selected = state.rtaViewStyle == style,
                        onClick = { onSelectViewStyle(style) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (state.rtaViewStyle) {
                RtaViewStyle.THIRD_OCTAVE -> {
                    ThirdOctaveRtaCanvas(
                        levelsSpl = state.thirdOctaveSpl,
                        peakHoldSpl = state.thirdOctavePeakSpl,
                        showPeakHold = state.showPeakHold
                    )
                }
                RtaViewStyle.FFT_CURVE -> {
                    FftCurveCanvas(
                        logSpectrumSpl = state.logSpectrumSpl,
                        logPeakSpl = state.logSpectrumPeakSpl,
                        showPeakHold = state.showPeakHold,
                        roomModePeaks = state.roomModePeaks
                    )
                }
                RtaViewStyle.WATERFALL -> {
                    FftCurveCanvas(
                        logSpectrumSpl = state.logSpectrumSpl,
                        logPeakSpl = state.logSpectrumPeakSpl,
                        showPeakHold = state.showPeakHold,
                        roomModePeaks = state.roomModePeaks,
                        height = 175.dp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "瀑布圖 Waterfall（越暖色代表能量越強，最新訊號在上方）",
                        color = AcousticColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    WaterfallCanvas(rows = state.waterfallRows)
                }
            }
        }

        // Low-frequency room mode detection card (35 Hz - 300 Hz) with fixed height to prevent jumping
        SectionCard(
            title = "低頻駐波偵測 (35 – 300 Hz)",
            subtitle = "播放粉紅噪音時，若特定低頻持續出現明顯凸峰，即為空間駐波頻率"
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.roomModePeaks.isEmpty()) {
                    Text(
                        text = "目前低頻段平順，尚未偵測到顯著駐波峰點（建議播放粉紅噪音進行量測）。",
                        color = AcousticColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.roomModePeaks.forEachIndexed { idx, peak ->
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AcousticColors.Coral.copy(alpha = 0.12f))
                                    .border(1.dp, AcousticColors.Coral.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "峰點 #${idx + 1}",
                                    color = AcousticColors.TextSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                                Text(
                                    text = "${"%.0f".format(peak.frequencyHz)} Hz",
                                    color = AcousticColors.Coral,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "${"%.1f".format(peak.levelDb)} dB",
                                    color = AcousticColors.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // Smoothing & Peak Hold options
        SectionCard(title = "RTA 顯示選項") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "平滑速度",
                    color = AcousticColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmoothingSpeed.entries.forEach { speed ->
                        OptionPill(
                            label = speed.label,
                            selected = state.smoothingSpeed == speed,
                            onClick = { onSelectSmoothing(speed) },
                            accentColor = AcousticColors.Emerald
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "峰值保持 (Peak Hold)",
                    color = AcousticColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionPill(
                        label = if (state.showPeakHold) "已開啟" else "已關閉",
                        selected = state.showPeakHold,
                        onClick = onTogglePeakHold,
                        accentColor = AcousticColors.Amber
                    )
                    OptionPill(
                        label = "重置峰值",
                        selected = false,
                        onClick = onResetPeakHold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
