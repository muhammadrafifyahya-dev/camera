package com.example.camera.calibration

import android.app.ActivityManager
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import com.example.camera.model.CameraLensProfile
import com.example.camera.model.CameraRole
import com.example.camera.model.DeviceCalibrationProfile
import com.example.camera.model.HardwareSupportLevel
import com.example.camera.model.HighSpeedFpsRange
import com.example.camera.model.ManualCameraOverrides
import com.example.camera.model.VendorEisSessionMode
import com.example.camera.model.VideoResolution
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Scans all camera IDs via CameraManager.cameraIdList (including physical camera IDs),
 * queries StreamConfigurationMap (getOutputSizes, getOutputMinFrameDuration, getHighSpeedVideoFpsRanges),
 * computes exact ultra-wide zoom ratio (0,5 vs 0,6), telephoto sensors, OIS/Preview-EIS, and vendor modes.
 */
class HardwareCalibrationManager(private val context: Context) {

    fun calibrateDevice(overrides: ManualCameraOverrides = ManualCameraOverrides()): DeviceCalibrationProfile {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val lenses = mutableListOf<CameraLensProfile>()

        if (manager != null) {
            val cameraIds = try {
                manager.cameraIdList.toList()
            } catch (_: Exception) {
                emptyList()
            }

            val rawProfiles = cameraIds.mapNotNull { id ->
                try {
                    val chars = manager.getCameraCharacteristics(id)
                    inspectCamera(id, chars)
                } catch (_: Exception) {
                    null
                }
            }

            // Inspect physical camera IDs on API 28+ logical multi-camera devices
            val discoveredIds = rawProfiles.map { it.cameraId }.toMutableSet()
            val extraPhysicalProfiles = mutableListOf<CameraLensProfile>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (id in cameraIds) {
                    try {
                        val logicalChars = manager.getCameraCharacteristics(id)
                        for (physId in logicalChars.physicalCameraIds) {
                            if (physId !in discoveredIds) {
                                discoveredIds.add(physId)
                                runCatching {
                                    val physChars = manager.getCameraCharacteristics(physId)
                                    inspectCamera(physId, physChars)
                                }.getOrNull()?.let { extraPhysicalProfiles.add(it) }
                            }
                        }
                    } catch (_: Exception) {
                        // Hidden physical IDs may not be directly openable on some HALs
                    }
                }
            }

            val allRaw = rawProfiles + extraPhysicalProfiles
            lenses.addAll(assignRolesAndBadges(allRaw))
        }

        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val ramGb = queryTotalRamGb()
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

        return DeviceCalibrationProfile(
            schemaVersion = 1,
            deviceName = deviceName,
            abi = abi,
            totalRamGb = ramGb,
            supportsGles3 = true,
            calibratedAtMs = System.currentTimeMillis(),
            lenses = lenses,
            overrides = overrides
        )
    }

    internal fun inspectCamera(cameraId: String, chars: CameraCharacteristics): CameraLensProfile {
        val lensFacing = chars.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
        val isFront = lensFacing == CameraCharacteristics.LENS_FACING_FRONT

        val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> HardwareSupportLevel.LEGACY
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> HardwareSupportLevel.LIMITED
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> HardwareSupportLevel.FULL
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> HardwareSupportLevel.LEVEL_3
            else -> HardwareSupportLevel.EXTERNAL
        }

        val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet() ?: emptySet()
        val supportsRaw = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW in capabilities
        val supportsManualSensor = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in capabilities
        val supportsManualPost = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING in capabilities

        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList() ?: listOf(4.5f)
        val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        } else null
        val maxDigitalZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f
        val minZoom = zoomRange?.lower ?: 1.0f
        val maxZoom = zoomRange?.upper ?: maxDigitalZoom.coerceAtLeast(1.0f)

        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toSet() ?: emptySet()
        val supportsOis = CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON in oisModes
        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.toSet() ?: emptySet()
        val supportsEis = CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON in eisModes
        // CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION == 2 (API 33+)
        val supportsPreviewEis = Build.VERSION.SDK_INT >= 33 && (2 in eisModes)

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val resolutions = extractSupportedResolutions(map)
        val photoSizes = map?.getOutputSizes(ImageFormat.JPEG)?.sortedByDescending { it.width * it.height }
            ?: listOf(Size(4000, 3000), Size(1920, 1080))
        val highSpeedConfigs = extractHighSpeedConfigs(map)
        val fpsList = extractSupportedFps(chars, map, highSpeedConfigs)

        val vendorEisModes = buildSupportedVendorEisModes(hwLevel, supportsEis || supportsPreviewEis)

        return CameraLensProfile(
            cameraId = cameraId,
            role = if (isFront) CameraRole.FRONT else CameraRole.AUXILIARY,
            isFront = isFront,
            hardwareLevel = hwLevel,
            focalLengthsMm = focalLengths,
            zoomBadge = "1x",
            supportsRaw = supportsRaw,
            supportsManualSensor = supportsManualSensor,
            supportsManualPostProcessing = supportsManualPost,
            supportsControlZoomRatio = zoomRange != null,
            minZoom = minZoom,
            maxZoom = maxZoom,
            isoMin = isoRange?.lower ?: 100,
            isoMax = isoRange?.upper ?: 3200,
            exposureTimeMinNs = expRange?.lower ?: 100_000L,
            exposureTimeMaxNs = expRange?.upper ?: 1_000_000_000L,
            minFocusDistance = minFocusDist,
            supportsOis = supportsOis,
            supportsStandardEis = supportsEis,
            supportsPreviewEis = supportsPreviewEis,
            supportedVideoResolutions = resolutions,
            supportedPhotoSizes = photoSizes,
            supportedFps = fpsList,
            highSpeedConfigs = highSpeedConfigs,
            supportedVendorEisModes = vendorEisModes
        )
    }

    internal fun assignRolesAndBadges(raw: List<CameraLensProfile>): List<CameraLensProfile> {
        if (raw.isEmpty()) return emptyList()
        val backCameras = raw.filter { !it.isFront }
        val frontCameras = raw.filter { it.isFront }

        val mainBack = backCameras.firstOrNull { it.cameraId == "0" }
            ?: backCameras.maxByOrNull { it.supportedPhotoSizes.firstOrNull()?.let { s -> s.width * s.height } ?: 0 }
        val mainFocal = mainBack?.focalLengthsMm?.firstOrNull() ?: 4.7f

        val assignedBack = backCameras.map { cam ->
            val focal = cam.focalLengthsMm.firstOrNull() ?: mainFocal
            val focalRatio = if (mainFocal > 0f) focal / mainFocal else 1f
            val effectiveUwRatio = if (cam.minZoom < 0.9f) min(focalRatio, cam.minZoom) else focalRatio

            when {
                cam.cameraId == mainBack?.cameraId -> cam.copy(role = CameraRole.MAIN, zoomBadge = "1x")
                cam.minZoom <= 0.67f || focalRatio <= 0.67f -> {
                    val label = formatUltrawideBadge(effectiveUwRatio)
                    cam.copy(role = CameraRole.ULTRAWIDE, zoomBadge = label)
                }
                focalRatio > 1.45f -> {
                    val rawMult = focalRatio.roundToInt()
                    val snapped = when {
                        rawMult >= 4 -> 5
                        rawMult == 3 -> 3
                        else -> 2
                    }
                    cam.copy(role = CameraRole.TELEPHOTO, zoomBadge = "$snapped")
                }
                else -> cam.copy(role = CameraRole.AUXILIARY, zoomBadge = "1x")
            }
        }

        val assignedFront = frontCameras.mapIndexed { idx, cam ->
            cam.copy(
                role = if (idx == 0) CameraRole.FRONT else CameraRole.AUXILIARY,
                zoomBadge = "1x"
            )
        }

        return assignedBack + assignedFront
    }

    private fun extractSupportedResolutions(map: StreamConfigurationMap?): List<VideoResolution> {
        if (map == null) return listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P)
        val sizes = try {
            val mediaSizes = map.getOutputSizes(MediaRecorder::class.java)?.toList() ?: emptyList()
            val texSizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList() ?: emptyList()
            (mediaSizes + texSizes).distinct()
        } catch (_: Exception) {
            emptyList()
        }
        val available = VideoResolution.entries.filter { target ->
            sizes.any { it.width >= target.width && it.height >= target.height }
        }
        return available.ifEmpty { listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P) }
    }

    private fun extractHighSpeedConfigs(map: StreamConfigurationMap?): List<HighSpeedFpsRange> {
        if (map == null) return emptyList()
        return try {
            val sizes = map.highSpeedVideoSizes ?: return emptyList()
            val results = mutableListOf<HighSpeedFpsRange>()
            for (size in sizes) {
                val ranges = map.getHighSpeedVideoFpsRangesFor(size) ?: continue
                for (range in ranges) {
                    if (range.upper >= 120) {
                        results.add(
                            HighSpeedFpsRange(
                                width = size.width,
                                height = size.height,
                                minFps = range.lower,
                                maxFps = range.upper
                            )
                        )
                    }
                }
            }
            results.distinctBy { "${it.width}x${it.height}@${it.maxFps}" }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractSupportedFps(
        chars: CameraCharacteristics,
        map: StreamConfigurationMap?,
        highSpeedConfigs: List<HighSpeedFpsRange>
    ): List<Int> {
        val fpsSet = linkedSetOf(24, 30)
        val targetRanges: Array<Range<Int>> =
            chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        for (range in targetRanges) {
            if (range.upper >= 60) fpsSet.add(60)
            if (range.upper >= 120) fpsSet.add(120)
            if (range.upper >= 240) fpsSet.add(240)
        }

        // Also inspect getOutputMinFrameDuration on 1080p/720p streams to unlock 60fps when supported
        if (map != null) {
            runCatching {
                val candidateSizes = map.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray()
                for (s in candidateSizes) {
                    if (s.width in 1280..3840) {
                        val minDurNs = map.getOutputMinFrameDuration(SurfaceTexture::class.java, s)
                        if (minDurNs > 0L) {
                            val maxPossibleFps = (1_000_000_000.0 / minDurNs).roundToInt()
                            if (maxPossibleFps >= 58) fpsSet.add(60)
                        }
                    }
                }
            }
        }

        for (hs in highSpeedConfigs) {
            if (hs.maxFps >= 120) fpsSet.add(120)
            if (hs.maxFps >= 240) fpsSet.add(240)
        }
        return fpsSet.sorted()
    }

    private fun buildSupportedVendorEisModes(
        hwLevel: HardwareSupportLevel,
        supportsEis: Boolean
    ): List<VendorEisSessionMode> {
        if (hwLevel == HardwareSupportLevel.LEGACY) {
            return listOf(VendorEisSessionMode.AUTO, VendorEisSessionMode.STD_0X0)
        }
        return if (supportsEis || hwLevel == HardwareSupportLevel.FULL || hwLevel == HardwareSupportLevel.LEVEL_3) {
            VendorEisSessionMode.entries
        } else {
            listOf(VendorEisSessionMode.AUTO, VendorEisSessionMode.STD_0X0)
        }
    }

    fun resolveCameraForRole(
        profile: DeviceCalibrationProfile,
        role: CameraRole
    ): CameraLensProfile? {
        val overrideId = when (role) {
            CameraRole.MAIN -> profile.overrides.mainCameraId
            CameraRole.ULTRAWIDE -> profile.overrides.ultrawideCameraId
            CameraRole.TELEPHOTO -> profile.overrides.telephotoCameraId
            CameraRole.FRONT -> profile.overrides.frontCameraId
            CameraRole.AUXILIARY -> null
        }
        if (!overrideId.isNullOrBlank()) {
            profile.lenses.firstOrNull { it.cameraId == overrideId }?.let { return it }
        }
        return profile.lenses.firstOrNull { it.role == role }
            ?: profile.lenses.firstOrNull { !it.isFront }
            ?: profile.lenses.firstOrNull()
    }

    private fun queryTotalRamGb(): Int {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val gb = (memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).roundToInt()
            gb.coerceAtLeast(2)
        } catch (_: Exception) {
            8
        }
    }

    companion object {
        /**
         * Maps ultra-wide focal/zoom ratio strictly to "0,5" (<= 0.54f) or "0,6" (0.55f..0.67f).
         */
        fun formatUltrawideBadge(ratio: Float): String =
            if (ratio <= 0.54f) "0,5" else "0,6"

        fun supportsControlZoomRatioApi(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }
}
