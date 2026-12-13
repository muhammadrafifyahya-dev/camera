package com.example.camera.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import com.example.camera.model.CameraLensProfile
import com.example.camera.model.CameraMode
import com.example.camera.model.CameraUiState
import com.example.camera.model.FlashBlinkMode
import com.example.camera.model.FlashMode
import com.example.camera.model.HudTelemetry
import com.example.camera.model.StabilizationMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full Camera2 HAL controller using a single-actor limitedParallelism(1) executor
 * to serialize open/close/reconfigure cycles safely without CameraAccessException races.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Camera2Controller(
    private val context: Context,
    private val onTelemetry: (HudTelemetry) -> Unit,
    private val onFallbackNotice: (String) -> Unit,
    private val onCameraOpened: (Boolean) -> Unit,
    private val onPreviewSizeSelected: (Int, Int) -> Unit = { _, _ -> }
) {

    companion object {
        private const val TAG = "Camera2Controller"
        private const val CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION = 2
    }

    private val cameraActorDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val actorScope = CoroutineScope(SupervisorJob() + cameraActorDispatcher)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private val sessionExecutor = Executors.newSingleThreadExecutor()

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var activeCharacteristics: CameraCharacteristics? = null
    private var activeCameraId: String = "0"
    private var lastCaptureResult: TotalCaptureResult? = null

    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null

    private val zslJpegRing = ArrayDeque<ByteArray>(8)
    private var pendingPhotoCallback: ((ByteArray, List<ByteArray>, TotalCaptureResult?, CameraCharacteristics?) -> Unit)? = null
    private var pendingRawCallback: ((Image, TotalCaptureResult, CameraCharacteristics) -> Unit)? = null
    private var latestState: CameraUiState = CameraUiState()

    fun start() {
        if (cameraThread != null) return
        val thread = HandlerThread("Camera2BgThread").apply { start() }
        cameraThread = thread
        cameraHandler = Handler(thread.looper)
    }

    @SuppressLint("MissingPermission")
    fun openCamera(
        lensProfile: CameraLensProfile,
        previewSurface: Surface,
        state: CameraUiState
    ) {
        start()
        this.previewSurface = previewSurface
        this.latestState = state
        this.activeCameraId = lensProfile.cameraId

        actorScope.launch {
            closeSessionAndDeviceInternal()
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (manager == null) {
                onCameraOpened(false)
                return@launch
            }
            try {
                val chars = manager.getCameraCharacteristics(lensProfile.cameraId)
                activeCharacteristics = chars

                val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val previewSizes = streamMap?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
                val bestPreview = previewSizes
                    .filter { it.width <= 1920 && it.height <= 1080 }
                    .maxByOrNull { it.width * it.height }
                    ?: previewSizes.minByOrNull { it.width * it.height }
                    ?: Size(1280, 720)
                onPreviewSizeSelected(bestPreview.width, bestPreview.height)

                val photoSize = lensProfile.supportedPhotoSizes.firstOrNull() ?: Size(4000, 3000)
                jpegReader = ImageReader.newInstance(photoSize.width, photoSize.height, ImageFormat.JPEG, 8).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        img.close()

                        val cb = pendingPhotoCallback
                        if (cb != null) {
                            pendingPhotoCallback = null
                            val extras = synchronized(zslJpegRing) { zslJpegRing.toList() }
                            cb(bytes, extras, lastCaptureResult, activeCharacteristics)
                        } else {
                            synchronized(zslJpegRing) {
                                if (zslJpegRing.size >= 7) zslJpegRing.removeFirst()
                                zslJpegRing.addLast(bytes)
                            }
                        }
                    }, cameraHandler)
                }

                if (lensProfile.supportsRaw) {
                    val rawSize = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                        ?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
                    if (rawSize != null) {
                        rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                            setOnImageAvailableListener({ reader ->
                                val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                                val cb = pendingRawCallback
                                val res = lastCaptureResult
                                val ch = activeCharacteristics
                                if (cb != null && res != null && ch != null) {
                                    pendingRawCallback = null
                                    cb(img, res, ch)
                                }
                                img.close()
                            }, cameraHandler)
                        }
                    }
                }

                manager.openCamera(lensProfile.cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        actorScope.launch {
                            cameraDevice = camera
                            createSessionInternal(latestState)
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        runCatching { camera.close() }
                        cameraDevice = null
                        onCameraOpened(false)
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        Log.e(TAG, "CameraDevice error=$error")
                        runCatching { camera.close() }
                        cameraDevice = null
                        onCameraOpened(false)
                    }
                }, cameraHandler)
            } catch (e: CameraAccessException) {
                Log.e(TAG, "CameraAccessException in openCamera: ${e.message}")
                onFallbackNotice("Camera HAL busy; retrying safely")
                onCameraOpened(false)
            } catch (e: Exception) {
                Log.e(TAG, "openCamera failed: ${e.message}")
                onCameraOpened(false)
            }
        }
    }

    fun updateRepeatingParameters(state: CameraUiState) {
        this.latestState = state
        actorScope.launch {
            val session = captureSession ?: return@launch
            val device = cameraDevice ?: return@launch
            val pSurface = previewSurface ?: return@launch
            if (!pSurface.isValid) return@launch
            try {
                val template = if (state.activeMode == CameraMode.VIDEO || state.activeMode == CameraMode.CINEMATIC) {
                    CameraDevice.TEMPLATE_RECORD
                } else {
                    CameraDevice.TEMPLATE_PREVIEW
                }
                val builder = device.createCaptureRequest(template)
                builder.addTarget(pSurface)
                applyCaptureControls(builder, state, isStillCapture = false)
                if (session is CameraConstrainedHighSpeedCaptureSession) {
                    val burst = session.createHighSpeedRequestList(builder.build())
                    session.setRepeatingBurst(burst, captureCallback, cameraHandler)
                } else {
                    session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
                }
            } catch (e: Exception) {
                Log.w(TAG, "updateRepeatingParameters failed: ${e.message}")
            }
        }
    }

    fun triggerTapFocus(nx: Float, ny: Float, state: CameraUiState) {
        this.latestState = state
        actorScope.launch {
            val session = captureSession ?: return@launch
            val device = cameraDevice ?: return@launch
            val pSurface = previewSurface ?: return@launch
            val chars = activeCharacteristics ?: return@launch
            if (!pSurface.isValid || session is CameraConstrainedHighSpeedCaptureSession) return@launch

            runCatching {
                val arraySize = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@runCatching
                val cx = (nx.coerceIn(0.05f, 0.95f) * arraySize.width()).roundToInt()
                val cy = (ny.coerceIn(0.05f, 0.95f) * arraySize.height()).roundToInt()
                val half = (minOf(arraySize.width(), arraySize.height()) * 0.08f).roundToInt().coerceAtLeast(32)
                val rect = Rect(
                    (cx - half).coerceAtLeast(0),
                    (cy - half).coerceAtLeast(0),
                    (cx + half).coerceAtMost(arraySize.width()),
                    (cy + half).coerceAtMost(arraySize.height())
                )
                val metering = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX - 1))

                val focusReq = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(pSurface)
                    applyCaptureControls(this, state, isStillCapture = false)
                    if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0) {
                        set(CaptureRequest.CONTROL_AF_REGIONS, metering)
                    }
                    if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0) {
                        set(CaptureRequest.CONTROL_AE_REGIONS, metering)
                    }
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
                }.build()
                session.capture(focusReq, captureCallback, cameraHandler)
                updateRepeatingParameters(state)
            }
        }
    }

    fun recreateSessionForConfig(state: CameraUiState) {
        this.latestState = state
        actorScope.launch {
            if (cameraDevice != null && previewSurface != null) {
                createSessionInternal(state)
            }
        }
    }

    fun captureStillBurst(
        state: CameraUiState,
        burstCount: Int,
        captureRaw: Boolean,
        onCaptured: (ByteArray, List<ByteArray>, TotalCaptureResult?, CameraCharacteristics?) -> Unit,
        onRawCaptured: ((Image, TotalCaptureResult, CameraCharacteristics) -> Unit)? = null,
        onFailed: () -> Unit = {}
    ) {
        this.latestState = state
        actorScope.launch {
            val session = captureSession
            val device = cameraDevice
            val jSurface = jpegReader?.surface
            if (session == null || device == null || jSurface == null) {
                onFailed()
                return@launch
            }

            pendingPhotoCallback = onCaptured
            if (captureRaw && rawReader != null) {
                pendingRawCallback = onRawCaptured
            }

            val stillCb = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    req: CaptureRequest,
                    res: TotalCaptureResult
                ) {
                    captureCallback.onCaptureCompleted(s, req, res)
                }

                override fun onCaptureFailed(
                    s: CameraCaptureSession,
                    req: CaptureRequest,
                    failure: android.hardware.camera2.CaptureFailure
                ) {
                    if (pendingPhotoCallback != null) {
                        pendingPhotoCallback = null
                        pendingRawCallback = null
                        onFailed()
                    }
                }
            }

            try {
                if (state.flashMode == FlashMode.ON && state.flashBlinkMode == FlashBlinkMode.TWICE) {
                    triggerFlashBlinkPulse(device, session, state.flashDurationMs)
                }

                val requests = mutableListOf<CaptureRequest>()
                val count = burstCount.coerceIn(1, 8)
                for (i in 0 until count) {
                    val b = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    b.addTarget(jSurface)
                    if (captureRaw && i == 0) {
                        rawReader?.surface?.let { b.addTarget(it) }
                    }
                    applyCaptureControls(b, state, isStillCapture = true)
                    if (state.activeMode == CameraMode.NIGHT && count > 1) {
                        val evRange = activeCharacteristics?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                        val evStep = (i - count / 2) * 2
                        val clampedEv = if (evRange != null) evStep.coerceIn(evRange.lower, evRange.upper) else evStep
                        b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, clampedEv)
                    }
                    requests.add(b.build())
                }
                if (requests.size == 1) {
                    session.capture(requests.first(), stillCb, cameraHandler)
                } else {
                    session.captureBurst(requests, stillCb, cameraHandler)
                }
            } catch (e: Exception) {
                Log.e(TAG, "captureStillBurst failed: ${e.message}")
                pendingPhotoCallback = null
                pendingRawCallback = null
                onFailed()
            }
        }
    }

    private fun triggerFlashBlinkPulse(
        device: CameraDevice,
        session: CameraCaptureSession,
        durationMs: Int
    ) {
        val pSurface = previewSurface ?: return
        runCatching {
            val torchOn = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(pSurface)
                set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            }.build()
            session.capture(torchOn, null, cameraHandler)
            Thread.sleep((durationMs / 3L).coerceIn(40L, 160L))
            val torchOff = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(pSurface)
                set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }.build()
            session.capture(torchOff, null, cameraHandler)
            Thread.sleep(50L)
        }
    }

    private fun createSessionInternal(state: CameraUiState) {
        val device = cameraDevice ?: return
        val pSurface = previewSurface ?: return
        if (!pSurface.isValid) {
            onCameraOpened(false)
            return
        }
        val outputs = mutableListOf(pSurface)
        jpegReader?.surface?.let { outputs.add(it) }
        if (state.captureRawDng) rawReader?.surface?.let { outputs.add(it) }

        runCatching { captureSession?.close() }
        captureSession = null

        val isSlowMoHighSpeed = state.activeMode == CameraMode.SLOW_MO &&
            state.slowMoFps >= 120 &&
            (state.activeLensProfile?.highSpeedConfigs?.isNotEmpty() == true)

        if (isSlowMoHighSpeed) {
            try {
                @Suppress("DEPRECATION")
                device.createConstrainedHighSpeedCaptureSession(
                    listOf(pSurface),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            captureSession = session
                            updateRepeatingParameters(state)
                            onCameraOpened(true)
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            onFallbackNotice("High-speed ${state.slowMoFps}fps rejected by HAL; using standard session")
                            createStandardSession(device, outputs, state)
                        }
                    },
                    cameraHandler
                )
                return
            } catch (_: Exception) {
                onFallbackNotice("High-speed session unavailable; using standard session")
            }
        }

        val vendorSessionId = state.vendorEisSessionMode.sessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            vendorSessionId != null &&
            vendorSessionId != 0 &&
            state.stabilizationMode != StabilizationMode.OFF
        ) {
            try {
                val outputConfigs = outputs.map { OutputConfiguration(it) }
                val sessionConfig = SessionConfiguration(
                    vendorSessionId,
                    outputConfigs,
                    sessionExecutor,
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            captureSession = session
                            updateRepeatingParameters(state)
                            onCameraOpened(true)
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            onFallbackNotice("Vendor EIS ID 0x${vendorSessionId.toString(16)} rejected; reverted to Std EIS")
                            createStandardSession(device, outputs, state)
                        }
                    }
                )
                device.createCaptureSession(sessionConfig)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Vendor session mode 0x${vendorSessionId.toString(16)} threw ${e.message}, falling back")
                onFallbackNotice("Vendor EIS 0x${vendorSessionId.toString(16)} unsupported; reverted to Std")
            }
        }

        createStandardSession(device, outputs, state)
    }

    @Suppress("DEPRECATION")
    private fun createStandardSession(
        device: CameraDevice,
        outputs: List<Surface>,
        state: CameraUiState
    ) {
        try {
            device.createCaptureSession(
                outputs,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        updateRepeatingParameters(state)
                        onCameraOpened(true)
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.e(TAG, "Standard capture session configure failed")
                        onCameraOpened(false)
                    }
                },
                cameraHandler
            )
        } catch (e: CameraAccessException) {
            Log.e(TAG, "createStandardSession failed: ${e.message}")
            onCameraOpened(false)
        }
    }

    private fun applyCaptureControls(
        builder: CaptureRequest.Builder,
        state: CameraUiState,
        isStillCapture: Boolean
    ) {
        val chars = activeCharacteristics

        // 1. Zoom Ratio (API 30+ CONTROL_ZOOM_RATIO with SCALER_CROP_REGION fallback)
        val zoom = state.currentZoom.coerceIn(state.minZoom.coerceAtLeast(0.5f), state.maxZoom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && state.activeLensProfile?.supportsControlZoomRatio == true) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        } else if (chars != null) {
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (activeArray != null && zoom > 1.0f) {
                val cropW = (activeArray.width() / zoom).roundToInt().coerceAtLeast(64)
                val cropH = (activeArray.height() / zoom).roundToInt().coerceAtLeast(64)
                val x = (activeArray.width() - cropW) / 2
                val y = (activeArray.height() - cropH) / 2
                builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(x, y, x + cropW, y + cropH))
            }
        }

        // 2. Stabilization (OIS + Preview/Video EIS)
        // Live Photo on PHOTO mode forces super-stable OIS + Preview EIS for jitter-free motion clip
        val livePhotoStabActive = state.activeMode == CameraMode.PHOTO && state.isLivePhotoEnabled
        val stabEnabled = state.stabilizationMode != StabilizationMode.OFF || livePhotoStabActive
        if (state.activeLensProfile?.supportsOis == true) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (stabEnabled) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }
        val wantsPreviewEis = livePhotoStabActive || state.activeMode == CameraMode.PHOTO || state.activeMode == CameraMode.PORTRAIT
        if (stabEnabled) {
            if (wantsPreviewEis && state.activeLensProfile?.supportsPreviewEis == true) {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                )
            } else if (state.activeLensProfile?.supportsStandardEis == true) {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            }
        } else if (state.activeLensProfile?.supportsStandardEis == true) {
            builder.set(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )
        }

        // 3. Target FPS Range (unlock 60/120/240fps without clamping to 30fps)
        val targetFps = when {
            state.activeMode == CameraMode.SLOW_MO -> state.slowMoFps
            state.activeMode == CameraMode.VIDEO || state.activeMode == CameraMode.CINEMATIC -> state.videoFps
            livePhotoStabActive && (state.activeLensProfile?.supportedFps?.contains(60) == true) -> 60
            else -> 30
        }
        val availableFpsRanges = chars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        if (!availableFpsRanges.isNullOrEmpty()) {
            // Prefer exact locked [targetFps, targetFps] first, then nearest upper with highest lower bound
            val exactLocked = availableFpsRanges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
            val bestRange = exactLocked ?: availableFpsRanges
                .sortedWith(compareBy<Range<Int>> { abs(it.upper - targetFps) }.thenByDescending { it.lower })
                .first()
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(targetFps, targetFps))
        }

        // 4. Hardware ISP Anti-Noise & Edge Quality
        val ispOn = state.activeMode != CameraMode.PRO || state.isIspEnhanced
        if (ispOn) {
            builder.set(
                CaptureRequest.NOISE_REDUCTION_MODE,
                if (isStillCapture) CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                else CaptureRequest.NOISE_REDUCTION_MODE_FAST
            )
            builder.set(
                CaptureRequest.EDGE_MODE,
                if (isStillCapture) CaptureRequest.EDGE_MODE_HIGH_QUALITY
                else CaptureRequest.EDGE_MODE_FAST
            )
        } else {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
            builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
        }

        // 5. Pro Manual Exposure / ISO / EV / Flash (with Smart Exposure & ISO priority)
        val manualActive = state.activeMode == CameraMode.PRO && (state.isManualIso || state.isManualShutter)
        if (manualActive && state.activeLensProfile?.supportsManualSensor == true) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, state.manualIso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, state.manualExposureNs)
        } else {
            val aeMode = when (state.flashMode) {
                FlashMode.AUTO -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                FlashMode.ON -> if (isStillCapture) CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH else CaptureRequest.CONTROL_AE_MODE_ON
                FlashMode.OFF, FlashMode.TORCH -> CaptureRequest.CONTROL_AE_MODE_ON
            }
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            val evRange = chars?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            if (evRange != null && (evRange.lower != 0 || evRange.upper != 0)) {
                val step = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat()?.takeIf { it > 0f } ?: (1f / 6f)
                val evSteps = (state.evCompensation / step).roundToInt().coerceIn(evRange.lower, evRange.upper)
                builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps)
            }
        }

        if (state.flashMode == FlashMode.TORCH) {
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
        } else if (state.flashMode == FlashMode.OFF) {
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
        }

        // 6. White Balance (Kelvin + Tint)
        if (state.activeMode == CameraMode.PRO && state.isManualWb) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggbGains(state.manualWbKelvin, state.manualWbTint))
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        }

        // 7. Focus (Manual diopter vs Continuous AF locked for instant resume)
        val maxDiopter = state.activeLensProfile?.minFocusDistance ?: 0f
        if (state.activeMode == CameraMode.PRO && state.isManualFocus && maxDiopter > 0f) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, (1f - state.manualFocusNormalized) * maxDiopter)
        } else {
            val afMode = if (state.activeMode == CameraMode.VIDEO || state.activeMode == CameraMode.CINEMATIC) {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            } else {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, afMode)
        }
    }

    private fun kelvinToRggbGains(kelvin: Int, tint: Float): RggbChannelVector {
        val norm = ((kelvin - 2000f) / 6000f).coerceIn(0f, 1f)
        val red = (1.1f + norm * 1.4f).coerceIn(0.8f, 3.0f)
        val green = (1.0f - tint * 0.18f).coerceIn(0.75f, 1.35f)
        val blue = (2.4f - norm * 1.4f).coerceIn(0.8f, 3.0f)
        return RggbChannelVector(red, green, green, blue)
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            lastCaptureResult = result
            val iso = result.get(TotalCaptureResult.SENSOR_SENSITIVITY) ?: latestState.manualIso
            val expNs = result.get(TotalCaptureResult.SENSOR_EXPOSURE_TIME) ?: latestState.manualExposureNs
            val focusDist = result.get(TotalCaptureResult.LENS_FOCUS_DISTANCE)
            val focusLabel = if (latestState.isManualFocus) {
                String.format(Locale.US, "%.1fm", (1f / (focusDist?.coerceAtLeast(0.1f) ?: 1f)))
            } else "AF"

            onTelemetry(
                HudTelemetry(
                    iso = iso,
                    shutterSpeedText = formatExposureNs(expNs),
                    exposureNs = expNs,
                    ev = latestState.evCompensation,
                    kelvin = latestState.manualWbKelvin,
                    focusDistanceLabel = focusLabel,
                    currentFps = if (latestState.activeMode == CameraMode.SLOW_MO) latestState.slowMoFps.toFloat() else latestState.videoFps.toFloat(),
                    activeCameraId = activeCameraId,
                    activeEisSessionLabel = latestState.vendorEisSessionMode.label
                )
            )
        }
    }

    fun formatExposureNs(ns: Long): String {
        val sec = ns / 1_000_000_000.0
        return if (sec >= 0.4) {
            String.format(Locale.US, "%.1fs", sec)
        } else {
            val denom = (1.0 / sec.coerceAtLeast(1e-5)).roundToInt().coerceAtLeast(1)
            "1/$denom"
        }
    }

    private fun closeSessionAndDeviceInternal() {
        runCatching { captureSession?.close() }
        runCatching { cameraDevice?.close() }
        runCatching { jpegReader?.close() }
        runCatching { rawReader?.close() }
        captureSession = null
        cameraDevice = null
        jpegReader = null
        rawReader = null
    }

    fun closeSessionAndDevice() {
        actorScope.launch {
            closeSessionAndDeviceInternal()
        }
    }

    fun release() {
        actorScope.launch {
            closeSessionAndDeviceInternal()
            cameraThread?.quitSafely()
            cameraThread = null
            cameraHandler = null
        }
        actorScope.cancel()
        sessionExecutor.shutdownNow()
    }
}
