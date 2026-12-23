package com.soundfield.tester.model

import android.media.MediaRecorder

/**
 * Main selectable acoustic measurement modes in the app.
 */
enum class TestMode(val title: String, val shortTitle: String, val subtitle: String) {
    SOUND_FIELD("空間音場 (Halo)", "空間音場", "360° 音場雷達、頻段能量環、相位相關與寬幅頻譜"),
    RTA_SPECTRUM("頻譜與駐波 (RTA)", "頻譜 RTA", "即時 1/3 倍頻程、FFT 曲線與瀑布圖"),
    SPL_METER("音量與底噪 (SPL)", "音量 SPL", "dBA / dBC / dBZ 音壓計與環境底噪統計"),
    RT60_DECAY("殘響時間 (RT60)", "殘響 RT60", "拍手 / 脈衝法測量空間混響與各頻段衰減"),
    SIGNAL_GEN("測試音源產生器", "測試音源", "粉紅噪音、白噪音、單頻正弦波與對數掃頻"),
    SETTINGS("麥克風與校準", "設定校準", "音訊來源選擇、FFT 解析度與分貝偏移校準")
}

/**
 * Selectable Android AudioRecord input sources.
 */
enum class AudioSourceOption(
    val sourceId: Int,
    val label: String,
    val description: String
) {
    UNPROCESSED(
        MediaRecorder.AudioSource.UNPROCESSED,
        "Unprocessed (原始未處理)",
        "繞過系統 AGC 與降噪，最接近真實音場（需硬體支援）"
    ),
    CAMCORDER(
        MediaRecorder.AudioSource.CAMCORDER,
        "Camcorder (錄影雙麥)",
        "最容易啟用手機上下雙麥立體聲，且較少通話降噪干預"
    ),
    VOICE_RECOGNITION(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        "Voice Recognition (低干預)",
        "若機型不支援 Unprocessed 時的穩定低干預替代來源"
    ),
    MIC(
        MediaRecorder.AudioSource.MIC,
        "Default Mic (系統預設)",
        "一般通話預設麥克風（可能含自動增益與降噪）"
    )
}

enum class FrequencyWeighting(val label: String, val description: String) {
    A("dBA", "模擬人耳對中頻敏感度（環境噪音標準）"),
    C("dBC", "涵蓋低頻能量（適合音響與低音測試）"),
    Z("dBZ", "無加權平直響應（純物理音壓）")
}

enum class TimeWeighting(val label: String, val tauSeconds: Double) {
    FAST("Fast (125ms)", 0.125),
    SLOW("Slow (1000ms)", 1.0)
}

enum class RtaViewStyle(val label: String) {
    THIRD_OCTAVE("1/3 倍頻程"),
    FFT_CURVE("FFT 細緻曲線"),
    WATERFALL("頻譜 + 瀑布圖")
}

enum class SmoothingSpeed(val label: String, val alpha: Float) {
    FAST("快", 0.55f),
    MEDIUM("中", 0.28f),
    SLOW("慢", 0.12f)
}

enum class HazePersistence(val label: String, val decay: Float) {
    SHORT("短殘影", 0.72f),
    MEDIUM("中殘影", 0.86f),
    LONG("長殘影", 0.94f)
}

enum class SignalType(val label: String, val description: String) {
    PINK_NOISE("粉紅噪音", "每倍頻程等能量 (-3 dB/oct)，RTA 音場量測標準訊號"),
    WHITE_NOISE("白噪音", "每赫茲等能量，高頻能量較強"),
    SINE_WAVE("單頻正弦波", "精準掃描特定頻率，揪出房間駐波與物體共振異音"),
    LOG_SWEEP("對數掃頻", "20 Hz → 20 kHz 連續掃頻，快速檢視全頻段響應")
}

enum class Rt60Phase(val label: String) {
    IDLE("待命"),
    CALIBRATING_NOISE("量測背景底噪中…"),
    ARMED("已就緒 — 請用力拍手或製造瞬間聲響"),
    CAPTURING("正在擷取殘響衰減波形…"),
    ANALYZED("分析完成")
}

data class RoomModePeak(
    val frequencyHz: Float,
    val levelDb: Float
)

data class SpatialFieldSnapshot(
    val isTrueStereo: Boolean = false,
    val correlation: Float = 0f,          // -1.0 (out of phase) to +1.0 (in phase)
    val balance: Float = 0f,              // -1.0 (left) to +1.0 (right)
    val widthPercent: Float = 0f,         // 0..100% spatial envelopment / side ratio
    val dominantAngleDeg: Float = 0f,     // -180..180 deg (0 = front center)
    val leftSpl: Float = 0f,
    val rightSpl: Float = 0f,
    val midSpl: Float = 0f,
    val sideSpl: Float = 0f,
    val polarHaze: List<Float> = List(36) { 0f },       // 36 angular sectors (0..1 intensity)
    val freqRingHaze: List<Float> = List(6) { 0f },     // 6 concentric freq rings (Sub..Air, 0..1)
    val bandMetersSpl: List<Float> = List(6) { 0f },    // 6 vertical band meters (dB SPL)
    val bandPeaksSpl: List<Float> = List(6) { 0f }      // 6 vertical band peak holds (dB SPL)
)

data class AcousticAnalysisFrame(
    val dbfsZ: Float,
    val dbfsA: Float,
    val dbfsC: Float,
    val thirdOctaveDb: FloatArray,
    val logSpectrumDb: FloatArray,
    val peakFrequencyHz: Float,
    val peakLevelDb: Float,
    val roomModePeaks: List<RoomModePeak>
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AcousticAnalysisFrame) return false
        return dbfsZ == other.dbfsZ &&
            dbfsA == other.dbfsA &&
            dbfsC == other.dbfsC &&
            peakFrequencyHz == other.peakFrequencyHz &&
            peakLevelDb == other.peakLevelDb &&
            thirdOctaveDb.contentEquals(other.thirdOctaveDb) &&
            logSpectrumDb.contentEquals(other.logSpectrumDb) &&
            roomModePeaks == other.roomModePeaks
    }

    override fun hashCode(): Int {
        var result = dbfsZ.hashCode()
        result = 31 * result + dbfsA.hashCode()
        result = 31 * result + dbfsC.hashCode()
        result = 31 * result + thirdOctaveDb.contentHashCode()
        result = 31 * result + logSpectrumDb.contentHashCode()
        result = 31 * result + peakFrequencyHz.hashCode()
        result = 31 * result + peakLevelDb.hashCode()
        result = 31 * result + roomModePeaks.hashCode()
        return result
    }
}

data class Rt60BandResult(
    val centerFreqHz: Int,
    val label: String,
    val rt60Seconds: Float?,
    val snrDb: Float
)

data class Rt60MeasurementResult(
    val broadbandRt60: Float?,
    val methodLabel: String,
    val snrDb: Float,
    val rSquared: Float,
    val noiseFloorDbfs: Float,
    val peakDbfs: Float,
    val edcCurveDb: List<Float>,
    val edcDurationSeconds: Float,
    val bandResults: List<Rt60BandResult>,
    val qualityNote: String
)
