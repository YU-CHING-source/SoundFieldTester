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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import com.soundfield.tester.model.AudioSourceOption
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState

@Composable
fun SettingsScreen(
    state: SoundFieldUiState,
    onSelectAudioSource: (AudioSourceOption) -> Unit,
    onTogglePreferStereo: () -> Unit,
    onSelectFftSize: (Int) -> Unit,
    onSetCalibrationOffset: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hardware Status Summary
        val chLabel = if (state.activeChannelCount >= 2) "雙聲道立體聲 (STEREO)" else "單聲道 (MONO)"
        SectionCard(
            title = "裝置音訊硬體狀態",
            subtitle = "取樣率：${state.activeSampleRate} Hz · 聲道：$chLabel · 來源：${state.activeAudioSource.label}"
        ) {
            val supportColor = if (state.supportsUnprocessedHardware) AcousticColors.Emerald else AcousticColors.Amber
            val supportText = if (state.supportsUnprocessedHardware) {
                "此裝置宣告支援 AudioSource.UNPROCESSED（可繞過系統 AGC 與降噪）"
            } else {
                "此裝置未回報原生支援 UNPROCESSED，若測試異常建議改選 Camcorder 或 Voice Recognition"
            }
            Text(
                text = supportText,
                color = supportColor,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "優先啟用雙麥立體聲（供空間音場雷達使用）",
                    color = AcousticColors.TextSecondary,
                    fontSize = 12.5.sp,
                    modifier = Modifier.weight(1f)
                )
                OptionPill(
                    label = if (state.preferStereoCapture) "已開啟" else "僅單麥",
                    selected = state.preferStereoCapture,
                    onClick = onTogglePreferStereo,
                    accentColor = AcousticColors.Cyan
                )
            }
        }

        // Audio Source Selection (Radio Options)
        SectionCard(
            title = "麥克風輸入來源 (AudioSource)",
            subtitle = "建議優先選用 Unprocessed 以減少系統自動增益干擾"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioSourceOption.entries.forEach { option ->
                    val isSelected = state.preferredAudioSource == option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) AcousticColors.Cyan.copy(alpha = 0.12f)
                                else AcousticColors.BgPrimary
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) AcousticColors.Cyan else AcousticColors.Border,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectAudioSource(option) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectAudioSource(option) },
                            colors = RadioButtonDefaults.colors(selectedColor = AcousticColors.Cyan)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                color = AcousticColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = option.description,
                                color = AcousticColors.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // FFT Resolution Selection
        SectionCard(
            title = "FFT 解析度 (Window Size)",
            subtitle = "點數越高低頻解析越細緻，但畫面更新略慢"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(2048, 4096, 8192).forEach { size ->
                    val binRes = state.activeSampleRate.toFloat() / size
                    OptionPill(
                        label = "$size (${"%.1f".format(binRes)}Hz)",
                        selected = state.fftSize == size,
                        onClick = { onSelectFftSize(size) },
                        accentColor = AcousticColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // SPL Calibration Offset
        SectionCard(
            title = "分貝偏移校準 (SPL Calibration Offset)",
            subtitle = "將手機與標準噪音計並排量測穩定粉紅噪音，微調偏移值直到讀數一致"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "0 dBFS 對應音壓",
                    color = AcousticColors.TextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = "+${"%.1f".format(state.calibrationOffsetDb)} dB",
                    color = AcousticColors.Amber,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Slider(
                value = state.calibrationOffsetDb,
                onValueChange = onSetCalibrationOffset,
                valueRange = 60f..120f,
                colors = SliderDefaults.colors(
                    thumbColor = AcousticColors.Amber,
                    activeTrackColor = AcousticColors.Amber
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OptionPill(
                    label = "-0.5 dB",
                    selected = false,
                    onClick = { onSetCalibrationOffset(state.calibrationOffsetDb - 0.5f) },
                    modifier = Modifier.weight(1f)
                )
                OptionPill(
                    label = "+0.5 dB",
                    selected = false,
                    onClick = { onSetCalibrationOffset(state.calibrationOffsetDb + 0.5f) },
                    modifier = Modifier.weight(1f)
                )
                OptionPill(
                    label = "預設 94 dB",
                    selected = kotlin.math.abs(state.calibrationOffsetDb - 94f) < 0.05f,
                    onClick = { onSetCalibrationOffset(94.0f) },
                    accentColor = AcousticColors.Amber,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Acoustic Measurement Guide Card
        SectionCard(title = "環境音場實測小技巧") {
            Text(
                text = "• 測駐波：切換至「測試音源」播放粉紅噪音，切回「頻譜 RTA」並緩慢在房間走動，觀察 40–250 Hz 明顯凸起的頻率與位置。\n" +
                    "• 測殘響：切至「殘響 RT60」，將手機置於聆聽位置（離牆至少 1 公尺），按下準備後用力拍手一次。\n" +
                    "• 麥克風特性：手機內建 MEMS 麥克風在 80 Hz 以下與 12 kHz 以上通常會自然滾降，適合做擺位／吸音前後的 A/B 比較；如需精準 EQ 校準建議外接 Type-C 量測麥克風。",
                color = AcousticColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
