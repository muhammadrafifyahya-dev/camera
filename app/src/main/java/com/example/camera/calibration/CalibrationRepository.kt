package com.example.camera.calibration

import android.content.Context
import android.util.Size
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.camera.model.AppLanguage
import com.example.camera.model.AspectRatioOption
import com.example.camera.model.BezierCurveConfig
import com.example.camera.model.BokehBlurStyle
import com.example.camera.model.CameraLensProfile
import com.example.camera.model.CameraRole
import com.example.camera.model.DepthEngineType
import com.example.camera.model.DepthMode
import com.example.camera.model.DeviceCalibrationProfile
import com.example.camera.model.FrontMirrorMode
import com.example.camera.model.GalleryThemeMode
import com.example.camera.model.GlassIntensity
import com.example.camera.model.GlassLayoutPreset
import com.example.camera.model.HardwareSupportLevel
import com.example.camera.model.HighSpeedFpsRange
import com.example.camera.model.LutEntry
import com.example.camera.model.ManualCameraOverrides
import com.example.camera.model.PhotographicStylePreset
import com.example.camera.model.StabilizationMode
import com.example.camera.model.VendorEisSessionMode
import com.example.camera.model.VideoBitrateTier
import com.example.camera.model.VideoCodec
import com.example.camera.model.VideoResolution
import com.example.camera.model.WatermarkTemplate
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.cameraDataStore: DataStore<Preferences> by preferencesDataStore(name = "camera_pro_prefs")

data class PersistedCameraSettings(
    val glassIntensity: GlassIntensity = GlassIntensity.FULL,
    val glassTintFraction: Float = 0.35f,
    val glassLayoutPreset: GlassLayoutPreset = GlassLayoutPreset.IOS_27,
    val galleryThemeMode: GalleryThemeMode = GalleryThemeMode.DARK,
    val glassAccentArgb: Long = 0xFFFACC15L,
    val smoothZoomConfig: BezierCurveConfig = BezierCurveConfig(),
    val videoResolution: VideoResolution = VideoResolution.FHD_1080P,
    val videoFps: Int = 60,
    val videoCodec: VideoCodec = VideoCodec.HEVC_10BIT,
    val videoBitrate: VideoBitrateTier = VideoBitrateTier.HIGH,
    val isLogEnabled: Boolean = false,
    val stabilizationMode: StabilizationMode = StabilizationMode.SUPER,
    val vendorEisSessionMode: VendorEisSessionMode = VendorEisSessionMode.AUTO,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_3_4,
    val isHdrEnabled: Boolean = true,
    val isLivePhotoEnabled: Boolean = false,
    val livePhotoClipLengthSec: Float = 3.0f,
    val isWatermarkEnabled: Boolean = false,
    val watermarkTemplate: WatermarkTemplate = WatermarkTemplate.LEICA,
    val frontMirrorMode: FrontMirrorMode = FrontMirrorMode.NORMAL,
    val showHistogram: Boolean = true,
    val showHudTelemetry: Boolean = true,
    val isIspEnhanced: Boolean = true,
    val depthMode: DepthMode = DepthMode.AI,
    val depthEngine: DepthEngineType = DepthEngineType.MIDAS,
    val depthApertureF: Float = 2.8f,
    val depthEdgeSoftness: Int = 55,
    val bokehBlurStyle: BokehBlurStyle = BokehBlurStyle.NORMAL,
    val photographicStyle: PhotographicStylePreset = PhotographicStylePreset.STANDARD,
    val styleColorX: Float = 0f,
    val styleToneY: Float = 0f,
    val stylePalette: Float = 50f,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val activeLutId: String? = null,
    val customLuts: List<LutEntry> = emptyList()
)

class CalibrationRepository(private val context: Context) {

    private object Keys {
        val CALIBRATION_JSON = stringPreferencesKey("calibration_profile_json")
        val GLASS_INTENSITY = stringPreferencesKey("glass_intensity")
        val GLASS_TINT = floatPreferencesKey("glass_tint_fraction")
        val GLASS_LAYOUT = stringPreferencesKey("glass_layout_preset")
        val GALLERY_THEME = stringPreferencesKey("gallery_theme_mode")
        val GLASS_ACCENT = longPreferencesKey("glass_accent_argb")
        val ZOOM_X1 = floatPreferencesKey("zoom_x1")
        val ZOOM_Y1 = floatPreferencesKey("zoom_y1")
        val ZOOM_X2 = floatPreferencesKey("zoom_x2")
        val ZOOM_Y2 = floatPreferencesKey("zoom_y2")
        val ZOOM_DURATION_MS = intPreferencesKey("zoom_duration_ms")
        val ZOOM_PRESET = stringPreferencesKey("zoom_preset")
        val VIDEO_RES = stringPreferencesKey("video_res")
        val VIDEO_FPS = intPreferencesKey("video_fps")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val VIDEO_BITRATE = stringPreferencesKey("video_bitrate")
        val LOG_ENABLED = booleanPreferencesKey("log_enabled")
        val STAB_MODE = stringPreferencesKey("stab_mode")
        val VENDOR_EIS = stringPreferencesKey("vendor_eis")
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val HDR_ENABLED = booleanPreferencesKey("hdr_enabled")
        val LIVE_ENABLED = booleanPreferencesKey("live_enabled")
        val LIVE_LENGTH = floatPreferencesKey("live_length")
        val WATERMARK = booleanPreferencesKey("watermark")
        val WATERMARK_TEMPLATE = stringPreferencesKey("watermark_template")
        val FRONT_MIRROR = stringPreferencesKey("front_mirror")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SHOW_HUD = booleanPreferencesKey("show_hud")
        val ISP_ENHANCED = booleanPreferencesKey("isp_enhanced")
        val DEPTH_MODE = stringPreferencesKey("depth_mode")
        val DEPTH_ENGINE = stringPreferencesKey("depth_engine")
        val DEPTH_APERTURE = floatPreferencesKey("depth_aperture")
        val DEPTH_SOFTNESS = intPreferencesKey("depth_softness")
        val BOKEH_STYLE = stringPreferencesKey("bokeh_style")
        val PHOTO_STYLE = stringPreferencesKey("photo_style")
        val STYLE_COLOR_X = floatPreferencesKey("style_color_x")
        val STYLE_TONE_Y = floatPreferencesKey("style_tone_y")
        val STYLE_PALETTE = floatPreferencesKey("style_palette")
        val LANGUAGE = stringPreferencesKey("language")
        val ACTIVE_LUT_ID = stringPreferencesKey("active_lut_id")
        val CUSTOM_LUTS_JSON = stringPreferencesKey("custom_luts_json")
        val OVERRIDE_MAIN = stringPreferencesKey("override_main")
        val OVERRIDE_ULTRA = stringPreferencesKey("override_ultra")
        val OVERRIDE_TELE = stringPreferencesKey("override_tele")
        val OVERRIDE_FRONT = stringPreferencesKey("override_front")
    }

    suspend fun loadCalibrationProfile(): DeviceCalibrationProfile? {
        val prefs = context.cameraDataStore.data.first()
        val json = prefs[Keys.CALIBRATION_JSON] ?: return null
        return runCatching { deserializeProfile(json) }.getOrNull()
    }

    suspend fun saveCalibrationProfile(profile: DeviceCalibrationProfile) {
        val json = serializeProfile(profile)
        context.cameraDataStore.edit { prefs ->
            prefs[Keys.CALIBRATION_JSON] = json
        }
    }

    suspend fun loadManualOverrides(): ManualCameraOverrides {
        val prefs = context.cameraDataStore.data.first()
        return ManualCameraOverrides(
            mainCameraId = prefs[Keys.OVERRIDE_MAIN]?.takeIf { it.isNotBlank() },
            ultrawideCameraId = prefs[Keys.OVERRIDE_ULTRA]?.takeIf { it.isNotBlank() },
            telephotoCameraId = prefs[Keys.OVERRIDE_TELE]?.takeIf { it.isNotBlank() },
            frontCameraId = prefs[Keys.OVERRIDE_FRONT]?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun saveManualOverrides(overrides: ManualCameraOverrides) {
        context.cameraDataStore.edit { prefs ->
            prefs[Keys.OVERRIDE_MAIN] = overrides.mainCameraId.orEmpty()
            prefs[Keys.OVERRIDE_ULTRA] = overrides.ultrawideCameraId.orEmpty()
            prefs[Keys.OVERRIDE_TELE] = overrides.telephotoCameraId.orEmpty()
            prefs[Keys.OVERRIDE_FRONT] = overrides.frontCameraId.orEmpty()
        }
    }

    suspend fun loadSettings(): PersistedCameraSettings {
        val p = context.cameraDataStore.data.first()
        return PersistedCameraSettings(
            glassIntensity = p[Keys.GLASS_INTENSITY]?.let { runCatching { GlassIntensity.valueOf(it) }.getOrNull() }
                ?: GlassIntensity.FULL,
            glassTintFraction = p[Keys.GLASS_TINT] ?: 0.35f,
            glassLayoutPreset = p[Keys.GLASS_LAYOUT]?.let { runCatching { GlassLayoutPreset.valueOf(it) }.getOrNull() }
                ?: GlassLayoutPreset.IOS_27,
            galleryThemeMode = p[Keys.GALLERY_THEME]?.let { runCatching { GalleryThemeMode.valueOf(it) }.getOrNull() }
                ?: GalleryThemeMode.DARK,
            glassAccentArgb = p[Keys.GLASS_ACCENT] ?: 0xFFFACC15L,
            smoothZoomConfig = BezierCurveConfig(
                x1 = p[Keys.ZOOM_X1] ?: 0.42f,
                y1 = p[Keys.ZOOM_Y1] ?: 0.00f,
                x2 = p[Keys.ZOOM_X2] ?: 0.20f,
                y2 = p[Keys.ZOOM_Y2] ?: 1.00f,
                durationMs = p[Keys.ZOOM_DURATION_MS] ?: 600,
                presetName = p[Keys.ZOOM_PRESET] ?: "Smooth"
            ),
            videoResolution = p[Keys.VIDEO_RES]?.let { runCatching { VideoResolution.valueOf(it) }.getOrNull() }
                ?: VideoResolution.FHD_1080P,
            videoFps = p[Keys.VIDEO_FPS] ?: 60,
            videoCodec = p[Keys.VIDEO_CODEC]?.let { runCatching { VideoCodec.valueOf(it) }.getOrNull() }
                ?: VideoCodec.HEVC_10BIT,
            videoBitrate = p[Keys.VIDEO_BITRATE]?.let { runCatching { VideoBitrateTier.valueOf(it) }.getOrNull() }
                ?: VideoBitrateTier.HIGH,
            isLogEnabled = p[Keys.LOG_ENABLED] ?: false,
            stabilizationMode = p[Keys.STAB_MODE]?.let { runCatching { StabilizationMode.valueOf(it) }.getOrNull() }
                ?: StabilizationMode.SUPER,
            vendorEisSessionMode = p[Keys.VENDOR_EIS]?.let { runCatching { VendorEisSessionMode.valueOf(it) }.getOrNull() }
                ?: VendorEisSessionMode.AUTO,
            aspectRatio = p[Keys.ASPECT_RATIO]?.let { runCatching { AspectRatioOption.valueOf(it) }.getOrNull() }
                ?: AspectRatioOption.RATIO_3_4,
            isHdrEnabled = p[Keys.HDR_ENABLED] ?: true,
            isLivePhotoEnabled = p[Keys.LIVE_ENABLED] ?: false,
            livePhotoClipLengthSec = p[Keys.LIVE_LENGTH] ?: 3.0f,
            isWatermarkEnabled = p[Keys.WATERMARK] ?: false,
            watermarkTemplate = p[Keys.WATERMARK_TEMPLATE]?.let { runCatching { WatermarkTemplate.valueOf(it) }.getOrNull() }
                ?: WatermarkTemplate.LEICA,
            frontMirrorMode = p[Keys.FRONT_MIRROR]?.let { runCatching { FrontMirrorMode.valueOf(it) }.getOrNull() }
                ?: FrontMirrorMode.NORMAL,
            showHistogram = p[Keys.SHOW_HISTOGRAM] ?: true,
            showHudTelemetry = p[Keys.SHOW_HUD] ?: true,
            isIspEnhanced = p[Keys.ISP_ENHANCED] ?: true,
            depthMode = p[Keys.DEPTH_MODE]?.let { runCatching { DepthMode.valueOf(it) }.getOrNull() }
                ?: DepthMode.AI,
            depthEngine = p[Keys.DEPTH_ENGINE]?.let { runCatching { DepthEngineType.valueOf(it) }.getOrNull() }
                ?: DepthEngineType.MIDAS,
            depthApertureF = p[Keys.DEPTH_APERTURE] ?: 2.8f,
            depthEdgeSoftness = p[Keys.DEPTH_SOFTNESS] ?: 55,
            bokehBlurStyle = p[Keys.BOKEH_STYLE]?.let { runCatching { BokehBlurStyle.valueOf(it) }.getOrNull() }
                ?: BokehBlurStyle.NORMAL,
            photographicStyle = p[Keys.PHOTO_STYLE]?.let { runCatching { PhotographicStylePreset.valueOf(it) }.getOrNull() }
                ?: PhotographicStylePreset.STANDARD,
            styleColorX = p[Keys.STYLE_COLOR_X] ?: 0f,
            styleToneY = p[Keys.STYLE_TONE_Y] ?: 0f,
            stylePalette = p[Keys.STYLE_PALETTE] ?: 50f,
            language = p[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.ENGLISH,
            activeLutId = p[Keys.ACTIVE_LUT_ID]?.takeIf { it.isNotBlank() },
            customLuts = p[Keys.CUSTOM_LUTS_JSON]?.let { deserializeLuts(it) } ?: emptyList()
        )
    }

    suspend fun saveSettings(settings: PersistedCameraSettings) {
        context.cameraDataStore.edit { p ->
            p[Keys.GLASS_INTENSITY] = settings.glassIntensity.name
            p[Keys.GLASS_TINT] = settings.glassTintFraction
            p[Keys.GLASS_LAYOUT] = settings.glassLayoutPreset.name
            p[Keys.GALLERY_THEME] = settings.galleryThemeMode.name
            p[Keys.GLASS_ACCENT] = settings.glassAccentArgb
            p[Keys.ZOOM_X1] = settings.smoothZoomConfig.x1
            p[Keys.ZOOM_Y1] = settings.smoothZoomConfig.y1
            p[Keys.ZOOM_X2] = settings.smoothZoomConfig.x2
            p[Keys.ZOOM_Y2] = settings.smoothZoomConfig.y2
            p[Keys.ZOOM_DURATION_MS] = settings.smoothZoomConfig.durationMs
            p[Keys.ZOOM_PRESET] = settings.smoothZoomConfig.presetName
            p[Keys.VIDEO_RES] = settings.videoResolution.name
            p[Keys.VIDEO_FPS] = settings.videoFps
            p[Keys.VIDEO_CODEC] = settings.videoCodec.name
            p[Keys.VIDEO_BITRATE] = settings.videoBitrate.name
            p[Keys.LOG_ENABLED] = settings.isLogEnabled
            p[Keys.STAB_MODE] = settings.stabilizationMode.name
            p[Keys.VENDOR_EIS] = settings.vendorEisSessionMode.name
            p[Keys.ASPECT_RATIO] = settings.aspectRatio.name
            p[Keys.HDR_ENABLED] = settings.isHdrEnabled
            p[Keys.LIVE_ENABLED] = settings.isLivePhotoEnabled
            p[Keys.LIVE_LENGTH] = settings.livePhotoClipLengthSec
            p[Keys.WATERMARK] = settings.isWatermarkEnabled
            p[Keys.WATERMARK_TEMPLATE] = settings.watermarkTemplate.name
            p[Keys.FRONT_MIRROR] = settings.frontMirrorMode.name
            p[Keys.SHOW_HISTOGRAM] = settings.showHistogram
            p[Keys.SHOW_HUD] = settings.showHudTelemetry
            p[Keys.ISP_ENHANCED] = settings.isIspEnhanced
            p[Keys.DEPTH_MODE] = settings.depthMode.name
            p[Keys.DEPTH_ENGINE] = settings.depthEngine.name
            p[Keys.DEPTH_APERTURE] = settings.depthApertureF
            p[Keys.DEPTH_SOFTNESS] = settings.depthEdgeSoftness
            p[Keys.BOKEH_STYLE] = settings.bokehBlurStyle.name
            p[Keys.PHOTO_STYLE] = settings.photographicStyle.name
            p[Keys.STYLE_COLOR_X] = settings.styleColorX
            p[Keys.STYLE_TONE_Y] = settings.styleToneY
            p[Keys.STYLE_PALETTE] = settings.stylePalette
            p[Keys.LANGUAGE] = settings.language.name
            p[Keys.ACTIVE_LUT_ID] = settings.activeLutId.orEmpty()
            p[Keys.CUSTOM_LUTS_JSON] = serializeLuts(settings.customLuts)
        }
    }

    fun serializeProfile(profile: DeviceCalibrationProfile): String {
        val root = JSONObject()
        root.put("schemaVersion", profile.schemaVersion)
        root.put("deviceName", profile.deviceName)
        root.put("abi", profile.abi)
        root.put("totalRamGb", profile.totalRamGb)
        root.put("supportsGles3", profile.supportsGles3)
        root.put("calibratedAtMs", profile.calibratedAtMs)

        val ov = JSONObject().apply {
            put("mainCameraId", profile.overrides.mainCameraId ?: "")
            put("ultrawideCameraId", profile.overrides.ultrawideCameraId ?: "")
            put("telephotoCameraId", profile.overrides.telephotoCameraId ?: "")
            put("frontCameraId", profile.overrides.frontCameraId ?: "")
        }
        root.put("overrides", ov)

        val arr = JSONArray()
        for (lens in profile.lenses) {
            val obj = JSONObject()
            obj.put("cameraId", lens.cameraId)
            obj.put("role", lens.role.name)
            obj.put("isFront", lens.isFront)
            obj.put("hardwareLevel", lens.hardwareLevel.name)
            obj.put("focalLengthsMm", JSONArray(lens.focalLengthsMm.map { it.toDouble() }))
            obj.put("zoomBadge", lens.zoomBadge)
            obj.put("supportsRaw", lens.supportsRaw)
            obj.put("supportsManualSensor", lens.supportsManualSensor)
            obj.put("supportsManualPostProcessing", lens.supportsManualPostProcessing)
            obj.put("supportsControlZoomRatio", lens.supportsControlZoomRatio)
            obj.put("minZoom", lens.minZoom.toDouble())
            obj.put("maxZoom", lens.maxZoom.toDouble())
            obj.put("isoMin", lens.isoMin)
            obj.put("isoMax", lens.isoMax)
            obj.put("exposureTimeMinNs", lens.exposureTimeMinNs)
            obj.put("exposureTimeMaxNs", lens.exposureTimeMaxNs)
            obj.put("minFocusDistance", lens.minFocusDistance.toDouble())
            obj.put("supportsOis", lens.supportsOis)
            obj.put("supportsStandardEis", lens.supportsStandardEis)
            obj.put("supportsPreviewEis", lens.supportsPreviewEis)
            obj.put("supportedVideoResolutions", JSONArray(lens.supportedVideoResolutions.map { it.name }))
            obj.put("supportedPhotoSizes", JSONArray(lens.supportedPhotoSizes.map { "${it.width}x${it.height}" }))
            obj.put("supportedFps", JSONArray(lens.supportedFps))
            obj.put("supportedVendorEisModes", JSONArray(lens.supportedVendorEisModes.map { it.name }))
            val hsArr = JSONArray()
            for (hs in lens.highSpeedConfigs) {
                hsArr.put(JSONObject().apply {
                    put("width", hs.width)
                    put("height", hs.height)
                    put("minFps", hs.minFps)
                    put("maxFps", hs.maxFps)
                })
            }
            obj.put("highSpeedConfigs", hsArr)
            arr.put(obj)
        }
        root.put("lenses", arr)
        return root.toString()
    }

    fun deserializeProfile(json: String): DeviceCalibrationProfile {
        val root = JSONObject(json)
        val ovObj = root.optJSONObject("overrides")
        val overrides = ManualCameraOverrides(
            mainCameraId = ovObj?.optString("mainCameraId")?.takeIf { it.isNotBlank() },
            ultrawideCameraId = ovObj?.optString("ultrawideCameraId")?.takeIf { it.isNotBlank() },
            telephotoCameraId = ovObj?.optString("telephotoCameraId")?.takeIf { it.isNotBlank() },
            frontCameraId = ovObj?.optString("frontCameraId")?.takeIf { it.isNotBlank() }
        )

        val lensesArr = root.optJSONArray("lenses") ?: JSONArray()
        val lenses = mutableListOf<CameraLensProfile>()
        for (i in 0 until lensesArr.length()) {
            val o = lensesArr.getJSONObject(i)
            val focals = mutableListOf<Float>()
            val fArr = o.optJSONArray("focalLengthsMm") ?: JSONArray()
            for (j in 0 until fArr.length()) focals.add(fArr.getDouble(j).toFloat())

            val resList = mutableListOf<VideoResolution>()
            val rArr = o.optJSONArray("supportedVideoResolutions") ?: JSONArray()
            for (j in 0 until rArr.length()) {
                runCatching { VideoResolution.valueOf(rArr.getString(j)) }.getOrNull()?.let { resList.add(it) }
            }

            val photoSizes = mutableListOf<Size>()
            val pArr = o.optJSONArray("supportedPhotoSizes") ?: JSONArray()
            for (j in 0 until pArr.length()) {
                val parts = pArr.getString(j).split("x")
                if (parts.size == 2) {
                    val w = parts[0].toIntOrNull()
                    val h = parts[1].toIntOrNull()
                    if (w != null && h != null) photoSizes.add(Size(w, h))
                }
            }

            val fpsList = mutableListOf<Int>()
            val fpsArr = o.optJSONArray("supportedFps") ?: JSONArray()
            for (j in 0 until fpsArr.length()) fpsList.add(fpsArr.getInt(j))

            val eisModes = mutableListOf<VendorEisSessionMode>()
            val eisArr = o.optJSONArray("supportedVendorEisModes") ?: JSONArray()
            for (j in 0 until eisArr.length()) {
                runCatching { VendorEisSessionMode.valueOf(eisArr.getString(j)) }.getOrNull()?.let { eisModes.add(it) }
            }

            val hsList = mutableListOf<HighSpeedFpsRange>()
            val hsArr = o.optJSONArray("highSpeedConfigs") ?: JSONArray()
            for (j in 0 until hsArr.length()) {
                val h = hsArr.getJSONObject(j)
                hsList.add(
                    HighSpeedFpsRange(
                        width = h.getInt("width"),
                        height = h.getInt("height"),
                        minFps = h.getInt("minFps"),
                        maxFps = h.getInt("maxFps")
                    )
                )
            }

            lenses.add(
                CameraLensProfile(
                    cameraId = o.getString("cameraId"),
                    role = CameraRole.valueOf(o.getString("role")),
                    isFront = o.getBoolean("isFront"),
                    hardwareLevel = HardwareSupportLevel.valueOf(o.getString("hardwareLevel")),
                    focalLengthsMm = focals,
                    zoomBadge = o.optString("zoomBadge", "1x"),
                    supportsRaw = o.getBoolean("supportsRaw"),
                    supportsManualSensor = o.getBoolean("supportsManualSensor"),
                    supportsManualPostProcessing = o.getBoolean("supportsManualPostProcessing"),
                    supportsControlZoomRatio = o.getBoolean("supportsControlZoomRatio"),
                    minZoom = o.getDouble("minZoom").toFloat(),
                    maxZoom = o.getDouble("maxZoom").toFloat(),
                    isoMin = o.getInt("isoMin"),
                    isoMax = o.getInt("isoMax"),
                    exposureTimeMinNs = o.getLong("exposureTimeMinNs"),
                    exposureTimeMaxNs = o.getLong("exposureTimeMaxNs"),
                    minFocusDistance = o.getDouble("minFocusDistance").toFloat(),
                    supportsOis = o.getBoolean("supportsOis"),
                    supportsStandardEis = o.getBoolean("supportsStandardEis"),
                    supportsPreviewEis = o.optBoolean("supportsPreviewEis", false),
                    supportedVideoResolutions = resList.ifEmpty { listOf(VideoResolution.FHD_1080P) },
                    supportedPhotoSizes = photoSizes.ifEmpty { listOf(Size(1920, 1080)) },
                    supportedFps = fpsList.ifEmpty { listOf(30) },
                    highSpeedConfigs = hsList,
                    supportedVendorEisModes = eisModes.ifEmpty { listOf(VendorEisSessionMode.AUTO) }
                )
            )
        }

        return DeviceCalibrationProfile(
            schemaVersion = root.optInt("schemaVersion", 1),
            deviceName = root.optString("deviceName", ""),
            abi = root.optString("abi", "arm64-v8a"),
            totalRamGb = root.optInt("totalRamGb", 8),
            supportsGles3 = root.optBoolean("supportsGles3", true),
            calibratedAtMs = root.optLong("calibratedAtMs", 0L),
            lenses = lenses,
            overrides = overrides
        )
    }

    private fun serializeLuts(luts: List<LutEntry>): String {
        val arr = JSONArray()
        for (l in luts.filter { !it.isBuiltIn }) {
            arr.put(JSONObject().apply {
                put("id", l.id)
                put("name", l.name)
                put("size", l.size)
                put("uriString", l.uriString ?: "")
            })
        }
        return arr.toString()
    }

    private fun deserializeLuts(json: String): List<LutEntry> {
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                LutEntry(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    size = o.optInt("size", 33),
                    isBuiltIn = false,
                    uriString = o.optString("uriString").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(emptyList())
    }
}
