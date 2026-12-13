package com.example.camera.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.calibration.CalibrationRepository
import com.example.camera.calibration.HardwareCalibrationManager
import com.example.camera.calibration.PersistedCameraSettings
import com.example.camera.color.ColorSciencePresets
import com.example.camera.color.LutParser
import com.example.camera.color.ParsedLut3D
import com.example.camera.engine.Camera2Controller
import com.example.camera.engine.CubicBezierInterpolator
import com.example.camera.engine.DepthEstimator
import com.example.camera.engine.MultiFrameProcessor
import com.example.camera.gl.CameraGlRenderer
import com.example.camera.gl.VideoMediaEncoder
import com.example.camera.model.ActiveOverlayPanel
import com.example.camera.model.AppLanguage
import com.example.camera.model.AspectRatioOption
import com.example.camera.model.BezierCurveConfig
import com.example.camera.model.BokehBlurStyle
import com.example.camera.model.CameraLensProfile
import com.example.camera.model.CameraMode
import com.example.camera.model.CameraRole
import com.example.camera.model.CameraUiState
import com.example.camera.model.CreativeFilter
import com.example.camera.model.DepthEngineType
import com.example.camera.model.DepthMode
import com.example.camera.model.ExifSummary
import com.example.camera.model.FlashBlinkMode
import com.example.camera.model.FlashMode
import com.example.camera.model.FlashTone
import com.example.camera.model.FrontMirrorMode
import com.example.camera.model.GalleryThemeMode
import com.example.camera.model.GlassIntensity
import com.example.camera.model.GlassLayoutPreset
import com.example.camera.model.GuideOverlay
import com.example.camera.model.LutEntry
import com.example.camera.model.PeakingColor
import com.example.camera.model.PhotographicStylePreset
import com.example.camera.model.StabilizationMode
import com.example.camera.model.TimeLapseSpeed
import com.example.camera.model.TimerOption
import com.example.camera.model.TopHudShortcut
import com.example.camera.model.VendorEisSessionMode
import com.example.camera.model.VideoBitrateTier
import com.example.camera.model.VideoCodec
import com.example.camera.model.VideoResolution
import com.example.camera.model.WatermarkTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.roundToInt

class CameraViewModel(application: Application) : AndroidViewModel(application), SensorEventListener {

    private val calibrationManager = HardwareCalibrationManager(application)
    private val repository = CalibrationRepository(application)
    private val depthEstimator = DepthEstimator(application)
    private val multiFrameProcessor = MultiFrameProcessor(application)
    private val videoEncoder = VideoMediaEncoder(application)
    private val lutCache = mutableMapOf<String, ParsedLut3D>()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _backdropFrame = MutableStateFlow<Pair<Bitmap, Long>?>(null)
    val backdropFrame: StateFlow<Pair<Bitmap, Long>?> = _backdropFrame.asStateFlow()

    val resumeSnapshotBitmap: Bitmap?
        get() = glRenderer.lastResumeSnapshotBitmap

    private val glRenderer = CameraGlRenderer(
        depthEstimator = depthEstimator,
        onHistogramUpdated = { hist ->
            _uiState.update {
                it.copy(
                    lumaHistogramBins = hist.lumaBins,
                    redHistogramBins = hist.redBins,
                    greenHistogramBins = hist.greenBins,
                    blueHistogramBins = hist.blueBins
                )
            }
        },
        onDepthTimeUpdated = { ms ->
            _uiState.update { it.copy(depthInferenceMs = ms) }
        },
        onLiveRingSample = { jpegBytes ->
            videoEncoder.pushLiveRingFrame(jpegBytes, _uiState.value.livePhotoClipLengthSec)
        },
        onBackdropBitmapUpdated = { bmp ->
            _backdropFrame.value = bmp to System.nanoTime()
        }
    )

    private val camera2Controller = Camera2Controller(
        context = application,
        onTelemetry = { telemetry ->
            val lowLight = telemetry.iso >= 1600 && telemetry.exposureNs >= 33_000_000L
            _uiState.update {
                it.copy(
                    hudTelemetry = telemetry.copy(
                        pitchDegrees = it.hudTelemetry.pitchDegrees,
                        rollDegrees = it.hudTelemetry.rollDegrees
                    ),
                    isNightLowLightDetected = lowLight
                )
            }
        },
        onFallbackNotice = { notice ->
            _uiState.update { it.copy(stabilizationFallbackNotice = notice) }
            emitStatusBanner(notice)
        },
        onCameraOpened = { ready ->
            _uiState.update {
                it.copy(
                    isCameraReady = ready,
                    isSwitchingCamera = false,
                    showResumeSnapshot = if (ready) false else it.showResumeSnapshot
                )
            }
        },
        onPreviewSizeSelected = { w, h ->
            glRenderer.setCameraBufferSize(w, h)
        }
    )

    private val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private var zoomJob: Job? = null
    private var recordingTimerJob: Job? = null
    private var timelapseJob: Job? = null
    private var countdownJob: Job? = null
    private var bannerJob: Job? = null
    private var previewSurfaceAttached = false

    init {
        initializeCalibrationAndSettings()
        registerSensors()
    }

    private fun initializeCalibrationAndSettings() {
        viewModelScope.launch(Dispatchers.IO) {
            val savedOverrides = repository.loadManualOverrides()
            val savedSettings = repository.loadSettings()
            val freshProfile = calibrationManager.calibrateDevice(savedOverrides)
            repository.saveCalibrationProfile(freshProfile)

            LutParser.builtInLuts.forEach { entry ->
                lutCache[entry.id] = LutParser.loadBuiltInLut(entry.id)
            }
            val allLuts = LutParser.builtInLuts + savedSettings.customLuts
            val initialLens = calibrationManager.resolveCameraForRole(freshProfile, CameraRole.MAIN)
                ?: freshProfile.lenses.firstOrNull()

            _uiState.update { state ->
                state.copy(
                    calibrationProfile = freshProfile,
                    activeLensProfile = initialLens,
                    minZoom = initialLens?.minZoom ?: 0.5f,
                    maxZoom = initialLens?.maxZoom ?: 10.0f,
                    glassIntensity = savedSettings.glassIntensity,
                    glassTintFraction = savedSettings.glassTintFraction,
                    glassLayoutPreset = savedSettings.glassLayoutPreset,
                    galleryThemeMode = savedSettings.galleryThemeMode,
                    glassAccentArgb = savedSettings.glassAccentArgb,
                    smoothZoomConfig = savedSettings.smoothZoomConfig,
                    videoResolution = resolveValidResolution(savedSettings.videoResolution, initialLens),
                    videoFps = resolveValidFps(savedSettings.videoFps, initialLens),
                    videoCodec = savedSettings.videoCodec,
                    videoBitrate = savedSettings.videoBitrate,
                    isLogEnabled = savedSettings.isLogEnabled,
                    stabilizationMode = savedSettings.stabilizationMode,
                    vendorEisSessionMode = savedSettings.vendorEisSessionMode,
                    aspectRatio = savedSettings.aspectRatio,
                    isHdrEnabled = savedSettings.isHdrEnabled,
                    isLivePhotoEnabled = savedSettings.isLivePhotoEnabled,
                    livePhotoClipLengthSec = savedSettings.livePhotoClipLengthSec,
                    isWatermarkEnabled = savedSettings.isWatermarkEnabled,
                    watermarkTemplate = savedSettings.watermarkTemplate,
                    frontMirrorMode = savedSettings.frontMirrorMode,
                    showHistogram = savedSettings.showHistogram,
                    showHudTelemetry = savedSettings.showHudTelemetry,
                    isIspEnhanced = savedSettings.isIspEnhanced,
                    depthMode = savedSettings.depthMode,
                    depthEngine = savedSettings.depthEngine,
                    depthApertureF = savedSettings.depthApertureF,
                    depthEdgeSoftness = savedSettings.depthEdgeSoftness,
                    bokehBlurStyle = savedSettings.bokehBlurStyle,
                    photographicStyle = savedSettings.photographicStyle,
                    styleColorX = savedSettings.styleColorX,
                    styleToneY = savedSettings.styleToneY,
                    stylePalette = savedSettings.stylePalette,
                    language = savedSettings.language,
                    availableLuts = allLuts,
                    activeLutId = savedSettings.activeLutId
                )
            }
            syncShaderState()
            if (previewSurfaceAttached && _uiState.value.hasCameraPermission && !_uiState.value.isCameraReady) {
                startCameraPipeline()
            }
        }
    }

    fun onPermissionsUpdated(cameraGranted: Boolean, audioGranted: Boolean) {
        val wasGranted = _uiState.value.hasCameraPermission
        _uiState.update { it.copy(hasCameraPermission = cameraGranted, hasAudioPermission = audioGranted) }
        if (cameraGranted && !wasGranted && previewSurfaceAttached) {
            startCameraPipeline()
        }
    }

    fun onPreviewSurfaceAvailable(surface: Surface, width: Int, height: Int) {
        previewSurfaceAttached = true
        glRenderer.start {
            glRenderer.setPreviewSurface(surface, width, height)
            if (_uiState.value.hasCameraPermission && !_uiState.value.isCameraReady && !_uiState.value.isSwitchingCamera) {
                startCameraPipeline()
            }
        }
    }

    fun onPreviewSurfaceDestroyed() {
        previewSurfaceAttached = false
        glRenderer.setPreviewSurface(null, 1, 1)
    }

    fun onAppPaused() {
        if (resumeSnapshotBitmap != null) {
            _uiState.update { it.copy(showResumeSnapshot = true, isCameraReady = false) }
        }
        camera2Controller.closeSessionAndDevice()
    }

    fun onAppResumed() {
        if (previewSurfaceAttached && _uiState.value.hasCameraPermission) {
            startCameraPipeline()
            viewModelScope.launch {
                delay(420L)
                _uiState.update { it.copy(showResumeSnapshot = false) }
            }
        }
    }

    private fun startCameraPipeline() {
        val lens = _uiState.value.activeLensProfile ?: return
        val inputSurface = glRenderer.cameraInputSurface ?: return
        camera2Controller.openCamera(lens, inputSurface, _uiState.value)
    }

    fun emitStatusBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBannerMessage = message) }
        bannerJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { if (it.statusBannerMessage == message) it.copy(statusBannerMessage = null) else it }
        }
    }

    fun selectMode(mode: CameraMode) {
        if (_uiState.value.isRecording || _uiState.value.activeMode == mode) return
        _uiState.update { state ->
            val depthModeForNewMode = when (mode) {
                CameraMode.CINEMATIC, CameraMode.PORTRAIT -> if (state.depthMode == DepthMode.OFF) DepthMode.AI else state.depthMode
                else -> state.depthMode
            }
            state.copy(
                activeMode = mode,
                depthMode = depthModeForNewMode,
                isEditHudMode = false
            )
        }
        syncShaderState()
        camera2Controller.recreateSessionForConfig(_uiState.value)
    }

    fun selectLensRole(role: CameraRole) {
        if (_uiState.value.isRecording) return
        val profile = _uiState.value.calibrationProfile
        val lens = calibrationManager.resolveCameraForRole(profile, role) ?: return
        _uiState.update { state ->
            state.copy(
                activeLensRole = role,
                isFrontCamera = lens.isFront,
                activeLensProfile = lens,
                isSwitchingCamera = true,
                currentZoom = 1.0f,
                targetZoom = 1.0f,
                minZoom = lens.minZoom,
                maxZoom = lens.maxZoom,
                videoResolution = resolveValidResolution(state.videoResolution, lens),
                videoFps = resolveValidFps(state.videoFps, lens)
            )
        }
        syncShaderState()
        startCameraPipeline()
    }

    fun toggleFrontBackCamera() {
        val nextRole = if (_uiState.value.isFrontCamera) CameraRole.MAIN else CameraRole.FRONT
        selectLensRole(nextRole)
    }

    fun animateZoomTo(target: Float) {
        val state = _uiState.value
        val clampedTarget = target.coerceIn(state.minZoom.coerceAtLeast(0.5f), state.maxZoom)
        val startZoom = state.currentZoom
        val cfg = state.smoothZoomConfig

        zoomJob?.cancel()
        zoomJob = viewModelScope.launch {
            _uiState.update { it.copy(targetZoom = clampedTarget, isZoomAnimating = true) }
            val startTime = System.currentTimeMillis()
            val duration = cfg.durationMs.coerceIn(100, 2000).toFloat()
            while (true) {
                val elapsed = (System.currentTimeMillis() - startTime).toFloat()
                val frac = (elapsed / duration).coerceIn(0f, 1f)
                val z = CubicBezierInterpolator.interpolateZoom(startZoom, clampedTarget, frac, cfg)
                _uiState.update { it.copy(currentZoom = z) }
                camera2Controller.updateRepeatingParameters(_uiState.value)
                if (frac >= 1f) break
                delay(16L)
            }
            _uiState.update { it.copy(currentZoom = clampedTarget, isZoomAnimating = false) }
        }
    }

    fun setZoomImmediate(zoom: Float) {
        zoomJob?.cancel()
        val state = _uiState.value
        val clamped = zoom.coerceIn(state.minZoom.coerceAtLeast(0.5f), state.maxZoom)
        _uiState.update { it.copy(currentZoom = clamped, targetZoom = clamped, isZoomAnimating = false) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun testSmoothZoomCurve() {
        viewModelScope.launch {
            val base = 1.0f.coerceIn(_uiState.value.minZoom, _uiState.value.maxZoom)
            val dest = 2.0f.coerceIn(_uiState.value.minZoom, _uiState.value.maxZoom)
            animateZoomTo(dest)
            delay(_uiState.value.smoothZoomConfig.durationMs.toLong() + 180L)
            animateZoomTo(base)
        }
    }

    fun updateSmoothZoomConfig(config: BezierCurveConfig) {
        _uiState.update { it.copy(smoothZoomConfig = config) }
        persistCurrentSettings()
    }

    fun openPanel(panel: ActiveOverlayPanel) {
        val enteringGallery = panel == ActiveOverlayPanel.GALLERY
        _uiState.update {
            it.copy(
                previousPanel = it.activePanel,
                activePanel = panel,
                isEditHudMode = if (panel != ActiveOverlayPanel.QUICK_MENU && panel != ActiveOverlayPanel.NONE) false else it.isEditHudMode,
                showResumeSnapshot = if (enteringGallery && resumeSnapshotBitmap != null) true else it.showResumeSnapshot
            )
        }
    }

    fun closePanel() {
        _uiState.update {
            val back = if (it.activePanel != ActiveOverlayPanel.QUICK_MENU &&
                it.previousPanel == ActiveOverlayPanel.QUICK_MENU
            ) ActiveOverlayPanel.QUICK_MENU else ActiveOverlayPanel.NONE
            it.copy(
                activePanel = back,
                previousPanel = ActiveOverlayPanel.NONE,
                showResumeSnapshot = false
            )
        }
    }

    fun dismissAllPanels() {
        _uiState.update {
            it.copy(
                activePanel = ActiveOverlayPanel.NONE,
                previousPanel = ActiveOverlayPanel.NONE,
                isEditHudMode = false,
                showResumeSnapshot = false
            )
        }
    }

    fun toggleEditHudMode() {
        _uiState.update {
            it.copy(
                isEditHudMode = !it.isEditHudMode,
                activePanel = if (!it.isEditHudMode) ActiveOverlayPanel.NONE else it.activePanel
            )
        }
    }

    fun removePhotoShortcut(shortcut: TopHudShortcut) {
        _uiState.update {
            it.copy(enabledPhotoShortcuts = it.enabledPhotoShortcuts - shortcut)
        }
    }

    fun addPhotoShortcut(shortcut: TopHudShortcut) {
        _uiState.update {
            if (shortcut in it.enabledPhotoShortcuts) it
            else it.copy(enabledPhotoShortcuts = it.enabledPhotoShortcuts + shortcut)
        }
    }

    fun onShutterPressed() {
        val state = _uiState.value
        when (state.activeMode) {
            CameraMode.VIDEO, CameraMode.CINEMATIC, CameraMode.SLOW_MO -> toggleVideoRecording()
            CameraMode.TIMELAPSE -> toggleTimelapse()
            CameraMode.PHOTO, CameraMode.PORTRAIT, CameraMode.NIGHT, CameraMode.PRO -> triggerPhotoWithTimer()
        }
    }

    fun toggleQuickVideoInProMode() {
        toggleVideoRecording()
    }

    fun capturePhotoSnapshotWhileRecording() {
        performStillCapture()
    }

    private fun triggerPhotoWithTimer() {
        val timerSec = _uiState.value.timerOption.seconds
        if (timerSec <= 0) {
            performStillCapture()
            return
        }
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in timerSec downTo 1) {
                _uiState.update { it.copy(countdownRemainingSec = sec) }
                delay(1000L)
            }
            _uiState.update { it.copy(countdownRemainingSec = 0) }
            performStillCapture()
        }
    }

    private fun performStillCapture() {
        val state = _uiState.value
        if (state.isCapturing) return
        _uiState.update {
            it.copy(
                isCapturing = true,
                nightStackProgress = if (state.activeMode == CameraMode.NIGHT || state.isNightShortcutEnabled) 0.15f else 0f
            )
        }

        val isNightActive = state.activeMode == CameraMode.NIGHT ||
            (state.activeMode == CameraMode.PHOTO && state.isNightShortcutEnabled)
        val burstCount = when {
            isNightActive -> 6
            state.activeMode == CameraMode.PHOTO && state.isHdrEnabled -> 4
            else -> 1
        }
        val captureRaw = state.activeMode == CameraMode.PRO && state.captureRawDng &&
            (state.activeLensProfile?.supportsRaw == true)

        camera2Controller.captureStillBurst(
            state = state,
            burstCount = burstCount,
            captureRaw = captureRaw,
            onCaptured = { jpegBytes, extraFrames, _, _ ->
                // Zero Shutter Lockup (<150ms): immediately unlock shutter button once sensor frame arrives
                _uiState.update { it.copy(isCapturing = false) }

                val isLive = state.isLivePhotoEnabled && state.activeMode == CameraMode.PHOTO
                viewModelScope.launch(Dispatchers.IO) {
                    if (isNightActive) {
                        _uiState.update { it.copy(nightStackProgress = 0.65f) }
                    }
                    if (isLive) {
                        videoEncoder.pushLiveRingFrame(jpegBytes, state.livePhotoClipLengthSec)
                    }
                    val ringCount = if (isLive) videoEncoder.snapshotLiveRingBufferCount(state.livePhotoClipLengthSec).coerceAtLeast(12) else 0
                    val t = state.hudTelemetry
                    val lensBadge = state.activeLensProfile?.zoomBadge ?: "1x"
                    val focalMm = state.activeLensProfile?.focalLengthsMm?.firstOrNull() ?: 4.7f
                    val meta = "$lensBadge · ISO ${t.iso} · ${t.shutterSpeedText}"
                    val exif = ExifSummary(
                        cameraModel = state.calibrationProfile.deviceName.ifBlank { "Camera Pro" },
                        lensLabel = lensBadge,
                        focalLengthMm = focalMm,
                        apertureLabel = if (state.activeMode == CameraMode.PORTRAIT || state.activeMode == CameraMode.CINEMATIC) {
                            String.format(java.util.Locale.US, "f/%.1f", state.depthApertureF)
                        } else "f/1.8",
                        iso = t.iso,
                        shutterText = t.shutterSpeedText,
                        evCompensation = state.evCompensation,
                        whiteBalanceK = t.kelvin,
                        colorSpace = if (state.isLogEnabled) "Apple Log" else "Display P3"
                    )

                    val saved = multiFrameProcessor.processAndSaveJpeg(
                        jpegBytes = jpegBytes,
                        rotationDegrees = if (state.isFrontCamera) 270 else 90,
                        isFront = state.isFrontCamera,
                        frontMirrorMode = state.frontMirrorMode,
                        aspectRatio = state.aspectRatio,
                        enableWatermark = state.isWatermarkEnabled,
                        watermarkTemplate = state.watermarkTemplate,
                        watermarkMeta = meta,
                        exifSummary = exif,
                        isNightMode = isNightActive,
                        extraFrames = extraFrames,
                        isHdrEnabled = state.isHdrEnabled,
                        isPortraitMode = state.activeMode == CameraMode.PORTRAIT,
                        portraitApertureF = state.depthApertureF,
                        isLivePhoto = isLive,
                        liveClipFrameCount = ringCount,
                        liveClipDurationSec = if (isLive) state.livePhotoClipLengthSec else 0f
                    )
                    _uiState.update { current ->
                        current.copy(
                            nightStackProgress = 0f,
                            capturedItems = if (saved != null) listOf(saved) + current.capturedItems else current.capturedItems
                        )
                    }
                    if (isLive && saved != null) {
                        emitStatusBanner("Live Photo saved")
                    }
                }
            },
            onRawCaptured = { rawImage, result, chars ->
                viewModelScope.launch(Dispatchers.IO) {
                    val t = state.hudTelemetry
                    val savedRaw = multiFrameProcessor.saveRawDng(
                        rawImage = rawImage,
                        characteristics = chars,
                        captureResult = result,
                        orientationDegrees = if (state.isFrontCamera) 270 else 90,
                        exifSummary = ExifSummary(
                            cameraModel = state.calibrationProfile.deviceName.ifBlank { "Camera Pro" },
                            lensLabel = state.activeLensProfile?.zoomBadge ?: "1x",
                            focalLengthMm = state.activeLensProfile?.focalLengthsMm?.firstOrNull() ?: 4.7f,
                            apertureLabel = "f/1.8",
                            iso = t.iso,
                            shutterText = t.shutterSpeedText,
                            evCompensation = state.evCompensation,
                            whiteBalanceK = t.kelvin
                        )
                    )
                    if (savedRaw != null) {
                        _uiState.update { it.copy(capturedItems = listOf(savedRaw) + it.capturedItems) }
                    }
                }
            },
            onFailed = {
                _uiState.update { it.copy(isCapturing = false, nightStackProgress = 0f) }
            }
        )
    }

    private fun toggleVideoRecording() {
        val state = _uiState.value
        if (state.isRecording) {
            recordingTimerJob?.cancel()
            glRenderer.setEncoderSurface(null, 1, 1)
            viewModelScope.launch(Dispatchers.IO) {
                val saved = videoEncoder.stopRecording()
                _uiState.update {
                    it.copy(
                        isRecording = false,
                        recordingElapsedMs = 0L,
                        capturedItems = if (saved != null) listOf(saved) + it.capturedItems else it.capturedItems
                    )
                }
            }
        } else {
            val fps = if (state.activeMode == CameraMode.SLOW_MO) state.slowMoFps else state.videoFps
            val slowMoFactor = if (state.activeMode == CameraMode.SLOW_MO) (fps / 30f).coerceAtLeast(2f) else 1f
            val res = if (state.activeMode == CameraMode.SLOW_MO) VideoResolution.FHD_1080P else state.videoResolution
            val encSurface = videoEncoder.startRecording(
                resolution = res,
                fps = fps,
                codec = state.videoCodec,
                bitrateTier = state.videoBitrate,
                captureAudio = state.hasAudioPermission && state.activeMode != CameraMode.SLOW_MO,
                slowMoFactor = slowMoFactor
            )
            if (encSurface != null) {
                glRenderer.setEncoderSurface(encSurface, res.width, res.height)
                _uiState.update { it.copy(isRecording = true, recordingElapsedMs = 0L) }
                recordingTimerJob = viewModelScope.launch {
                    val startMs = System.currentTimeMillis()
                    while (true) {
                        delay(200L)
                        _uiState.update { it.copy(recordingElapsedMs = System.currentTimeMillis() - startMs) }
                    }
                }
            } else {
                emitStatusBanner("Video encoder unavailable on this configuration")
            }
        }
    }

    private fun toggleTimelapse() {
        val state = _uiState.value
        if (state.isRecording) {
            timelapseJob?.cancel()
            recordingTimerJob?.cancel()
            glRenderer.setEncoderSurface(null, 1, 1)
            viewModelScope.launch(Dispatchers.IO) {
                val saved = videoEncoder.stopRecording()
                _uiState.update {
                    it.copy(
                        isRecording = false,
                        recordingElapsedMs = 0L,
                        timelapseFramesCaptured = 0,
                        capturedItems = if (saved != null) listOf(saved) + it.capturedItems else it.capturedItems
                    )
                }
            }
        } else {
            val res = state.videoResolution
            val encSurface = videoEncoder.startRecording(
                resolution = res,
                fps = 30,
                codec = state.videoCodec,
                bitrateTier = state.videoBitrate,
                captureAudio = false
            )
            if (encSurface != null) {
                glRenderer.setEncoderSurface(encSurface, res.width, res.height)
                _uiState.update { it.copy(isRecording = true, recordingElapsedMs = 0L, timelapseFramesCaptured = 0) }
                timelapseJob = viewModelScope.launch {
                    val startMs = System.currentTimeMillis()
                    while (true) {
                        val intervalMs = (_uiState.value.timelapseIntervalSec * 1000f).toLong().coerceIn(500L, 60_000L)
                        delay(intervalMs)
                        _uiState.update {
                            it.copy(
                                timelapseFramesCaptured = it.timelapseFramesCaptured + 1,
                                recordingElapsedMs = System.currentTimeMillis() - startMs
                            )
                        }
                    }
                }
            }
        }
    }

    fun onViewfinderTap(nx: Float, ny: Float) {
        val clampedX = nx.coerceIn(0.05f, 0.95f)
        val clampedY = ny.coerceIn(0.05f, 0.95f)
        glRenderer.focusPointX = clampedX
        glRenderer.focusPointY = clampedY
        _uiState.update {
            it.copy(
                tapFocusPoint = clampedX to clampedY,
                rackFocusPoint = if (it.activeMode == CameraMode.CINEMATIC) clampedX to clampedY else it.rackFocusPoint
            )
        }
        camera2Controller.triggerTapFocus(clampedX, clampedY, _uiState.value)
    }

    // Liquid Glass Customizer mutators
    fun setGlassIntensity(intensity: GlassIntensity) {
        _uiState.update { it.copy(glassIntensity = intensity) }
        persistCurrentSettings()
    }

    fun setGlassTintFraction(fraction: Float) {
        _uiState.update { it.copy(glassTintFraction = fraction.coerceIn(0f, 1f)) }
        persistCurrentSettings()
    }

    fun setGlassLayoutPreset(preset: GlassLayoutPreset) {
        _uiState.update { it.copy(glassLayoutPreset = preset) }
        persistCurrentSettings()
    }

    fun setGalleryThemeMode(mode: GalleryThemeMode) {
        _uiState.update { it.copy(galleryThemeMode = mode) }
        persistCurrentSettings()
    }

    fun setGlassAccentArgb(argb: Long) {
        _uiState.update { it.copy(glassAccentArgb = argb) }
        persistCurrentSettings()
    }

    // Flash & Timer
    fun setFlashMode(mode: FlashMode) {
        _uiState.update { it.copy(flashMode = mode) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
        emitStatusBanner("FLASH ${mode.label.uppercase()}")
    }

    fun cycleFlashMode() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        setFlashMode(next)
    }

    fun setFlashBlinkMode(mode: FlashBlinkMode) {
        _uiState.update { it.copy(flashBlinkMode = mode) }
    }

    fun setFlashTone(tone: FlashTone) {
        _uiState.update { it.copy(flashTone = tone) }
    }

    fun setFlashDurationMs(ms: Int) {
        _uiState.update { it.copy(flashDurationMs = ms.coerceIn(100, 500)) }
    }

    fun setTimerOption(timer: TimerOption) {
        _uiState.update { it.copy(timerOption = timer) }
    }

    fun toggleNightShortcut() {
        val next = !_uiState.value.isNightShortcutEnabled
        _uiState.update { it.copy(isNightShortcutEnabled = next) }
        emitStatusBanner(if (next) "NIGHT ON" else "NIGHT OFF")
    }

    fun setLivePhotoEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isLivePhotoEnabled = enabled) }
        syncShaderState()
        camera2Controller.updateRepeatingParameters(_uiState.value)
        persistCurrentSettings()
        emitStatusBanner(if (enabled) "LIVE" else "LIVE OFF")
    }

    fun setLivePhotoClipLength(sec: Float) {
        _uiState.update { it.copy(livePhotoClipLengthSec = sec.coerceIn(1.5f, 5.0f)) }
        persistCurrentSettings()
    }

    fun setAspectRatio(ratio: AspectRatioOption) {
        _uiState.update { it.copy(aspectRatio = ratio) }
        persistCurrentSettings()
    }

    fun setHdrEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isHdrEnabled = enabled) }
        persistCurrentSettings()
        emitStatusBanner(if (enabled) "HDR ON" else "HDR OFF")
    }

    fun setEvCompensation(ev: Float) {
        _uiState.update { it.copy(evCompensation = ev.coerceIn(-3.0f, 3.0f)) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun setGuideOverlay(guide: GuideOverlay) {
        _uiState.update { it.copy(guideOverlay = guide) }
    }

    fun setPhotographicStyle(style: PhotographicStylePreset) {
        _uiState.update {
            it.copy(
                photographicStyle = style,
                styleColorX = style.defaultColorX,
                styleToneY = style.defaultToneY,
                stylePalette = style.defaultPalette
            )
        }
        syncShaderState()
        persistCurrentSettings()
    }

    fun updateStyleMatrix(colorX: Float, toneY: Float) {
        _uiState.update {
            it.copy(
                styleColorX = colorX.coerceIn(-100f, 100f),
                styleToneY = toneY.coerceIn(-100f, 100f)
            )
        }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setStylePalette(palette: Float) {
        _uiState.update { it.copy(stylePalette = palette.coerceIn(0f, 100f)) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setCreativeFilter(filter: CreativeFilter) {
        _uiState.update { it.copy(creativeFilter = filter) }
        syncShaderState()
    }

    fun setWatermarkEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isWatermarkEnabled = enabled) }
        persistCurrentSettings()
    }

    fun setWatermarkTemplate(template: WatermarkTemplate) {
        _uiState.update { it.copy(watermarkTemplate = template, isWatermarkEnabled = true) }
        persistCurrentSettings()
    }

    fun setFrontMirrorMode(mode: FrontMirrorMode) {
        _uiState.update { it.copy(frontMirrorMode = mode) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setShowHistogram(show: Boolean) {
        _uiState.update { it.copy(showHistogram = show) }
        persistCurrentSettings()
    }

    fun setShowHudTelemetry(show: Boolean) {
        _uiState.update { it.copy(showHudTelemetry = show) }
        persistCurrentSettings()
    }

    fun setLanguage(lang: AppLanguage) {
        _uiState.update { it.copy(language = lang) }
        persistCurrentSettings()
    }

    fun setVideoResolution(res: VideoResolution) {
        _uiState.update { it.copy(videoResolution = res) }
        persistCurrentSettings()
    }

    fun setVideoFps(fps: Int) {
        _uiState.update { it.copy(videoFps = fps) }
        syncShaderState()
        camera2Controller.updateRepeatingParameters(_uiState.value)
        persistCurrentSettings()
        emitStatusBanner("${_uiState.value.videoResolution.shortLabel} $fps FPS")
    }

    fun setSlowMoFps(fps: Int) {
        _uiState.update { it.copy(slowMoFps = fps) }
        camera2Controller.recreateSessionForConfig(_uiState.value)
    }

    fun setVideoCodec(codec: VideoCodec) {
        _uiState.update { it.copy(videoCodec = codec) }
        persistCurrentSettings()
    }

    fun setVideoBitrate(tier: VideoBitrateTier) {
        _uiState.update { it.copy(videoBitrate = tier) }
        persistCurrentSettings()
    }

    fun setLogEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isLogEnabled = enabled) }
        syncShaderState()
        persistCurrentSettings()
        emitStatusBanner(if (enabled) "LOG ON" else "LOG OFF")
    }

    fun selectLut(lutId: String?) {
        _uiState.update { it.copy(activeLutId = lutId) }
        val parsed = lutId?.let { lutCache[it] }
        glRenderer.updateLut(parsed)
        syncShaderState()
        persistCurrentSettings()
    }

    fun importExternalLut(uri: Uri, displayName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val id = "lut_${System.currentTimeMillis()}"
                val parsed = LutParser.parseFromUri(getApplication(), uri, displayName, id)
                lutCache[id] = parsed
                val entry = LutEntry(
                    id = id,
                    name = parsed.name,
                    size = parsed.size,
                    isBuiltIn = false,
                    uriString = uri.toString()
                )
                _uiState.update { state ->
                    state.copy(
                        availableLuts = state.availableLuts + entry,
                        activeLutId = id
                    )
                }
                emitStatusBanner("Loaded LUT: ${parsed.name} (${parsed.size}³)")
                glRenderer.updateLut(parsed)
                syncShaderState()
                persistCurrentSettings()
            }.onFailure { err ->
                emitStatusBanner("LUT import error: ${err.message}")
            }
        }
    }

    fun setStabilizationMode(mode: StabilizationMode) {
        _uiState.update { it.copy(stabilizationMode = mode, stabilizationFallbackNotice = null) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
        persistCurrentSettings()
    }

    fun setVendorEisSessionMode(mode: VendorEisSessionMode) {
        _uiState.update { it.copy(vendorEisSessionMode = mode, stabilizationFallbackNotice = null) }
        camera2Controller.recreateSessionForConfig(_uiState.value)
        persistCurrentSettings()
    }

    fun setDepthMode(mode: DepthMode) {
        _uiState.update { it.copy(depthMode = mode) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setDepthEngine(engine: DepthEngineType) {
        _uiState.update { it.copy(depthEngine = engine) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setDepthAperture(f: Float) {
        _uiState.update { it.copy(depthApertureF = f.coerceIn(1.4f, 16f)) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setDepthEdgeSoftness(pct: Int) {
        _uiState.update { it.copy(depthEdgeSoftness = pct.coerceIn(0, 100)) }
        syncShaderState()
        persistCurrentSettings()
    }

    fun setBokehBlurStyle(style: BokehBlurStyle) {
        _uiState.update { it.copy(bokehBlurStyle = style) }
        syncShaderState()
        persistCurrentSettings()
    }

    // Pro manual controls
    fun setIspEnhanced(enabled: Boolean) {
        _uiState.update { it.copy(isIspEnhanced = enabled) }
        syncShaderState()
        camera2Controller.updateRepeatingParameters(_uiState.value)
        persistCurrentSettings()
    }

    fun setManualIso(enabled: Boolean, iso: Int = _uiState.value.manualIso) {
        val minIso = _uiState.value.activeLensProfile?.isoMin ?: 50
        val maxIso = _uiState.value.activeLensProfile?.isoMax ?: 6400
        _uiState.update { it.copy(isManualIso = enabled, manualIso = iso.coerceIn(minIso, maxIso)) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun setManualShutter(enabled: Boolean, exposureNs: Long = _uiState.value.manualExposureNs) {
        _uiState.value.activeLensProfile?.let { lens ->
            val clamped = exposureNs.coerceIn(lens.exposureTimeMinNs, lens.exposureTimeMaxNs)
            _uiState.update { it.copy(isManualShutter = enabled, manualExposureNs = clamped) }
        } ?: _uiState.update { it.copy(isManualShutter = enabled, manualExposureNs = exposureNs) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun setManualWb(enabled: Boolean, kelvin: Int = _uiState.value.manualWbKelvin, tint: Float = _uiState.value.manualWbTint) {
        _uiState.update { it.copy(isManualWb = enabled, manualWbKelvin = kelvin.coerceIn(2000, 8000), manualWbTint = tint.coerceIn(-1f, 1f)) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun setManualFocus(enabled: Boolean, normalized: Float = _uiState.value.manualFocusNormalized) {
        _uiState.update { it.copy(isManualFocus = enabled, manualFocusNormalized = normalized.coerceIn(0f, 1f)) }
        camera2Controller.updateRepeatingParameters(_uiState.value)
    }

    fun setCaptureRawDng(enabled: Boolean) {
        _uiState.update { it.copy(captureRawDng = enabled) }
        camera2Controller.recreateSessionForConfig(_uiState.value)
    }

    fun setFocusPeakingColor(color: PeakingColor) {
        _uiState.update { it.copy(focusPeakingColor = color) }
        syncShaderState()
    }

    fun setZebraStripesEnabled(enabled: Boolean) {
        _uiState.update { it.copy(zebraStripesEnabled = enabled) }
        syncShaderState()
    }

    fun setTimelapseSpeed(speed: TimeLapseSpeed) {
        _uiState.update { it.copy(timelapseSpeed = speed, timelapseIntervalSec = speed.intervalSec) }
    }

    fun setTimelapseInterval(sec: Float) {
        _uiState.update { it.copy(timelapseIntervalSec = sec.coerceIn(0.5f, 60f)) }
    }

    fun cycleCameraIdOverride(role: CameraRole) {
        val profile = _uiState.value.calibrationProfile
        val candidateIds = listOf<String?>(null) + profile.lenses.map { it.cameraId }
        val ov = profile.overrides
        val current = when (role) {
            CameraRole.MAIN -> ov.mainCameraId
            CameraRole.ULTRAWIDE -> ov.ultrawideCameraId
            CameraRole.TELEPHOTO -> ov.telephotoCameraId
            CameraRole.FRONT -> ov.frontCameraId
            CameraRole.AUXILIARY -> null
        }
        val nextIdx = (candidateIds.indexOf(current) + 1) % candidateIds.size
        val nextId = candidateIds[nextIdx]
        val updatedOv = when (role) {
            CameraRole.MAIN -> ov.copy(mainCameraId = nextId)
            CameraRole.ULTRAWIDE -> ov.copy(ultrawideCameraId = nextId)
            CameraRole.TELEPHOTO -> ov.copy(telephotoCameraId = nextId)
            CameraRole.FRONT -> ov.copy(frontCameraId = nextId)
            CameraRole.AUXILIARY -> ov
        }
        val updatedProfile = profile.copy(overrides = updatedOv)
        _uiState.update { it.copy(calibrationProfile = updatedProfile) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveManualOverrides(updatedOv)
            repository.saveCalibrationProfile(updatedProfile)
        }
        if (_uiState.value.activeLensRole == role) {
            selectLensRole(role)
        }
    }

    fun runRecalibration() {
        viewModelScope.launch(Dispatchers.IO) {
            val ov = _uiState.value.calibrationProfile.overrides
            val fresh = calibrationManager.calibrateDevice(ov)
            repository.saveCalibrationProfile(fresh)
            val lens = calibrationManager.resolveCameraForRole(fresh, _uiState.value.activeLensRole)
            _uiState.update {
                it.copy(
                    calibrationProfile = fresh,
                    activeLensProfile = lens ?: it.activeLensProfile
                )
            }
            emitStatusBanner("Calibrated ${fresh.lenses.size} lenses (${fresh.deviceName})")
        }
    }

    private fun syncShaderState() {
        val s = _uiState.value
        val activeDepth = if (s.activeMode == CameraMode.CINEMATIC || s.activeMode == CameraMode.PORTRAIT) {
            s.depthMode
        } else {
            DepthMode.OFF
        }
        val denoise = when {
            s.activeMode == CameraMode.VIDEO && s.videoFps >= 60 -> 0.52f
            s.activeMode == CameraMode.NIGHT || s.isNightLowLightDetected -> 0.65f
            s.isIspEnhanced -> 0.25f
            else -> 0f
        }
        glRenderer.shaderUniforms = ColorSciencePresets.buildUniforms(
            isLogEnabled = s.isLogEnabled,
            hasActiveLut = s.activeLutId != null,
            style = s.photographicStyle,
            styleColorX = s.styleColorX,
            styleToneY = s.styleToneY,
            stylePalette = s.stylePalette,
            filterIndex = s.creativeFilter.shaderIndex,
            denoiseStrength = denoise
        )
        glRenderer.depthMode = activeDepth
        glRenderer.depthEngine = s.depthEngine
        glRenderer.apertureStrength = ((16f - s.depthApertureF.coerceIn(1.4f, 16f)) / 14.6f).coerceIn(0f, 1f)
        glRenderer.edgeSoftness = s.depthEdgeSoftness / 100f
        glRenderer.blurStyle = s.bokehBlurStyle
        glRenderer.peakingColor = if (s.activeMode == CameraMode.PRO) s.focusPeakingColor else PeakingColor.OFF
        glRenderer.zebraEnabled = s.activeMode == CameraMode.PRO && s.zebraStripesEnabled
        glRenderer.zebraThreshold = s.zebraThreshold
        glRenderer.isFrontMirroredPreview = s.isFrontCamera && s.frontMirrorMode == FrontMirrorMode.MIRROR
        glRenderer.isLiveRingSamplingEnabled = s.isLivePhotoEnabled && s.activeMode == CameraMode.PHOTO
        glRenderer.isBackdropCaptureEnabled = s.glassIntensity != GlassIntensity.OFF
    }

    private fun persistCurrentSettings() {
        val s = _uiState.value
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSettings(
                PersistedCameraSettings(
                    glassIntensity = s.glassIntensity,
                    glassTintFraction = s.glassTintFraction,
                    glassLayoutPreset = s.glassLayoutPreset,
                    galleryThemeMode = s.galleryThemeMode,
                    glassAccentArgb = s.glassAccentArgb,
                    smoothZoomConfig = s.smoothZoomConfig,
                    videoResolution = s.videoResolution,
                    videoFps = s.videoFps,
                    videoCodec = s.videoCodec,
                    videoBitrate = s.videoBitrate,
                    isLogEnabled = s.isLogEnabled,
                    stabilizationMode = s.stabilizationMode,
                    vendorEisSessionMode = s.vendorEisSessionMode,
                    aspectRatio = s.aspectRatio,
                    isHdrEnabled = s.isHdrEnabled,
                    isLivePhotoEnabled = s.isLivePhotoEnabled,
                    livePhotoClipLengthSec = s.livePhotoClipLengthSec,
                    isWatermarkEnabled = s.isWatermarkEnabled,
                    watermarkTemplate = s.watermarkTemplate,
                    frontMirrorMode = s.frontMirrorMode,
                    showHistogram = s.showHistogram,
                    showHudTelemetry = s.showHudTelemetry,
                    isIspEnhanced = s.isIspEnhanced,
                    depthMode = s.depthMode,
                    depthEngine = s.depthEngine,
                    depthApertureF = s.depthApertureF,
                    depthEdgeSoftness = s.depthEdgeSoftness,
                    bokehBlurStyle = s.bokehBlurStyle,
                    photographicStyle = s.photographicStyle,
                    styleColorX = s.styleColorX,
                    styleToneY = s.styleToneY,
                    stylePalette = s.stylePalette,
                    language = s.language,
                    activeLutId = s.activeLutId,
                    customLuts = s.availableLuts.filter { !it.isBuiltIn }
                )
            )
        }
    }

    private fun resolveValidResolution(wanted: VideoResolution, lens: CameraLensProfile?): VideoResolution {
        val supported = lens?.supportedVideoResolutions ?: return wanted
        return if (wanted in supported) wanted else supported.lastOrNull() ?: VideoResolution.FHD_1080P
    }

    private fun resolveValidFps(wanted: Int, lens: CameraLensProfile?): Int {
        val supported = lens?.supportedFps ?: return wanted
        return if (wanted in supported) wanted else supported.firstOrNull { it == 60 } ?: supported.firstOrNull { it == 30 } ?: supported.firstOrNull() ?: 30
    }

    private fun registerSensors() {
        val manager = sensorManager ?: return
        val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel != null) {
            manager.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val roll = (atan2(x.toDouble(), y.toDouble()) * 180.0 / Math.PI).toFloat()
            val pitch = (atan2(z.toDouble(), y.toDouble()) * 180.0 / Math.PI).toFloat()
            _uiState.update {
                it.copy(
                    hudTelemetry = it.hudTelemetry.copy(
                        rollDegrees = (roll * 10f).roundToInt() / 10f,
                        pitchDegrees = (pitch * 10f).roundToInt() / 10f
                    )
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCleared() {
        super.onCleared()
        sensorManager?.unregisterListener(this)
        camera2Controller.release()
        glRenderer.release()
        depthEstimator.release()
    }
}
