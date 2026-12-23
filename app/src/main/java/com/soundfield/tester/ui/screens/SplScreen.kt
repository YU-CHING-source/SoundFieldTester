package com.soundfield.tester.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundfield.tester.model.FrequencyWeighting
import com.soundfield.tester.model.TimeWeighting
import com.soundfield.tester.ui.components.MetricBox
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.components.SplTrendCanvas
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState

@Composable
fun SplScreen(
    state: SoundFieldUiState,
    onSelectFrequencyWeighting: (FrequencyWeighting) -> Unit,
    onSelectTimeWeighting: (TimeWeighting) -> Unit,
    onResetStats: () -> Unit
) {
    val (envLabel, envColor) = classifyEnvironment(state.currentSplDb)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Main Digital SPL Readout Card
        SectionCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${state.frequencyWeighting.label} · ${state.timeWeighting.label}",
                        color = AcousticColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    Text(
                        text = envLabel,
                        color = envColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(envColor.copy(alpha = 0.16f))
                            .border(1.dp, envColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "${"%.1f".format(state.currentSplDb)}",
                        color = envColor,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 58.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = " dB",
                        color = AcousticColors.TextSecondary,
                        fontSize = 20.sp,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(bottom = 11.dp)
                    )
                }

                Text(
                    text = "原始訊號 ${"%.1f".format(state.currentDbfs)} dBFS（校準偏移 +${"%.1f".format(state.calibrationOffsetDb)} dB）",
                    color = AcousticColors.TextSecondary,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    softWrap = false
                )

                Spacer(modifier = Modifier.height(12.dp))

                val barProgress = ((state.currentSplDb - 20f) / 90f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { barProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = envColor,
                    trackColor = AcousticColors.BgPrimary
                )
            }
        }

        // Min (Noise floor) / Leq / Max stats
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricBox(
                label = "底噪 (Min)",
                value = if (state.splMinDb > 0f) "${"%.1f".format(state.splMinDb)}" else "—",
                unit = "dB",
                accentColor = AcousticColors.Cyan,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "等效平均 (Leq)",
                value = if (state.splLeqDb > 0f) "${"%.1f".format(state.splLeqDb)}" else "—",
                unit = "dB",
                accentColor = AcousticColors.Amber,
                modifier = Modifier.weight(1f)
            )
            MetricBox(
                label = "最大峰值 (Max)",
                value = if (state.splMaxDb > 0f) "${"%.1f".format(state.splMaxDb)}" else "—",
                unit = "dB",
                accentColor = AcousticColors.Coral,
                modifier = Modifier.weight(1f)
            )
        }

        // Real-time SPL History Chart
        SectionCard(
            title = "近 30 秒音壓走勢",
            subtitle = "虛線為等效平均音壓 (Leq)"
        ) {
            SplTrendCanvas(
                history = state.splHistory,
                leqDb = state.splLeqDb
            )
        }

        // Weighting Options Card
        SectionCard(title = "量測加權選項") {
            Text(
                text = "頻率加權 (Frequency Weighting)",
                color = AcousticColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FrequencyWeighting.entries.forEach { w ->
                    OptionPill(
                        label = w.label,
                        selected = state.frequencyWeighting == w,
                        onClick = { onSelectFrequencyWeighting(w) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = state.frequencyWeighting.description,
                color = AcousticColors.TextSecondary,
                fontSize = 11.5.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "時間響應 (Time Weighting)",
                color = AcousticColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimeWeighting.entries.forEach { tw ->
                    OptionPill(
                        label = tw.label,
                        selected = state.timeWeighting == tw,
                        onClick = { onSelectTimeWeighting(tw) },
                        accentColor = AcousticColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
                OptionPill(
                    label = "重置統計",
                    selected = false,
                    onClick = onResetStats
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

private fun classifyEnvironment(splDb: Float): Pair<String, Color> {
    return when {
        splDb < 30f -> "錄音室等級安靜" to AcousticColors.Cyan
        splDb < 42f -> "安靜居家環境" to AcousticColors.Emerald
        splDb < 58f -> "一般室內環境" to AcousticColors.Emerald
        splDb < 72f -> "偏吵雜環境" to AcousticColors.Amber
        else -> "高音壓 / 嘈雜" to AcousticColors.Coral
    }
}
