package com.example.camera.model

import androidx.compose.runtime.Immutable

@Immutable
data class CameraUiState(
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val isCameraReady: Boolean = false,
    val isSwitchingCamera: Boolean = false,
    val activeMode: CameraMode = CameraMode.PHOTO,
    val activeLensRole: CameraRole = CameraRole.MAIN,
    val isFrontCamera: Boolean = false,
    val calibrationProfile: DeviceCalibrationProfile = DeviceCalibrationProfile(),
    val activeLensProfile: CameraLensProfile? = null,
    val glassIntensity: GlassIntensity = GlassIntensity.FULL,
    val glassTintFraction: Float = 0.35f,
    val glassLayoutPreset: GlassLayoutPreset = GlassLayoutPreset.IOS_27,
    val galleryThemeMode: GalleryThemeMode = GalleryThemeMode.DARK,
    val glassAccentArgb: Long = 0xFFFACC15L,
    val activePanel: ActiveOverlayPanel = ActiveOverlayPanel.NONE,
    val previousPanel: ActiveOverlayPanel = ActiveOverlayPanel.NONE,

    // Edit HUD & Top Bar Shortcuts
    val isEditHudMode: Boolean = false,
    val enabledPhotoShortcuts: List<TopHudShortcut> = listOf(
        TopHudShortcut.NIGHT,
        TopHudShortcut.FLASH,
        TopHudShortcut.LIVE,
        TopHudShortcut.HDR,
        TopHudShortcut.LUT
    ),

    // Zoom & Smooth Bezier
    val currentZoom: Float = 1.0f,
    val targetZoom: Float = 1.0f,
    val minZoom: Float = 0.5f,
    val maxZoom: Float = 10.0f,
    val isZoomAnimating: Boolean = false,
    val smoothZoomConfig: BezierCurveConfig = BezierCurveConfig(),

    // Format, Video, Log & LUT
    val videoResolution: VideoResolution = VideoResolution.FHD_1080P,
    val videoFps: Int = 60,
    val slowMoFps: Int = 120,
    val videoCodec: VideoCodec = VideoCodec.HEVC_10BIT,
    val videoBitrate: VideoBitrateTier = VideoBitrateTier.HIGH,
    val isLogEnabled: Boolean = false,
    val availableLuts: List<LutEntry> = emptyList(),
    val activeLutId: String? = null,

    // Stabilization
    val stabilizationMode: StabilizationMode = StabilizationMode.SUPER,
    val vendorEisSessionMode: VendorEisSessionMode = VendorEisSessionMode.AUTO,
    val stabilizationFallbackNotice: String? = null,

    // Flash & Timer
    val flashMode: FlashMode = FlashMode.OFF,
    val flashBlinkMode: FlashBlinkMode = FlashBlinkMode.TWICE,
    val flashTone: FlashTone = FlashTone.WHITE,
    val flashDurationMs: Int = 250,
    val timerOption: TimerOption = TimerOption.OFF,
    val countdownRemainingSec: Int = 0,

    // Photo, Live Photo, HDR, Night, Aspect, Watermark
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_3_4,
    val isHdrEnabled: Boolean = true,
    val isLivePhotoEnabled: Boolean = false,
    val livePhotoClipLengthSec: Float = 3.0f,
    val isNightLowLightDetected: Boolean = false,
    val isNightShortcutEnabled: Boolean = false,
    val nightStackProgress: Float = 0f,
    val isCapturing: Boolean = false,
    val isWatermarkEnabled: Boolean = false,
    val watermarkTemplate: WatermarkTemplate = WatermarkTemplate.LEICA,
    val frontMirrorMode: FrontMirrorMode = FrontMirrorMode.NORMAL,

    // Cinematic & Portrait
    val depthMode: DepthMode = DepthMode.AI,
    val depthEngine: DepthEngineType = DepthEngineType.MIDAS,
    val depthApertureF: Float = 2.8f,
    val depthEdgeSoftness: Int = 55,
    val bokehBlurStyle: BokehBlurStyle = BokehBlurStyle.NORMAL,
    val depthInferenceMs: Int = 38,
    val rackFocusPoint: Pair<Float, Float>? = null,

    // Pro Controls & Telemetry
    val isIspEnhanced: Boolean = true,
    val isManualIso: Boolean = false,
    val manualIso: Int = 200,
    val isManualShutter: Boolean = false,
    val manualExposureNs: Long = 8_000_000L,
    val evCompensation: Float = 0.0f,
    val isManualWb: Boolean = false,
    val manualWbKelvin: Int = 5200,
    val manualWbTint: Float = 0f,
    val isManualFocus: Boolean = false,
    val manualFocusNormalized: Float = 0.5f,
    val captureRawDng: Boolean = false,
    val focusPeakingColor: PeakingColor = PeakingColor.GREEN,
    val zebraStripesEnabled: Boolean = false,
    val zebraThreshold: Float = 0.94f,
    val guideOverlay: GuideOverlay = GuideOverlay.NONE,
    val showHistogram: Boolean = true,
    val showHudTelemetry: Boolean = true,
    val lumaHistogramBins: List<Float> = List(64) { 0.1f },
    val redHistogramBins: List<Float> = List(64) { 0.1f },
    val greenHistogramBins: List<Float> = List(64) { 0.1f },
    val blueHistogramBins: List<Float> = List(64) { 0.1f },
    val hudTelemetry: HudTelemetry = HudTelemetry(),

    // Color Styles & Filters (2D Matrix COLOR vs TONE -100..+100 & Palette 0..100)
    val photographicStyle: PhotographicStylePreset = PhotographicStylePreset.STANDARD,
    val styleColorX: Float = 0f,
    val styleToneY: Float = 0f,
    val stylePalette: Float = 50f,
    val creativeFilter: CreativeFilter = CreativeFilter.NONE,

    // Recording & Timelapse
    val isRecording: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val timelapseSpeed: TimeLapseSpeed = TimeLapseSpeed.X2,
    val timelapseIntervalSec: Float = 1.0f,
    val timelapseFramesCaptured: Int = 0,

    // Language, Media, Instant Resume & Status
    val language: AppLanguage = AppLanguage.ENGLISH,
    val capturedItems: List<CapturedMediaItem> = emptyList(),
    val statusBannerMessage: String? = null,
    val tapFocusPoint: Pair<Float, Float>? = null,
    val showResumeSnapshot: Boolean = false
)
