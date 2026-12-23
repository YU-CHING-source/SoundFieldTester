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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundfield.tester.model.Rt60Phase
import com.soundfield.tester.ui.components.MetricBox
import com.soundfield.tester.ui.components.Rt60DecayCanvas
import com.soundfield.tester.ui.components.Rt60OctaveBarsCanvas
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState

@Composable
fun Rt60Screen(
    state: SoundFieldUiState,
    onArmMeasurement: () -> Unit,
    onCancelMeasurement: () -> Unit,
    onSetTriggerMargin: (Float) -> Unit
) {
    val isActive = state.rt60Phase == Rt60Phase.CALIBRATING_NOISE ||
        state.rt60Phase == Rt60Phase.ARMED ||
        state.rt60Phase == Rt60Phase.CAPTURING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Control & Trigger Card
        SectionCard(
            title = "RT60 空間殘響量測（拍手 / 脈衝法）",
            subtitle = "按下「開始準備量測」→ 保持安靜 1 秒量測底噪 → 顯示就緒後用力拍手或戳破氣球"
        ) {
            val phaseColor = when (state.rt60Phase) {
                Rt60Phase.IDLE -> AcousticColors.TextSecondary
                Rt60Phase.CALIBRATING_NOISE -> AcousticColors.Amber
                Rt60Phase.ARMED -> AcousticColors.Emerald
                Rt60Phase.CAPTURING -> AcousticColors.Cyan
                Rt60Phase.ANALYZED -> AcousticColors.Cyan
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(phaseColor.copy(alpha = 0.12f))
                    .border(1.dp, phaseColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = state.rt60Phase.label,
                    color = phaseColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                if (state.rt60Phase == Rt60Phase.CALIBRATING_NOISE || state.rt60Phase == Rt60Phase.CAPTURING) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.rt60CaptureProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = phaseColor,
                        trackColor = AcousticColors.BgPrimary
                    )
                }
                if (state.rt60Phase == Rt60Phase.ARMED) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val triggerThreshold = (state.rt60AmbientDbfs + state.rt60TriggerMarginDb).coerceAtLeast(-42f)
                    Text(
                        text = "底噪 ${"%.1f".format(state.rt60AmbientDbfs)} dBFS · 觸發門檻 ${"%.1f".format(triggerThreshold)} dBFS · 目前 ${"%.1f".format(state.rt60LiveLevelDbfs)} dBFS",
                        color = AcousticColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onArmMeasurement,
                    enabled = !isActive && state.hasRecordPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AcousticColors.Cyan,
                        contentColor = AcousticColors.BgPrimary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (state.rt60Result == null) "開始準備量測" else "重新量測 RT60",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isActive) {
                    OutlinedButton(onClick = onCancelMeasurement) {
                        Text(text = "取消", color = AcousticColors.Coral)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "觸發靈敏度門檻（高於底噪）",
                    color = AcousticColors.TextSecondary,
                    fontSize = 12.sp
                )
                Text(
                    text = "+${"%.0f".format(state.rt60TriggerMarginDb)} dB",
                    color = AcousticColors.Cyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
            Slider(
                value = state.rt60TriggerMarginDb,
                onValueChange = onSetTriggerMargin,
                valueRange = 10f..30f,
                colors = SliderDefaults.colors(
                    thumbColor = AcousticColors.Cyan,
                    activeTrackColor = AcousticColors.Cyan
                )
            )
        }

        // Result Display
        val result = state.rt60Result
        if (result != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricBox(
                    label = "全頻段 RT60",
                    value = result.broadbandRt60?.let { "${"%.2f".format(it)}" } ?: "—",
                    unit = "秒",
                    accentColor = AcousticColors.Cyan,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "訊噪比 (SNR)",
                    value = "${"%.1f".format(result.snrDb)}",
                    unit = "dB",
                    accentColor = if (result.snrDb >= 30f) AcousticColors.Emerald else AcousticColors.Amber,
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "線性度 (R²)",
                    value = "${"%.2f".format(result.rSquared)}",
                    unit = "",
                    accentColor = AcousticColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            SectionCard(
                title = "空間聲學評估",
                subtitle = "分析方式：${result.methodLabel}"
            ) {
                Text(
                    text = result.qualityNote,
                    color = AcousticColors.TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }

            if (result.bandResults.isNotEmpty()) {
                SectionCard(
                    title = "各倍頻程殘響時間 (125 Hz – 4 kHz)",
                    subtitle = "綠色陰影為一般聽音室理想區間 (0.25s – 0.50s)"
                ) {
                    Rt60OctaveBarsCanvas(bands = result.bandResults)
                }
            }

            if (result.edcCurveDb.isNotEmpty()) {
                SectionCard(
                    title = "Schroeder 能量衰減曲線 (EDC)",
                    subtitle = "虛線標示 -5 / -25 / -35 dB 線性回歸區間"
                ) {
                    Rt60DecayCanvas(
                        edcCurveDb = result.edcCurveDb,
                        durationSeconds = result.edcDurationSeconds
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
