package com.soundfield.tester.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundfield.tester.model.AudioSourceOption
import com.soundfield.tester.model.HazePersistence
import com.soundfield.tester.ui.components.HaloBandMetersCanvas
import com.soundfield.tester.ui.components.HaloCorrelationBarCanvas
import com.soundfield.tester.ui.components.HaloFrequencyRingsCanvas
import com.soundfield.tester.ui.components.HaloLocationRadarCanvas
import com.soundfield.tester.ui.components.HaloPalette
import com.soundfield.tester.ui.components.HaloSpectrumCanvas
import com.soundfield.tester.ui.components.MetricBox
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.components.formatFrequencySplit
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState

@Composable
fun SoundFieldScreen(
    state: SoundFieldUiState,
    onSelectHazePersistence: (HazePersistence) -> Unit,
    onResetHaze: () -> Unit,
    onSwitchToCamcorderStereo: () -> Unit
) {
    val spatial = state.spatialField
    val (peakVal, peakUnit) = formatFrequencySplit(state.peakFrequencyHz)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Stereo vs Mono status indicator strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(HaloPalette.PanelBg)
                .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (spatial.isTrueStereo) {
                        "雙麥立體聲空間音場 (STEREO)"
                    } else {
                        "單麥環境音場模式 (MONO)"
                    },
                    color = if (spatial.isTrueStereo) HaloPalette.CyanGlow else AcousticColors.Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (spatial.isTrueStereo) {
                        "即時追蹤左右聲像、相位相關與 360° 音場分佈"
                    } else {
                        "顯示頻段能量音場；嘗試切換「錄影雙麥」可啟用雙麥立體聲"
                    },
                    color = HaloPalette.LabelIce,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!spatial.isTrueStereo && state.activeAudioSource != AudioSourceOption.CAMCORDER) {
                Text(
                    text = "切換雙麥",
                    color = HaloPalette.CyanGlow,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(HaloPalette.CyanGlow.copy(alpha = 0.16f))
                        .border(1.dp, HaloPalette.CyanGlow.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onSwitchToCamcorderStereo)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }

        // Top Dual Circular Scopes (Location Haze + Frequency Haze)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(HaloPalette.PanelBg)
                    .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "音場方位雷達",
                    color = HaloPalette.LabelIce,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
                HaloLocationRadarCanvas(spatial = spatial)
            }

            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(HaloPalette.PanelBg)
                    .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "頻段能量同心環",
                    color = HaloPalette.LabelIce,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
                HaloFrequencyRingsCanvas(freqRingHaze = spatial.freqRingHaze)
            }
        }

        // Fixed-height stable spatial metrics row (zero layout jitter!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricBox(
                label = "空間包圍度",
                value = "${"%.0f".format(spatial.widthPercent)}",
                unit = "%",
                accentColor = HaloPalette.CyanGlow,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "相位相關度",
                value = "${"%+.2f".format(spatial.correlation)}",
                unit = "",
                accentColor = if (spatial.correlation < -0.1f) HaloPalette.MeterRed else AcousticColors.Emerald,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "主峰頻率",
                value = peakVal,
                unit = peakUnit,
                accentColor = HaloPalette.MagentaStroke,
                modifier = Modifier.weight(1f)
            )
        }

        // Phase Correlation & Balance Halo Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HaloPalette.PanelBg)
                .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "相位相關與聲像平衡 (Correlation)",
                    color = HaloPalette.LabelIce,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = when {
                        !spatial.isTrueStereo -> "MONO"
                        spatial.balance < -0.12f -> "偏左 ${"%.0f".format(-spatial.balance * 100)}%"
                        spatial.balance > 0.12f -> "偏右 ${"%.0f".format(spatial.balance * 100)}%"
                        else -> "置中平衡"
                    },
                    color = HaloPalette.CyanGlow,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            HaloCorrelationBarCanvas(
                correlation = spatial.correlation,
                balance = spatial.balance,
                isTrueStereo = spatial.isTrueStereo
            )
        }

        // Multi-channel & 6-Band Vertical Level Meter Bank
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HaloPalette.PanelBg)
                .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "聲道 (L / R / MID / SIDE) 與 6 頻段電平表",
                color = HaloPalette.LabelIce,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(8.dp))
            HaloBandMetersCanvas(spatial = spatial)
        }

        // Bottom Wide Halo Spectrum Analyzer (Magenta-on-Blue Grid)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HaloPalette.PanelBg)
                .border(1.dp, HaloPalette.GridBlue, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "寬幅空間頻譜 (20 Hz – 20 kHz)",
                color = HaloPalette.LabelIce,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(8.dp))
            HaloSpectrumCanvas(
                logSpectrumSpl = state.logSpectrumSpl,
                logPeakSpl = state.logSpectrumPeakSpl
            )
        }

        // Halo Display Options
        SectionCard(title = "音場視覺選項") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "光暈殘影",
                    color = AcousticColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HazePersistence.entries.forEach { p ->
                        OptionPill(
                            label = p.label,
                            selected = state.hazePersistence == p,
                            onClick = { onSelectHazePersistence(p) },
                            accentColor = HaloPalette.CyanGlow
                        )
                    }
                    OptionPill(
                        label = "清除",
                        selected = false,
                        onClick = onResetHaze
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
