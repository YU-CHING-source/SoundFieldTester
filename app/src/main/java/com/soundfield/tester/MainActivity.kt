package com.soundfield.tester

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundfield.tester.model.AudioSourceOption
import com.soundfield.tester.model.TestMode
import com.soundfield.tester.ui.components.OptionPill
import com.soundfield.tester.ui.screens.RtaScreen
import com.soundfield.tester.ui.screens.Rt60Screen
import com.soundfield.tester.ui.screens.SettingsScreen
import com.soundfield.tester.ui.screens.SignalGeneratorScreen
import com.soundfield.tester.ui.screens.SoundFieldScreen
import com.soundfield.tester.ui.screens.SplScreen
import com.soundfield.tester.ui.theme.AcousticColors
import com.soundfield.tester.ui.theme.SoundFieldTheme
import com.soundfield.tester.viewmodel.SoundFieldUiState
import com.soundfield.tester.viewmodel.SoundFieldViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep screen awake during acoustic measurement sessions
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            SoundFieldTheme {
                SoundFieldApp()
            }
        }
    }
}

private val BOTTOM_NAV_MODES = listOf(
    TestMode.SOUND_FIELD,
    TestMode.RTA_SPECTRUM,
    TestMode.SPL_METER,
    TestMode.RT60_DECAY,
    TestMode.SIGNAL_GEN
)

@Composable
fun SoundFieldApp(
    viewModel: SoundFieldViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            viewModel.onPermissionResult(true)
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        containerColor = AcousticColors.BgPrimary,
        topBar = {
            TopInstrumentBar(
                state = state,
                onSelectMode = viewModel::selectMode,
                onToggleFreeze = viewModel::toggleFreeze,
                onStopSignal = viewModel::stopSignalGenerator,
                onDismissStatus = viewModel::clearStatusMessage
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = AcousticColors.BgCard,
                tonalElevation = 0.dp
            ) {
                BOTTOM_NAV_MODES.forEach { mode ->
                    NavigationBarItem(
                        selected = state.selectedMode == mode,
                        onClick = { viewModel.selectMode(mode) },
                        icon = {
                            Icon(
                                imageVector = modeIcon(mode),
                                contentDescription = mode.shortTitle
                            )
                        },
                        label = {
                            Text(
                                text = mode.shortTitle,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AcousticColors.Cyan,
                            selectedTextColor = AcousticColors.Cyan,
                            indicatorColor = AcousticColors.Cyan.copy(alpha = 0.16f),
                            unselectedIconColor = AcousticColors.TextSecondary,
                            unselectedTextColor = AcousticColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!state.hasRecordPermission && state.selectedMode != TestMode.SIGNAL_GEN && state.selectedMode != TestMode.SETTINGS) {
                PermissionRequiredPlaceholder(
                    onRequestPermission = {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                )
            } else {
                when (state.selectedMode) {
                    TestMode.SOUND_FIELD -> SoundFieldScreen(
                        state = state,
                        onSelectHazePersistence = viewModel::selectHazePersistence,
                        onResetHaze = viewModel::resetSpatialHaze,
                        onSwitchToCamcorderStereo = {
                            viewModel.selectAudioSource(AudioSourceOption.CAMCORDER)
                        }
                    )
                    TestMode.RTA_SPECTRUM -> RtaScreen(
                        state = state,
                        onSelectViewStyle = viewModel::selectRtaViewStyle,
                        onSelectSmoothing = viewModel::selectSmoothingSpeed,
                        onTogglePeakHold = viewModel::togglePeakHold,
                        onResetPeakHold = viewModel::resetRtaPeakHold
                    )
                    TestMode.SPL_METER -> SplScreen(
                        state = state,
                        onSelectFrequencyWeighting = viewModel::selectFrequencyWeighting,
                        onSelectTimeWeighting = viewModel::selectTimeWeighting,
                        onResetStats = viewModel::resetSplStats
                    )
                    TestMode.RT60_DECAY -> Rt60Screen(
                        state = state,
                        onArmMeasurement = viewModel::armRt60Measurement,
                        onCancelMeasurement = viewModel::cancelRt60Measurement,
                        onSetTriggerMargin = viewModel::setRt60TriggerMargin
                    )
                    TestMode.SIGNAL_GEN -> SignalGeneratorScreen(
                        state = state,
                        onSelectSignalType = viewModel::selectSignalType,
                        onSetSineFrequency = viewModel::setSineFrequency,
                        onSetSweepDuration = viewModel::setSweepDuration,
                        onSetGain = viewModel::setSignalGain,
                        onTogglePlay = viewModel::toggleSignalGenerator,
                        onJumpToRta = { viewModel.selectMode(TestMode.RTA_SPECTRUM) }
                    )
                    TestMode.SETTINGS -> SettingsScreen(
                        state = state,
                        onSelectAudioSource = viewModel::selectAudioSource,
                        onTogglePreferStereo = viewModel::togglePreferStereo,
                        onSelectFftSize = viewModel::selectFftSize,
                        onSetCalibrationOffset = viewModel::setCalibrationOffset
                    )
                }
            }
        }
    }
}

@Composable
private fun TopInstrumentBar(
    state: SoundFieldUiState,
    onSelectMode: (TestMode) -> Unit,
    onToggleFreeze: () -> Unit,
    onStopSignal: () -> Unit,
    onDismissStatus: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AcousticColors.BgCard)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dotColor = when {
                        !state.isCapturing -> AcousticColors.Coral
                        state.isDisplayFrozen -> AcousticColors.Amber
                        else -> AcousticColors.Emerald
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SoundField 音場測試",
                        color = AcousticColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                val chTag = if (state.activeChannelCount >= 2) "STEREO" else "MONO"
                Text(
                    text = "${state.activeAudioSource.name} · $chTag · ${state.activeSampleRate / 1000}kHz · FFT ${state.fftSize}",
                    color = AcousticColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Settings button
                val isSettings = state.selectedMode == TestMode.SETTINGS
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSettings) AcousticColors.Cyan.copy(alpha = 0.2f)
                            else AcousticColors.BgElevated
                        )
                        .border(
                            1.dp,
                            if (isSettings) AcousticColors.Cyan else AcousticColors.Border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectMode(TestMode.SETTINGS) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "設定與校準",
                        tint = if (isSettings) AcousticColors.Cyan else AcousticColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Freeze / Live toggle button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (state.isDisplayFrozen) AcousticColors.Amber.copy(alpha = 0.2f)
                            else AcousticColors.BgElevated
                        )
                        .border(
                            1.dp,
                            if (state.isDisplayFrozen) AcousticColors.Amber else AcousticColors.Border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onToggleFreeze)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.isDisplayFrozen) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "凍結畫面",
                        tint = if (state.isDisplayFrozen) AcousticColors.Amber else AcousticColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.isDisplayFrozen) "繼續" else "凍結",
                        color = if (state.isDisplayFrozen) AcousticColors.Amber else AcousticColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Scrollable quick mode option selector pills (all 6 modes)
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TestMode.entries.forEach { mode ->
                OptionPill(
                    label = mode.title,
                    selected = state.selectedMode == mode,
                    onClick = { onSelectMode(mode) }
                )
            }
        }

        // Active Test Signal mini-bar when playing in background on other tabs
        if (state.isSignalPlaying && state.selectedMode != TestMode.SIGNAL_GEN) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticColors.Emerald.copy(alpha = 0.14f))
                    .border(1.dp, AcousticColors.Emerald.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "正在輸出測試訊號：${state.signalType.label} (${"%.0f".format(state.signalGainDbfs)} dBFS)",
                    color = AcousticColors.Emerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AcousticColors.Coral.copy(alpha = 0.2f))
                        .clickable(onClick = onStopSignal)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "停止訊號",
                        tint = AcousticColors.Coral,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(text = "停止", color = AcousticColors.Coral, fontSize = 11.5.sp)
                }
            }
        }

        // Non-blocking status/fallback banner
        val msg = state.statusMessage
        if (msg != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AcousticColors.Amber.copy(alpha = 0.14f))
                    .border(1.dp, AcousticColors.Amber.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismissStatus)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = msg,
                    color = AcousticColors.Amber,
                    fontSize = 11.5.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = " 關閉",
                    color = AcousticColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun PermissionRequiredPlaceholder(
    onRequestPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Mic,
            contentDescription = null,
            tint = AcousticColors.Cyan,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "需要麥克風權限",
            color = AcousticColors.TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "本工具僅在裝置端即時分析麥克風收音頻譜、空間音場、音壓與殘響時間，不會錄製或上傳任何音訊資料。",
            color = AcousticColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = AcousticColors.Cyan,
                contentColor = AcousticColors.BgPrimary
            )
        ) {
            Text(text = "授與麥克風權限", fontWeight = FontWeight.Bold)
        }
    }
}

private fun modeIcon(mode: TestMode): ImageVector {
    return when (mode) {
        TestMode.SOUND_FIELD -> Icons.Default.TrackChanges
        TestMode.RTA_SPECTRUM -> Icons.Default.Equalizer
        TestMode.SPL_METER -> Icons.Default.Speed
        TestMode.RT60_DECAY -> Icons.Default.Waves
        TestMode.SIGNAL_GEN -> Icons.Default.GraphicEq
        TestMode.SETTINGS -> Icons.Default.Settings
    }
}
