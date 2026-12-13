package com.example.camera.model

import android.util.Size
import androidx.compose.runtime.Immutable

enum class CameraMode(val label: String) {
    TIMELAPSE("TIME-LAPSE"),
    SLOW_MO("SLO-MO"),
    CINEMATIC("CINEMATIC"),
    VIDEO("VIDEO"),
    PHOTO("PHOTO"),
    PORTRAIT("PORTRAIT"),
    NIGHT("NIGHT"),
    PRO("PRO")
}

enum class GlassIntensity(val label: String, val blurRadiusDp: Float, val refractionStrength: Float) {
    OFF("Off", 0f, 0f),
    SUBTLE("Blur", 14f, 0.35f),
    FULL("Liquid Glass", 24f, 1.0f)
}

enum class GlassLayoutPreset(val label: String) {
    IOS_26("iOS 26"),
    IOS_27("iOS 27")
}

enum class GalleryThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light")
}

enum class CameraRole(val label: String) {
    MAIN("Main"),
    ULTRAWIDE("Ultrawide"),
    TELEPHOTO("Telephoto"),
    FRONT("Front"),
    AUXILIARY("Aux")
}

enum class HardwareSupportLevel(val label: String) {
    LEGACY("LEGACY"),
    LIMITED("LIMITED"),
    FULL("FULL"),
    LEVEL_3("LEVEL_3"),
    EXTERNAL("EXTERNAL")
}

enum class VideoResolution(val label: String, val shortLabel: String, val width: Int, val height: Int) {
    HD_720P("720p", "720P", 1280, 720),
    FHD_1080P("1080p", "1080P", 1920, 1080),
    QHD_2K("2K", "2K", 2560, 1440),
    UHD_4K("4K", "4K", 3840, 2160),
    UHD_8K("8K", "8K", 7680, 4320)
}

enum class VideoCodec(val label: String, val mimeType: String, val is10BitCapable: Boolean) {
    H264("H.264", "video/avc", false),
    HEVC_8BIT("HEVC 8-bit", "video/hevc", false),
    HEVC_10BIT("HEVC 10-bit", "video/hevc", true)
}

enum class VideoBitrateTier(val label: String, val mbps: Int) {
    STANDARD("50 Mbps", 50),
    HIGH("100 Mbps", 100),
    CINEMA("150 Mbps", 150),
    MASTER("200 Mbps", 200)
}

enum class AspectRatioOption(val label: String, val ratio: Float) {
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_1_1("1:1", 1f),
    FULL("FULL", 9f / 20f)
}

enum class FlashMode(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

enum class FlashBlinkMode(val label: String, val count: Int) {
    ONCE("1× Blink", 1),
    TWICE("2× Blink", 2)
}

enum class FlashTone(val label: String) {
    WHITE("White"),
    WARM("Warm")
}

enum class TimerOption(val label: String, val seconds: Int) {
    OFF("Off", 0),
    SEC_3("3s", 3),
    SEC_5("5s", 5),
    SEC_10("10s", 10)
}

enum class StabilizationMode(val label: String) {
    STANDARD("Standard"),
    SUPER("Super"),
    ULTRA("Ultra"),
    HORIZON_LOCK("Horizon Lock"),
    OFF("Off")
}

enum class VendorEisSessionMode(val label: String, val sessionId: Int?) {
    AUTO("Auto", null),
    STD_0X0("Std (0x0)", 0x0),
    TRAN_0X8354("0x8354 (Tran)", 0x8354),
    VENDOR_0X8004("0x8004", 0x8004),
    VENDOR_0X8021("0x8021", 0x8021)
}

enum class DepthMode(val label: String) {
    OFF("Off"),
    LITE("Lite"),
    AI("AI")
}

enum class DepthEngineType(val label: String, val modelDisplayName: String) {
    MIDAS("MiDaS", "MiDaS v2.1 Small"),
    DEPTH_ANYTHING_V2("Depth Anything V2", "Depth Anything V2 Small")
}

enum class BokehBlurStyle(val label: String, val shaderIndex: Int) {
    NORMAL("Normal", 0),
    SWIRLY("Swirly", 1),
    ANAMORPHIC("Anamorphic", 2),
    POLYGON("Polygon", 3),
    CATS_EYE("Cat's Eye", 4)
}

enum class GuideOverlay(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3×3"),
    GRID_4X4("4×4"),
    HORIZON_LEVEL("Horizon"),
    CROSSHAIR("Crosshair"),
    ALL("All")
}

enum class PhotographicStylePreset(
    val label: String,
    val defaultColorX: Float,
    val defaultToneY: Float,
    val defaultPalette: Float,
    val contrast: Float,
    val skinProtect: Float
) {
    STANDARD("STANDARD", 0f, 0f, 50f, 0f, 0.85f),
    COOL_ROSE("COOL ROSE", -24f, 18f, 62f, 0.06f, 0.90f),
    ROSE_GOLD("ROSE GOLD", 28f, 12f, 65f, 0.08f, 0.92f),
    NATURAL("NATURAL", 6f, 10f, 45f, 0.02f, 0.94f),
    DRAMATIC("DRAMATIC", -8f, -34f, 70f, 0.28f, 0.88f),
    ETHEREAL("ETHEREAL", -14f, 36f, 58f, -0.05f, 0.90f),
    STARK_BW("STARK B&W", -100f, -20f, 80f, 0.34f, 0.70f)
}

enum class CreativeFilter(val label: String, val shaderIndex: Int) {
    NONE("Original", 0),
    MONO("Mono", 1),
    NOIR("Noir", 2),
    VIVID_WARM("Vivid Warm", 3),
    KODAK_2383("Kodak 2383", 4),
    TEAL_ORANGE("Teal & Orange", 5),
    SILVER("Silver", 6),
    FADE("Fade", 7)
}

enum class PeakingColor(val label: String) {
    OFF("Off"),
    GREEN("Green"),
    RED("Red")
}

enum class FrontMirrorMode(val label: String) {
    NORMAL("Normal"),
    MIRROR("Mirror")
}

enum class AppLanguage(val label: String, val code: String) {
    ENGLISH("EN", "en"),
    INDONESIAN("ID", "id")
}

enum class WatermarkTemplate(val label: String) {
    LEICA("Leica"),
    FILM_35MM("Film Frame 35mm"),
    DATE_LOCATION("Date & Location"),
    LIQUID_GLASS("Liquid Glass Frame")
}

enum class TopHudShortcut(val label: String) {
    NIGHT("Night"),
    FLASH("Flash"),
    LIVE("Live"),
    HDR("HDR"),
    LUT("LUT")
}

enum class TimeLapseSpeed(val label: String, val multiplier: Int, val intervalSec: Float) {
    X2("2x", 2, 1.0f),
    X5("5x", 5, 2.0f),
    X10("10x", 10, 4.0f),
    X15("15x", 15, 6.0f),
    X30("30x", 30, 12.0f),
    X60("60x", 60, 24.0f)
}

@Immutable
data class BezierCurveConfig(
    val x1: Float = 0.42f,
    val y1: Float = 0.00f,
    val x2: Float = 0.20f,
    val y2: Float = 1.00f,
    val durationMs: Int = 600,
    val presetName: String = "Smooth"
)

@Immutable
data class LutEntry(
    val id: String,
    val name: String,
    val size: Int,
    val isBuiltIn: Boolean = false,
    val uriString: String? = null
)

@Immutable
data class HighSpeedFpsRange(
    val width: Int,
    val height: Int,
    val minFps: Int,
    val maxFps: Int
)

@Immutable
data class CameraLensProfile(
    val cameraId: String,
    val role: CameraRole,
    val isFront: Boolean,
    val hardwareLevel: HardwareSupportLevel,
    val focalLengthsMm: List<Float>,
    val zoomBadge: String,
    val supportsRaw: Boolean,
    val supportsManualSensor: Boolean,
    val supportsManualPostProcessing: Boolean,
    val supportsControlZoomRatio: Boolean,
    val minZoom: Float,
    val maxZoom: Float,
    val isoMin: Int,
    val isoMax: Int,
    val exposureTimeMinNs: Long,
    val exposureTimeMaxNs: Long,
    val minFocusDistance: Float,
    val supportsOis: Boolean,
    val supportsStandardEis: Boolean,
    val supportsPreviewEis: Boolean = false,
    val supportedVideoResolutions: List<VideoResolution>,
    val supportedPhotoSizes: List<Size>,
    val supportedFps: List<Int>,
    val highSpeedConfigs: List<HighSpeedFpsRange>,
    val supportedVendorEisModes: List<VendorEisSessionMode>
)

@Immutable
data class ManualCameraOverrides(
    val mainCameraId: String? = null,
    val ultrawideCameraId: String? = null,
    val telephotoCameraId: String? = null,
    val frontCameraId: String? = null
)

@Immutable
data class DeviceCalibrationProfile(
    val schemaVersion: Int = 1,
    val deviceName: String = "",
    val abi: String = "arm64-v8a",
    val totalRamGb: Int = 8,
    val supportsGles3: Boolean = true,
    val calibratedAtMs: Long = 0L,
    val lenses: List<CameraLensProfile> = emptyList(),
    val overrides: ManualCameraOverrides = ManualCameraOverrides()
)

@Immutable
data class HudTelemetry(
    val iso: Int = 100,
    val shutterSpeedText: String = "1/125",
    val exposureNs: Long = 8_000_000L,
    val ev: Float = 0.0f,
    val kelvin: Int = 5200,
    val focusDistanceLabel: String = "AF",
    val currentFps: Float = 30f,
    val pitchDegrees: Float = 0f,
    val rollDegrees: Float = 0f,
    val thermalStatus: String = "Nominal",
    val storageFreeGb: Float = 42.0f,
    val activeCameraId: String = "0",
    val activeEisSessionLabel: String = "Auto"
)

@Immutable
data class ExifSummary(
    val cameraModel: String = "",
    val lensLabel: String = "1x",
    val focalLengthMm: Float = 4.7f,
    val apertureLabel: String = "f/1.8",
    val iso: Int = 100,
    val shutterText: String = "1/125",
    val evCompensation: Float = 0.0f,
    val whiteBalanceK: Int = 5200,
    val colorSpace: String = "sRGB",
    val dimensions: String = ""
)

@Immutable
data class CapturedMediaItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val isVideo: Boolean,
    val isRawDng: Boolean = false,
    val isLivePhoto: Boolean = false,
    val liveClipFrameCount: Int = 0,
    val liveClipDurationSec: Float = 0f,
    val timestampMs: Long,
    val resolutionLabel: String,
    val exifSummary: ExifSummary = ExifSummary()
)

enum class ActiveOverlayPanel {
    NONE,
    QUICK_MENU,
    FLASH,
    LIVE,
    ASPECT,
    HDR,
    EXPOSURE,
    GUIDES,
    STYLE,
    FILTER,
    GLASS,
    TOOLS,
    STABILIZATION,
    FORMAT,
    CINEMATIC,
    WATERMARK,
    CALIBRATION_REPORT,
    ABOUT,
    GALLERY
}
