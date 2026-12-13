package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Size
import androidx.test.core.app.ApplicationProvider
import com.example.camera.calibration.CalibrationRepository
import com.example.camera.calibration.HardwareCalibrationManager
import com.example.camera.color.ColorSciencePresets
import com.example.camera.color.LutParser
import com.example.camera.engine.CubicBezierInterpolator
import com.example.camera.engine.DepthEstimator
import com.example.camera.model.BezierCurveConfig
import com.example.camera.model.CameraLensProfile
import com.example.camera.model.CameraRole
import com.example.camera.model.DepthEngineType
import com.example.camera.model.DepthMode
import com.example.camera.model.DeviceCalibrationProfile
import com.example.camera.model.HardwareSupportLevel
import com.example.camera.model.HighSpeedFpsRange
import com.example.camera.model.ManualCameraOverrides
import com.example.camera.model.PhotographicStylePreset
import com.example.camera.model.VendorEisSessionMode
import com.example.camera.model.VideoResolution
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.example.camera.gl.CameraGlShaders
import com.example.camera.model.GlassIntensity
import com.example.camera.ui.components.GlassRenderMode
import com.example.camera.ui.components.createPreviewBackdropShader
import com.example.camera.ui.components.resolveLiquidGlassTintColor
import com.example.camera.ui.components.toRenderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CameraEngineAndCalibrationTest {

    @Test
    fun `cubic bezier interpolator handles all presets and endpoints`() {
        for (preset in CubicBezierInterpolator.presets) {
            assertEquals(0f, CubicBezierInterpolator.evaluate(0f, preset), 1e-4f)
            assertEquals(1f, CubicBezierInterpolator.evaluate(1f, preset), 1e-4f)
            val mid = CubicBezierInterpolator.evaluate(0.5f, preset)
            assertTrue("Midpoint should be in (0,1) for ${preset.presetName}", mid in 0.05f..0.95f)
        }
        val zoomed = CubicBezierInterpolator.interpolateZoom(1.0f, 2.0f, 1.0f, BezierCurveConfig())
        assertEquals(2.0f, zoomed, 1e-4f)
    }

    @Test
    fun `lut parser parses valid cube and hald bitmap`() {
        val cubeText = buildString {
            appendLine("TITLE \"Test 2x2x2\"")
            appendLine("LUT_3D_SIZE 2")
            appendLine("0.0 0.0 0.0")
            appendLine("1.0 0.0 0.0")
            appendLine("0.0 1.0 0.0")
            appendLine("1.0 1.0 0.0")
            appendLine("0.0 0.0 1.0")
            appendLine("1.0 0.0 1.0")
            appendLine("0.0 1.0 1.0")
            appendLine("1.0 1.0 1.0")
        }
        val parsed = LutParser.parseCubeStream(
            ByteArrayInputStream(cubeText.toByteArray()),
            id = "test_cube",
            fallbackName = "test.cube"
        )
        assertEquals(2, parsed.size)
        assertEquals("Test 2x2x2", parsed.name)
        assertEquals(2 * 2 * 2 * 4, parsed.rgbaBytes.capacity())

        val haldBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        haldBmp.eraseColor(Color.rgb(128, 64, 200))
        val parsedHald = LutParser.parseHaldBitmap(haldBmp, id = "hald_test", name = "Hald")
        assertEquals(4, parsedHald.size)
        haldBmp.recycle()

        val appleLogLut = LutParser.loadBuiltInLut("builtin_apple_log_restore")
        assertEquals(17, appleLogLut.size)
    }

    @Test
    fun `hardware calibration distinguishes 0,5 vs 0,6 ultrawide ratios and roundtrips`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = HardwareCalibrationManager(context)
        val repo = CalibrationRepository(context)

        // 0.5x Ultra-Wide (ratio 1.9 / 4.7 = 0.404 <= 0.54 -> "0,5")
        val mock05 = listOf(
            createMockLens("0", isFront = false, focalMm = 4.7f, minZoom = 1.0f),
            createMockLens("1", isFront = true, focalMm = 2.8f, minZoom = 1.0f),
            createMockLens("2", isFront = false, focalMm = 1.9f, minZoom = 0.5f),
            createMockLens("3", isFront = false, focalMm = 14.2f, minZoom = 1.0f)
        )
        val assigned05 = manager.assignRolesAndBadges(mock05)
        assertEquals(CameraRole.MAIN, assigned05.first { it.cameraId == "0" }.role)
        assertEquals(CameraRole.FRONT, assigned05.first { it.cameraId == "1" }.role)
        assertEquals(CameraRole.ULTRAWIDE, assigned05.first { it.cameraId == "2" }.role)
        assertEquals("0,5", assigned05.first { it.cameraId == "2" }.zoomBadge)
        assertEquals(CameraRole.TELEPHOTO, assigned05.first { it.cameraId == "3" }.role)
        assertEquals("3", assigned05.first { it.cameraId == "3" }.zoomBadge)

        // 0.6x Ultra-Wide (ratio 2.8 / 4.7 = 0.596 in 0.55..0.67 -> "0,6")
        val mock06 = listOf(
            createMockLens("0", isFront = false, focalMm = 4.7f, minZoom = 1.0f),
            createMockLens("2", isFront = false, focalMm = 2.8f, minZoom = 0.6f),
            createMockLens("4", isFront = false, focalMm = 23.5f, minZoom = 1.0f)
        )
        val assigned06 = manager.assignRolesAndBadges(mock06)
        assertEquals("0,6", assigned06.first { it.cameraId == "2" }.zoomBadge)
        assertEquals("5", assigned06.first { it.cameraId == "4" }.zoomBadge)

        val profile = DeviceCalibrationProfile(
            deviceName = "Test Device",
            abi = "arm64-v8a",
            totalRamGb = 12,
            supportsGles3 = true,
            calibratedAtMs = 123456L,
            lenses = assigned05,
            overrides = ManualCameraOverrides(mainCameraId = "0")
        )
        val json = repo.serializeProfile(profile)
        val restored = repo.deserializeProfile(json)
        assertEquals(profile.deviceName, restored.deviceName)
        assertEquals(4, restored.lenses.size)
        assertEquals("0,5", restored.lenses.first { it.cameraId == "2" }.zoomBadge)
        assertEquals(VideoResolution.UHD_8K, restored.lenses.first().supportedVideoResolutions.last())

        val liveCalibrated = manager.calibrateDevice()
        assertNotNull(liveCalibrated)
    }

    @Test
    fun `color science presets map 2d color-tone matrix and denoise strength`() {
        val uniforms = ColorSciencePresets.buildUniforms(
            isLogEnabled = false,
            hasActiveLut = false,
            style = PhotographicStylePreset.ROSE_GOLD,
            styleColorX = 45f,
            styleToneY = 30f,
            stylePalette = 80f,
            filterIndex = 0,
            denoiseStrength = 0.52f
        )
        assertTrue(uniforms.styleWarmth > 0f)
        assertTrue(uniforms.styleTone > 0f)
        assertEquals(0.52f, uniforms.denoiseStrength, 1e-4f)

        val bwUniforms = ColorSciencePresets.buildUniforms(
            isLogEnabled = false,
            hasActiveLut = false,
            style = PhotographicStylePreset.STARK_BW,
            styleColorX = -100f,
            styleToneY = -20f,
            stylePalette = 80f,
            filterIndex = 0,
            denoiseStrength = 0.25f
        )
        assertTrue(bwUniforms.styleVibrance < -0.5f)
        assertEquals(2, bwUniforms.filterIndex)
    }

    @Test
    fun `depth estimator computes valid 64x64 depth buffer across modes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val estimator = DepthEstimator(context)
        val luma = ByteArray(32 * 18) { (it % 255).toByte() }

        val aiBuf = estimator.estimateDepthMap(
            lumaSample = luma,
            sampleWidth = 32,
            sampleHeight = 18,
            focusX = 0.5f,
            focusY = 0.5f,
            mode = DepthMode.AI,
            engineType = DepthEngineType.DEPTH_ANYTHING_V2
        )
        assertEquals(64 * 64, aiBuf.remaining())

        val liteBuf = estimator.estimateDepthMap(
            lumaSample = null,
            sampleWidth = 0,
            sampleHeight = 0,
            focusX = 0.25f,
            focusY = 0.75f,
            mode = DepthMode.LITE,
            engineType = DepthEngineType.MIDAS
        )
        assertEquals(64 * 64, liteBuf.remaining())
        estimator.release()
    }

    @Test
    fun `liquid glass shader parameters backdrop scaling and fallback shader verify cleanly`() {
        assertEquals(GlassRenderMode.LIQUID_GLASS, GlassIntensity.FULL.toRenderMode())
        assertEquals(GlassRenderMode.BLUR_ONLY, GlassIntensity.SUBTLE.toRenderMode())
        assertEquals(GlassRenderMode.SOLID_OFF, GlassIntensity.OFF.toRenderMode())

        val clearTint = resolveLiquidGlassTintColor(tintFraction = 0f, isSelected = false)
        val denseTint = resolveLiquidGlassTintColor(tintFraction = 1f, isSelected = false)
        assertTrue("Dense tint alpha (${denseTint.alpha}) must exceed clear (${clearTint.alpha})", denseTint.alpha > clearTint.alpha)

        val bmp = Bitmap.createBitmap(144, 256, Bitmap.Config.ARGB_8888)
        val shader = createPreviewBackdropShader(
            bitmap = bmp,
            previewBoundsInRoot = Rect(0f, 120f, 1080f, 1560f),
            screenSizePx = IntSize(1080, 2400)
        )
        assertNotNull(shader)
        bmp.recycle()

        val es3Frag = CameraGlShaders.LIQUID_GLASS_ES3_FRAGMENT_SHADER
        assertTrue(es3Frag.contains("sdRoundedBox"))
        assertTrue(es3Frag.contains("uRefraction"))
        assertTrue(es3Frag.contains("uDispersion"))
        assertTrue(es3Frag.contains("uFrost"))
        assertTrue(es3Frag.contains("uTintColor"))
    }

    private fun createMockLens(
        id: String,
        isFront: Boolean,
        focalMm: Float,
        minZoom: Float
    ): CameraLensProfile = CameraLensProfile(
        cameraId = id,
        role = CameraRole.AUXILIARY,
        isFront = isFront,
        hardwareLevel = HardwareSupportLevel.LEVEL_3,
        focalLengthsMm = listOf(focalMm),
        zoomBadge = "1x",
        supportsRaw = !isFront,
        supportsManualSensor = true,
        supportsManualPostProcessing = true,
        supportsControlZoomRatio = true,
        minZoom = minZoom,
        maxZoom = 10.0f,
        isoMin = 50,
        isoMax = 6400,
        exposureTimeMinNs = 125_000L,
        exposureTimeMaxNs = 30_000_000_000L,
        minFocusDistance = 10.0f,
        supportsOis = !isFront,
        supportsStandardEis = true,
        supportsPreviewEis = true,
        supportedVideoResolutions = VideoResolution.entries,
        supportedPhotoSizes = listOf(Size(4000, 3000)),
        supportedFps = listOf(24, 30, 60, 120, 240),
        highSpeedConfigs = listOf(HighSpeedFpsRange(1920, 1080, 120, 120)),
        supportedVendorEisModes = VendorEisSessionMode.entries
    )
}
