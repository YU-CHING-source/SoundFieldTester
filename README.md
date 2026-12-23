# SoundField 音場測試 (Android)

使用 Android 手機麥克風進行環境音場量測的原生 Kotlin + Jetpack Compose 應用程式，所有核心聲學功能皆可透過介面選項自由切換。

## 核心功能一覽（選項切換）

1. **頻譜與駐波 (`RTA_SPECTRUM`)**
   - 支援 **ISO 31 段 1/3 倍頻程柱狀圖 (20 Hz – 20 kHz)**、**對數 FFT 細緻曲線**、**疊加瀑布圖 (Waterfall)** 三種顯示選項
   - 內建 **低頻駐波偵測 (35 – 300 Hz)**，自動標示主要凸峰頻率與音壓
   - 支援平滑速度（快 / 中 / 慢）、峰值保持（Peak Hold）與畫面凍結（Freeze）

2. **音量與底噪 (`SPL_METER`)**
   - 支援 **dBA / dBC / dBZ** 頻率加權（符合 IEC 61672-1 曲線）
   - 支援 **Fast (125 ms) / Slow (1000 ms)** 時間加權與 **Leq 等效平均 / Min 底噪 / Max 峰值**
   - 即時 30 秒音壓走勢圖與環境噪音等級判定

3. **殘響時間 (`RT60_DECAY`)**
   - 採用 **拍手 / 脈衝法**：自動先量測 1 秒環境底噪，偵測到拍手後錄製 2.4 秒衰減波形
   - 以 **Schroeder 反向能量積分（EDC）** 搭配底噪截斷與 T20 / T30 線性回歸計算全頻段 RT60、SNR 與線性度 $R^2$
   - 內建 4 階帶通濾波器組，同步分析 **125 Hz – 4 kHz 六個倍頻程** 的個別殘響時間

4. **測試音源產生器 (`SIGNAL_GEN`)**
   - 內建 **粉紅噪音 (Pink Noise)**、**白噪音 (White Noise)**、**單頻正弦波 (20 Hz – 20 kHz + 駐波常用頻率快捷鍵)** 與 **對數掃頻 (Log Sweep)**
   - 支援在背景持續輸出測試訊號，同時切至「頻譜 RTA」即時觀察房間響應

5. **麥克風與校準 (`SETTINGS`)**
   - 自由選擇 Android `AudioSource`：**Unprocessed (繞過 AGC/降噪)**、Voice Recognition、Camcorder、Default Mic，並自動偵測裝置硬體支援狀態
   - 可調 **FFT 解析度**（2048 / 4096 / 8192）與 **分貝偏移校準（Calibration Offset）**，設定會自動保存

---

## 如何編譯與安裝至 Android 手機

### 方法一：使用 GitHub Actions 雲端自動編譯 APK（免裝 Android Studio，最方便）
專案已內建 `.github/workflows/build-apk.yml`，推送到 GitHub 後會自動執行 DSP 單元測試並產出 APK：

1. 在 GitHub 建立一個新的 Repository（例如 `SoundFieldTester`，公開或私人皆可）。
2. 在專案資料夾執行以下指令將程式碼推送到 GitHub：
   ```bash
   cd C:\Users\詮采\.gemini\antigravity\scratch\SoundFieldTester
   git init
   git branch -M main
   git add .
   git commit -m "Initial SoundFieldTester Android app"
   git remote add origin https://github.com/<你的帳號>/SoundFieldTester.git
   git push -u origin main
   ```
3. 前往 GitHub 專案頁面的 **Actions** 分頁 → 點選最新的 **Build Android APK** 執行紀錄。
4. 等待綠勾完成後（約 2–4 分鐘），拉到頁面最下方的 **Artifacts**，點擊 **`SoundFieldTester-APK`** 下載並解壓縮取得 `SoundFieldTester-debug.apk`。
5. 將 APK 傳到 Android 手機點擊安裝（若系統提示「安裝未知應用程式」，允許即可）。
6. 日後也可在 GitHub 的 **Actions → Build Android APK → Run workflow** 手動重新觸發編譯。

### 方法二：使用 Android Studio 本機編譯
1. 下載並安裝 [Android Studio](https://developer.android.com/studio)。
2. 開啟 Android Studio → 選擇 **Open** → 指向專案資料夾：
   `C:\Users\詮采\.gemini\antigravity\scratch\SoundFieldTester`
3. 等待 Gradle 自動下載相依套件與編譯環境（首次開啟需幾分鐘）。
4. 開啟 Android 手機的 **開發人員選項 → USB 偵錯** 並接上電腦，點擊上方綠色 **Run ▶** 按鈕即可安裝執行。
5. 若要產生 APK 安裝檔：上方選單點選 **Build → Build Bundle(s) / APK(s) → Build APK(s)**，完成後可在 `app/build/outputs/apk/debug/app-debug.apk` 取得。

### 方法三：命令列執行 DSP 單元測試與編譯
在已安裝 JDK 17、Gradle 8.9 與 Android SDK 的環境下：
```bash
gradle testDebugUnitTest
gradle assembleDebug
```

## 專案結構

```text
app/src/main/java/com/soundfield/tester/
├── MainActivity.kt                  # 主介面、錄音權限請求、選項切換與底部導覽
├── model/AcousticModels.kt          # 各模式選項列舉與資料結構
├── audio/
│   ├── AudioCaptureEngine.kt        # AudioRecord 擷取引擎（UNPROCESSED 與自動降級）
│   └── SignalGeneratorEngine.kt     # AudioTrack 粉紅噪音 / 白噪音 / 正弦波 / 掃頻產生器
├── dsp/
│   ├── FftProcessor.kt              # Radix-2 FFT、Hann 窗、A/C/Z 加權、1/3 倍頻程、駐波偵測
│   └── Rt60Analyzer.kt              # Schroeder 能量衰減曲線、T20/T30 回歸、倍頻程帶通濾波
├── viewmodel/SoundFieldViewModel.kt # 即時音訊管線、時間加權、RT60 狀態機與校準儲存
└── ui/
    ├── theme/Theme.kt               # 深色聲學儀表配色主題
    ├── components/
    │   ├── AcousticCharts.kt        # 1/3倍頻程、FFT曲線、瀑布圖、SPL走勢、RT60圖表 Canvas
    │   └── OptionControls.kt        # 共用選項按鈕、數據方塊與卡片元件
    └── screens/
        ├── RtaScreen.kt             # 頻譜與駐波頁面
        ├── SplScreen.kt             # 音量與底噪頁面
        ├── Rt60Screen.kt            # 殘響時間量測頁面
        ├── SignalGeneratorScreen.kt # 測試音源產生器頁面
        └── SettingsScreen.kt        # 麥克風來源、FFT 解析度與校準設定頁面
```
