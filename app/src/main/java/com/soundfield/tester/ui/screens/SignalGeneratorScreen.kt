package com.soundfield.tester.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundfield.tester.model.SignalType
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.components.SectionCard
import com.soundfield.tester.ui.components.formatFrequencySplit
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.viewmodel.SoundFieldUiState
import kotlin.math.exp
import kotlin.math.ln

@Composable
fun SignalGeneratorScreen(
    state: SoundFieldUiState,
    onSelectSignalType: (SignalType) -> Unit,
    onSetSineFrequency: (Float) -> Unit,
    onSetSweepDuration: (Float) -> Unit,
    onSetGain: (Float) -> Unit,
    onTogglePlay: () -> Unit,
    onJumpToRta: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Safety notice banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(AcousticColors.Amber.copy(alpha = 0.12f))
                .border(1.dp, AcousticColors.Amber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                .padding(12.dp)
        ) {
            Text(
                text = "測試音量安全提示",
                color = AcousticColors.Amber,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "建議將手機連接至待測音響（藍牙 / AUX / USB DAC），並從較低音量開始逐步調大，避免高音單體或耳朵受損。開啟播放後可切換至「頻譜 RTA」即時觀察空間響應。",
                color = AcousticColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        // Signal Type Options
        SectionCard(
            title = "選擇測試訊號類型",
            subtitle = state.signalType.description
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SignalType.entries.forEach { type ->
                    OptionPill(
                        label = type.label,
                        selected = state.signalType == type,
                        onClick = { onSelectSignalType(type) }
                    )
                }
            }
        }

        // Context-specific signal controls
        if (state.signalType == SignalType.SINE_WAVE) {
            SectionCard(
                title = "單頻正弦波頻率",
                subtitle = "使用對數滑桿或快速預設鍵，尋找低頻駐波與傢俱共振點"
            ) {
                val logMin = ln(20f)
                val logMax = ln(20000f)
                val sliderPos = ((ln(state.sineFrequencyHz.coerceIn(20f, 20000f)) - logMin) / (logMax - logMin))
                    .coerceIn(0f, 1f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "輸出頻率",
                        color = AcousticColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    val (sineVal, sineUnit) = formatFrequencySplit(state.sineFrequencyHz)
                    Text(
                        text = "$sineVal $sineUnit",
                        color = AcousticColors.Cyan,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Slider(
                    value = sliderPos,
                    onValueChange = { frac ->
                        val freq = exp(logMin + frac * (logMax - logMin))
                        onSetSineFrequency(freq)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = AcousticColors.Cyan,
                        activeTrackColor = AcousticColors.Cyan
                    )
                )

                val presets = listOf(40f, 50f, 63f, 80f, 100f, 125f, 250f, 500f, 1000f, 4000f, 10000f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { hz ->
                        val label = if (hz >= 1000f) "${(hz / 1000f).toInt()}kHz" else "${hz.toInt()}Hz"
                        val isClose = kotlin.math.abs(state.sineFrequencyHz - hz) < hz * 0.03f
                        OptionPill(
                            label = label,
                            selected = isClose,
                            onClick = { onSetSineFrequency(hz) },
                            accentColor = AcousticColors.Emerald
                        )
                    }
                }
            }
        }

        if (state.signalType == SignalType.LOG_SWEEP) {
            SectionCard(
                title = "對數掃頻參數 (20 Hz → 20 kHz)",
                subtitle = "選擇單次掃頻總時間"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5f, 10f, 20f).forEach { sec ->
                        OptionPill(
                            label = "${sec.toInt()} 秒",
                            selected = state.sweepDurationSec == sec,
                            onClick = { onSetSweepDuration(sec) },
                            accentColor = AcousticColors.Emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (state.isSignalPlaying) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "目前掃頻頻率",
                            color = AcousticColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        val (swVal, swUnit) = formatFrequencySplit(state.currentSweepFreqHz)
                        Text(
                            text = "$swVal $swUnit",
                            color = AcousticColors.Cyan,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.sweepProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = AcousticColors.Cyan,
                        trackColor = AcousticColors.BgPrimary
                    )
                }
            }
        }

        // Output Level & Play/Stop Controls
        SectionCard(title = "輸出電平與播放控制") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "輸出電平 (數位衰減)",
                    color = AcousticColors.TextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = "${"%.0f".format(state.signalGainDbfs)} dBFS",
                    color = AcousticColors.Amber,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Slider(
                value = state.signalGainDbfs,
                onValueChange = onSetGain,
                valueRange = -45f..-3f,
                colors = SliderDefaults.colors(
                    thumbColor = AcousticColors.Amber,
                    activeTrackColor = AcousticColors.Amber
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onTogglePlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isSignalPlaying) AcousticColors.Coral else AcousticColors.Emerald,
                        contentColor = AcousticColors.BgPrimary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (state.isSignalPlaying) "停止播放訊號" else "開始播放 ${state.signalType.label}",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (state.isSignalPlaying) {
                    OutlinedButton(onClick = onJumpToRta) {
                        Text(text = "切至 RTA", color = AcousticColors.Cyan)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
