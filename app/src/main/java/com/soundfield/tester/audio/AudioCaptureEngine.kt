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
 * Automatically handles sample-rate fallback (48 kHz -> 44.1 kHz) and audio-source fallback
 * if a device refuses AudioSource.UNPROCESSED.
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
        onStarted: (activeSource: AudioSourceOption, sampleRate: Int, fallbackMessage: String?) -> Unit,
        onSamples: (samples: FloatArray, count: Int, sampleRate: Int) -> Unit,
        onError: (String) -> Unit
    ) {
        stop()

        val sourceOrder = buildList {
            add(preferredSource)
            if (preferredSource != AudioSourceOption.VOICE_RECOGNITION) {
                add(AudioSourceOption.VOICE_RECOGNITION)
            }
            if (preferredSource != AudioSourceOption.MIC) {
                add(AudioSourceOption.MIC)
            }
        }
        val rateOrder = listOf(48000, 44100)

        var initializedRecord: AudioRecord? = null
        var chosenSource = preferredSource
        var chosenRate = 48000

        outer@ for (source in sourceOrder) {
            for (rate in rateOrder) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) continue

                val bufferBytes = maxOf(minBuf * 2, 4096 * 2)
                try {
                    val record = AudioRecord.Builder()
                        .setAudioSource(source.sourceId)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(bufferBytes)
                        .build()

                    if (record.state == AudioRecord.STATE_INITIALIZED) {
                        initializedRecord = record
                        chosenSource = source
                        chosenRate = rate
                        break@outer
                    } else {
                        record.release()
                    }
                } catch (_: Exception) {
                    // Try next fallback source/rate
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
        onStarted(chosenSource, chosenRate, fallbackNote)

        captureJob = scope.launch(Dispatchers.IO) {
            val chunkSize = 1024 // ~21.3 ms at 48 kHz
            val shortBuf = ShortArray(chunkSize)
            val floatBuf = FloatArray(chunkSize)
            val invScale = 1.0f / 32768.0f

            try {
                record.startRecording()
                while (isActive && isRunning) {
                    val read = record.read(shortBuf, 0, chunkSize, AudioRecord.READ_BLOCKING)
                    if (read > 0) {
                        for (i in 0 until read) {
                            floatBuf[i] = shortBuf[i] * invScale
                        }
                        onSamples(floatBuf, read, chosenRate)
                    } else if (read < 0) {
                        onError("音訊讀取中斷 (error=$read)")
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
