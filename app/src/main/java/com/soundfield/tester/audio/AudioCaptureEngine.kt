package com.soundfield.tester.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import com.soundfield.tester.model.AudioSourceOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Low-overhead continuous PCM audio capture engine backed by Android's AudioRecord.
 * Attempts dual-mic stereo (CHANNEL_IN_STEREO) first for real L/R spatial sound field
 * analysis, with seamless fallback to CHANNEL_IN_MONO and 48 kHz -> 44.1 kHz / source fallback.
 */
class AudioCaptureEngine(
    private val scope: CoroutineScope
) {
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    fun isUnprocessedSupported(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
    }

    @SuppressLint("MissingPermission")
    fun start(
        preferredSource: AudioSourceOption,
        preferStereo: Boolean = true,
        onStarted: (
            activeSource: AudioSourceOption,
            sampleRate: Int,
            channelCount: Int,
            fallbackMessage: String?
        ) -> Unit,
        onSamples: (
            monoMix: FloatArray,
            left: FloatArray,
            right: FloatArray,
            frameCount: Int,
            sampleRate: Int,
            isStereo: Boolean
        ) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()

        val sourceOrder = buildList {
            add(preferredSource)
            if (preferredSource != AudioSourceOption.VOICE_RECOGNITION) {
                add(AudioSourceOption.VOICE_RECOGNITION)
            }
            if (preferredSource != AudioSourceOption.CAMCORDER) {
                add(AudioSourceOption.CAMCORDER)
            }
            if (preferredSource != AudioSourceOption.MIC) {
                add(AudioSourceOption.MIC)
            }
        }
        val channelOrder = if (preferStereo) {
            listOf(AudioFormat.CHANNEL_IN_STEREO to 2, AudioFormat.CHANNEL_IN_MONO to 1)
        } else {
            listOf(AudioFormat.CHANNEL_IN_MONO to 1)
        }
        val rateOrder = listOf(48000, 44100)

        var initializedRecord: AudioRecord? = null
        var chosenSource = preferredSource
        var chosenRate = 48000
        var chosenChannels = 1

        outer@ for (source in sourceOrder) {
            for ((channelMask, channels) in channelOrder) {
                for (rate in rateOrder) {
                    val minBuf = AudioRecord.getMinBufferSize(
                        rate,
                        channelMask,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minBuf <= 0) continue

                    val bufferBytes = maxOf(minBuf * 2, 4096 * 2 * channels)
                    try {
                        val record = AudioRecord.Builder()
                            .setAudioSource(source.sourceId)
                            .setAudioFormat(
                                AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(rate)
                                    .setChannelMask(channelMask)
                                    .build()
                            )
                            .setBufferSizeInBytes(bufferBytes)
                            .build()

                        if (record.state == AudioRecord.STATE_INITIALIZED) {
                            initializedRecord = record
                            chosenSource = source
                            chosenRate = rate
                            chosenChannels = channels
                            break@outer
                        } else {
                            record.release()
                        }
                    } catch (_: Exception) {
                        // Try next fallback combination
                    }
                }
            }
        }

        val record = initializedRecord
        if (record == null) {
            onError("無法初始化手機麥克風，請確認錄音權限是否開啟，或是否有其他 App 正在佔用麥克風。")
            return
        }

        audioRecord = record
        val fallbackNote = if (chosenSource != preferredSource) {
            "此裝置不支援 ${preferredSource.label}，已自動切換為 ${chosenSource.label}"
        } else {
            null
        }

        isRunning = true
        val isStereo = chosenChannels == 2
        onStarted(chosenSource, chosenRate, chosenChannels, fallbackNote)

        captureJob = scope.launch(Dispatchers.IO) {
            val framesPerChunk = 1024 // ~21.3 ms at 48 kHz
            val shortBuf = ShortArray(framesPerChunk * chosenChannels)
            val monoBuf = FloatArray(framesPerChunk)
            val leftBuf = FloatArray(framesPerChunk)
            val rightBuf = FloatArray(framesPerChunk)
            val invScale = 1.0f / 32768.0f

            try {
                record.startRecording()
                while (isActive && isRunning) {
                    val readShorts = record.read(shortBuf, 0, shortBuf.size, AudioRecord.READ_BLOCKING)
                    if (readShorts > 0) {
                        if (isStereo) {
                            val frames = readShorts / 2
                            for (i in 0 until frames) {
                                val l = shortBuf[i * 2] * invScale
                                val r = shortBuf[i * 2 + 1] * invScale
                                leftBuf[i] = l
                                rightBuf[i] = r
                                monoBuf[i] = (l + r) * 0.5f
                            }
                            onSamples(monoBuf, leftBuf, rightBuf, frames, chosenRate, true)
                        } else {
                            for (i in 0 until readShorts) {
                                val m = shortBuf[i] * invScale
                                monoBuf[i] = m
                                leftBuf[i] = m
                                rightBuf[i] = m
                            }
                            onSamples(monoBuf, leftBuf, rightBuf, readShorts, chosenRate, false)
                        }
                    } else if (readShorts < 0) {
                        onError("音訊讀取中斷 (error=$readShorts)")
                        break
                    }
                }
            } catch (e: Exception) {
                if (isRunning) {
                    onError("麥克風擷取發生錯誤：${e.localizedMessage ?: "未知錯誤"}")
                }
            } finally {
                try {
                    if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record.stop()
                    }
                } catch (_: Exception) {
                }
                try {
                    record.release()
                } catch (_: Exception) {
                }
                if (audioRecord === record) {
                    audioRecord = null
                }
                isRunning = false
            }
        }
    }

    fun stop() {
        isRunning = false
        captureJob?.cancel()
        captureJob = null
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            try {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } catch (_: Exception) {
            }
            try {
                rec.release()
            } catch (_: Exception) {
            }
        }
    }
}
