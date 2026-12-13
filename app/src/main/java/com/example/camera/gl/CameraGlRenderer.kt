package com.example.camera.gl

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.example.camera.color.ColorShaderUniforms
import com.example.camera.color.ParsedLut3D
import com.example.camera.engine.DepthEstimator
import com.example.camera.model.BokehBlurStyle
import com.example.camera.model.DepthEngineType
import com.example.camera.model.DepthMode
import com.example.camera.model.PeakingColor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

data class HistogramData(
    val lumaBins: List<Float>,
    val redBins: List<Float>,
    val greenBins: List<Float>,
    val blueBins: List<Float>
)

/**
 * Dual-output OpenGL ES 3.0 renderer:
 * Camera2 SurfaceTexture -> GLSL Color/Denoise/Depth/Bokeh/LUT Pipeline ->
 *   1) Viewfinder Preview Surface (with Focus Peaking / Zebra overlays)
 *   2) MediaCodec Encoder Surface (clean WYSIWYG graded output without overlays)
 *   3) 64-bin Luma/RGB Histogram + Live Photo ring sampler + Instant Resume snapshot
 */
class CameraGlRenderer(
    private val depthEstimator: DepthEstimator,
    private val onHistogramUpdated: (HistogramData) -> Unit,
    private val onDepthTimeUpdated: (Int) -> Unit,
    private val onLiveRingSample: (ByteArray) -> Unit = {},
    private val onBackdropBitmapUpdated: (Bitmap) -> Unit = {}
) : SurfaceTexture.OnFrameAvailableListener {

    companion object {
        private const val TAG = "CameraGlRenderer"
        private const val EGL_RECORDABLE_ANDROID = 0x3142

        private val FULL_QUAD = floatArrayOf(
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )
    }

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var eglConfig: EGLConfig? = null
    private var previewEglSurface: EGLSurface? = null
    private var encoderEglSurface: EGLSurface? = null
    private var pbufferSurface: EGLSurface? = null
    private var isEs3Context = true

    private var programId = 0
    private var oesTextureId = 0
    private var lutTextureId = 0
    private var depthTextureId = 0
    private var vboId = 0
    private var quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(FULL_QUAD.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply { put(FULL_QUAD); position(0) }

    var cameraSurfaceTexture: SurfaceTexture? = null
        private set
    var cameraInputSurface: Surface? = null
        private set

    private var previewWidth = 1080
    private var previewHeight = 1920
    private var encoderWidth = 1920
    private var encoderHeight = 1080

    private val texMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val mvpMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    private val isReleased = AtomicBoolean(false)
    private var frameCounter = 0L
    private var startTimeNs = System.nanoTime()

    @Volatile
    var shaderUniforms = ColorShaderUniforms(
        logEnabled = false,
        lutEnabled = false,
        styleTone = 0f,
        styleWarmth = 0f,
        styleVibrance = 0f,
        styleContrast = 0f,
        skinProtect = 0.85f,
        filterIndex = 0,
        denoiseStrength = 0f
    )

    @Volatile
    var depthMode: DepthMode = DepthMode.OFF

    @Volatile
    var depthEngine: DepthEngineType = DepthEngineType.MIDAS

    @Volatile
    var apertureStrength: Float = 0.5f

    @Volatile
    var edgeSoftness: Float = 0.55f

    @Volatile
    var blurStyle: BokehBlurStyle = BokehBlurStyle.NORMAL

    @Volatile
    var focusPointX: Float = 0.5f

    @Volatile
    var focusPointY: Float = 0.5f

    @Volatile
    var peakingColor: PeakingColor = PeakingColor.OFF

    @Volatile
    var zebraEnabled: Boolean = false

    @Volatile
    var zebraThreshold: Float = 0.94f

    @Volatile
    var isFrontMirroredPreview: Boolean = false

    @Volatile
    var isLiveRingSamplingEnabled: Boolean = false

    @Volatile
    var isBackdropCaptureEnabled: Boolean = true

    @Volatile
    var lastResumeSnapshotBitmap: Bitmap? = null
        private set

    private var pendingLut: ParsedLut3D? = null
    private var hasUploadedLut = false

    // Offscreen downscaled FBO for real-time 60 FPS AGSL/GLSL Liquid Glass backdrop refraction
    private var backdropFboId = 0
    private var backdropTexId = 0
    private var backdropWidth = 0
    private var backdropHeight = 0
    private var backdropReadBuffer: ByteBuffer? = null
    private val backdropBitmaps = arrayOfNulls<Bitmap>(2)
    private var backdropSlot = 0
    private var lastBackdropCaptureNs = 0L

    // Histogram / Depth sample buffer (64x36 RGBA)
    private val sampleW = 64
    private val sampleH = 36
    private val samplePixels = ByteBuffer.allocateDirect(sampleW * sampleH * 4).order(ByteOrder.nativeOrder())

    fun start(onReady: (SurfaceTexture) -> Unit) {
        val existingSt = cameraSurfaceTexture
        if (glThread != null && existingSt != null) {
            glHandler?.post { onReady(existingSt) }
            return
        }
        if (glThread != null) return
        val thread = HandlerThread("CameraGlThread").apply { start() }
        glThread = thread
        val handler = Handler(thread.looper)
        glHandler = handler
        handler.post {
            if (initEgl()) {
                initGlObjects()
                val st = SurfaceTexture(oesTextureId).apply {
                    setDefaultBufferSize(1920, 1080)
                    setOnFrameAvailableListener(this@CameraGlRenderer, handler)
                }
                cameraSurfaceTexture = st
                cameraInputSurface = Surface(st)
                onReady(st)
            }
        }
    }

    fun setCameraBufferSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        glHandler?.post {
            if (!isReleased.get()) {
                cameraSurfaceTexture?.setDefaultBufferSize(width, height)
            }
        }
    }

    fun setPreviewSurface(surface: Surface?, width: Int, height: Int) {
        glHandler?.post {
            if (isReleased.get()) return@post
            val dpy = eglDisplay
            val pSurf = previewEglSurface
            if (dpy != null && pSurf != null && pSurf != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(dpy, pbufferSurface, pbufferSurface, eglContext)
                EGL14.eglDestroySurface(dpy, pSurf)
                previewEglSurface = null
            }
            if (surface != null && surface.isValid && dpy != null && eglConfig != null) {
                previewWidth = width.coerceAtLeast(1)
                previewHeight = height.coerceAtLeast(1)
                val attrs = intArrayOf(EGL14.EGL_NONE)
                val created = EGL14.eglCreateWindowSurface(dpy, eglConfig, surface, attrs, 0)
                val validSurf = if (created != null && created != EGL14.EGL_NO_SURFACE) created else null
                previewEglSurface = validSurf
                val ctx = eglContext
                if (validSurf != null && ctx != null && EGL14.eglMakeCurrent(dpy, validSurf, validSurf, ctx)) {
                    GLES30.glViewport(0, 0, previewWidth, previewHeight)
                    GLES30.glClearColor(0f, 0f, 0f, 1f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    EGL14.eglSwapBuffers(dpy, validSurf)
                }
            }
        }
    }

    fun setEncoderSurface(surface: Surface?, width: Int, height: Int) {
        glHandler?.post {
            if (isReleased.get()) return@post
            val dpy = eglDisplay
            val eSurf = encoderEglSurface
            if (dpy != null && eSurf != null && eSurf != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(dpy, pbufferSurface, pbufferSurface, eglContext)
                EGL14.eglDestroySurface(dpy, eSurf)
                encoderEglSurface = null
            }
            if (surface != null && surface.isValid && dpy != null && eglConfig != null) {
                encoderWidth = width.coerceAtLeast(1)
                encoderHeight = height.coerceAtLeast(1)
                val attrs = intArrayOf(EGL14.EGL_NONE)
                val created = EGL14.eglCreateWindowSurface(dpy, eglConfig, surface, attrs, 0)
                encoderEglSurface = if (created != null && created != EGL14.EGL_NO_SURFACE) created else null
            }
        }
    }

    fun updateLut(lut: ParsedLut3D?) {
        glHandler?.post {
            pendingLut = lut
            if (lut == null) {
                hasUploadedLut = false
            }
        }
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
        if (isReleased.get() || surfaceTexture == null) return
        val dpy = eglDisplay ?: return
        val ctx = eglContext ?: return
        try {
            val pb = pbufferSurface
            if (pb != null && pb != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(dpy, pb, pb, ctx)
            }
            surfaceTexture.updateTexImage()
            surfaceTexture.getTransformMatrix(texMatrix)
        } catch (e: Exception) {
            Log.w(TAG, "updateTexImage failed: ${e.message}")
            return
        }

        pendingLut?.let { lut ->
            uploadLut3D(lut)
            pendingLut = null
        }

        frameCounter++
        val timestampNs = surfaceTexture.timestamp

        val pSurf = previewEglSurface
        if (pSurf != null && pSurf != EGL14.EGL_NO_SURFACE) {
            if (EGL14.eglMakeCurrent(dpy, pSurf, pSurf, ctx)) {
                GLES30.glViewport(0, 0, previewWidth, previewHeight)
                drawQuad(showOverlays = true, width = previewWidth, height = previewHeight, mirrorIfFront = true)

                if (frameCounter % 6L == 0L) {
                    samplePixelsForTelemetryDepthAndLive()
                }

                EGL14.eglSwapBuffers(dpy, pSurf)
            }
        }

        val eSurf = encoderEglSurface
        if (eSurf != null && eSurf != EGL14.EGL_NO_SURFACE) {
            if (EGL14.eglMakeCurrent(dpy, eSurf, eSurf, ctx)) {
                GLES30.glViewport(0, 0, encoderWidth, encoderHeight)
                drawQuad(showOverlays = false, width = encoderWidth, height = encoderHeight, mirrorIfFront = false)
                EGLExt.eglPresentationTimeANDROID(dpy, eSurf, timestampNs)
                EGL14.eglSwapBuffers(dpy, eSurf)
            }
        }

        if (isBackdropCaptureEnabled && previewWidth > 1 && previewHeight > 1) {
            val pb = pbufferSurface
            if (pb != null && pb != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(dpy, pb, pb, ctx)) {
                captureBackdropFrame()
            }
        }
    }

    private fun drawQuad(showOverlays: Boolean, width: Int, height: Int, mirrorIfFront: Boolean = showOverlays) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(programId)

        Matrix.setIdentityM(mvpMatrix, 0)
        if (isFrontMirroredPreview && mirrorIfFront) {
            Matrix.scaleM(mvpMatrix, 0, -1f, 1f, 1f)
        }

        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(programId, "uMvpMatrix"), 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(programId, "uTexMatrix"), 1, false, texMatrix, 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(programId, "uTexelSize"), 1f / width, 1f / height)

        val u = shaderUniforms
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uLogEnabled"), if (u.logEnabled) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uLutEnabled"), if (u.lutEnabled && hasUploadedLut) 1 else 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uStyleTone"), u.styleTone)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uStyleWarmth"), u.styleWarmth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uStyleVibrance"), u.styleVibrance)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uStyleContrast"), u.styleContrast)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uSkinProtect"), u.skinProtect)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uFilterIndex"), u.filterIndex)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uDenoiseStrength"), u.denoiseStrength)

        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uDepthEnabled"), if (depthMode != DepthMode.OFF) 1 else 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uApertureStrength"), apertureStrength)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uEdgeSoftness"), edgeSoftness)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uBlurStyle"), blurStyle.shaderIndex)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(programId, "uFocusPoint"), focusPointX, focusPointY)

        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uShowOverlays"), if (showOverlays) 1 else 0)
        val peakIdx = when (peakingColor) {
            PeakingColor.OFF -> 0
            PeakingColor.GREEN -> 1
            PeakingColor.RED -> 2
        }
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uPeakingMode"), peakIdx)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uZebraEnabled"), if (zebraEnabled) 1 else 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uZebraThreshold"), zebraThreshold)
        val elapsedSec = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).toFloat()
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uTimeSec"), elapsedSec)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uCameraTex"), 0)

        if (isEs3Context) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uLutTex"), 1)
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, depthTextureId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uDepthTex"), 2)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun samplePixelsForTelemetryDepthAndLive() {
        val sx = ((previewWidth - sampleW) / 2).coerceAtLeast(0)
        val sy = ((previewHeight - sampleH) / 2).coerceAtLeast(0)
        if (previewWidth < sampleW || previewHeight < sampleH) return
        samplePixels.clear()
        GLES30.glReadPixels(sx, sy, sampleW, sampleH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, samplePixels)
        samplePixels.rewind()

        val lumaBins = FloatArray(64)
        val rBins = FloatArray(64)
        val gBins = FloatArray(64)
        val bBins = FloatArray(64)
        val lumaBytes = ByteArray(sampleW * sampleH)
        val count = sampleW * sampleH

        for (i in 0 until count) {
            val r = samplePixels.get().toInt() and 0xFF
            val g = samplePixels.get().toInt() and 0xFF
            val b = samplePixels.get().toInt() and 0xFF
            samplePixels.get()
            val y = ((0.2126f * r + 0.7152f * g + 0.0722f * b).toInt()).coerceIn(0, 255)
            lumaBytes[i] = y.toByte()
            lumaBins[y shr 2] += 1f
            rBins[r shr 2] += 1f
            gBins[g shr 2] += 1f
            bBins[b shr 2] += 1f
        }

        val maxBin = maxOf(lumaBins.maxOrNull() ?: 1f, 1f)
        onHistogramUpdated(
            HistogramData(
                lumaBins = lumaBins.map { (it / maxBin).coerceIn(0f, 1f) },
                redBins = rBins.map { (it / maxBin).coerceIn(0f, 1f) },
                greenBins = gBins.map { (it / maxBin).coerceIn(0f, 1f) },
                blueBins = bBins.map { (it / maxBin).coerceIn(0f, 1f) }
            )
        )

        // Capture lightweight snapshot for Instant Resume & Live Photo circular buffer
        if (frameCounter % 18L == 0L || isLiveRingSamplingEnabled) {
            samplePixels.rewind()
            val bmp = Bitmap.createBitmap(sampleW, sampleH, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(samplePixels)
            lastResumeSnapshotBitmap = bmp
            if (isLiveRingSamplingEnabled) {
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                onLiveRingSample(baos.toByteArray())
            }
        }

        if (depthMode != DepthMode.OFF) {
            val depthBuf = depthEstimator.estimateDepthMap(
                lumaSample = lumaBytes,
                sampleWidth = sampleW,
                sampleHeight = sampleH,
                focusX = focusPointX,
                focusY = focusPointY,
                mode = depthMode,
                engineType = depthEngine
            )
            if (isEs3Context) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, depthTextureId)
                GLES30.glTexImage2D(
                    GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8,
                    64, 64, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, depthBuf
                )
            }
            onDepthTimeUpdated(depthEstimator.lastInferenceMs)
        }
    }

    private fun captureBackdropFrame() {
        val now = System.nanoTime()
        if (now - lastBackdropCaptureNs < 15_000_000L) return // Cap at ~60Hz even during 120/240fps high-speed camera
        lastBackdropCaptureNs = now

        val aspect = previewWidth.toFloat() / previewHeight.coerceAtLeast(1).toFloat()
        val maxDim = 256
        val targetW: Int
        val targetH: Int
        if (aspect >= 1f) {
            targetW = maxDim
            targetH = (maxDim / aspect).toInt().coerceIn(64, maxDim)
        } else {
            targetH = maxDim
            targetW = (maxDim * aspect).toInt().coerceIn(64, maxDim)
        }

        ensureBackdropFbo(targetW, targetH)
        val buf = backdropReadBuffer ?: return
        if (backdropFboId == 0) return

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, backdropFboId)
        GLES30.glViewport(0, 0, backdropWidth, backdropHeight)
        drawQuad(showOverlays = false, width = backdropWidth, height = backdropHeight, mirrorIfFront = true)

        buf.clear()
        GLES30.glReadPixels(0, 0, backdropWidth, backdropHeight, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        buf.rewind()
        val slot = backdropSlot
        backdropSlot = 1 - slot
        val bmp = backdropBitmaps[slot]?.takeIf { !it.isRecycled && it.width == backdropWidth && it.height == backdropHeight }
            ?: Bitmap.createBitmap(backdropWidth, backdropHeight, Bitmap.Config.ARGB_8888).also {
                backdropBitmaps[slot] = it
            }
        bmp.copyPixelsFromBuffer(buf)
        onBackdropBitmapUpdated(bmp)
    }

    private fun ensureBackdropFbo(w: Int, h: Int) {
        if (backdropFboId != 0 && backdropWidth == w && backdropHeight == h) return
        releaseBackdropFbo()

        backdropWidth = w
        backdropHeight = h
        backdropReadBuffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())

        val texIds = IntArray(1)
        val fboIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        backdropTexId = texIds[0]
        backdropFboId = fboIds[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backdropTexId)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, backdropFboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            backdropTexId,
            0
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.w(TAG, "Backdrop FBO incomplete: $status")
            releaseBackdropFbo()
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun releaseBackdropFbo() {
        if (backdropFboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(backdropFboId), 0)
            backdropFboId = 0
        }
        if (backdropTexId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(backdropTexId), 0)
            backdropTexId = 0
        }
        backdropWidth = 0
        backdropHeight = 0
    }

    private fun uploadLut3D(lut: ParsedLut3D) {
        if (!isEs3Context) return
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8,
            lut.size, lut.size, lut.size, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, lut.rgbaBytes
        )
        hasUploadedLut = true
    }

    private fun initEgl(): Boolean {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == null || dpy == EGL14.EGL_NO_DISPLAY) {
            Log.e(TAG, "eglGetDisplay failed")
            return false
        }
        eglDisplay = dpy
        val version = IntArray(2)
        if (!EGL14.eglInitialize(dpy, version, 0, version, 1)) {
            Log.e(TAG, "eglInitialize failed")
            return false
        }

        val configCandidates = listOf(
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            ),
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
        )

        var chosenConfig: EGLConfig? = null
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        for (attribs in configCandidates) {
            if (EGL14.eglChooseConfig(dpy, attribs, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null
            ) {
                chosenConfig = configs[0]
                break
            }
        }
        if (chosenConfig == null) {
            Log.e(TAG, "No matching EGLConfig found")
            return false
        }
        eglConfig = chosenConfig

        isEs3Context = true
        var ctx = EGL14.eglCreateContext(
            dpy,
            chosenConfig,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
            0
        )
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            isEs3Context = false
            ctx = EGL14.eglCreateContext(
                dpy,
                chosenConfig,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                0
            )
        }
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            Log.e(TAG, "eglCreateContext failed")
            return false
        }
        eglContext = ctx

        val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        val pb = EGL14.eglCreatePbufferSurface(dpy, chosenConfig, pbufAttribs, 0)
        if (pb == null || pb == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "eglCreatePbufferSurface failed")
            return false
        }
        pbufferSurface = pb
        return EGL14.eglMakeCurrent(dpy, pb, pb, ctx)
    }

    private fun initGlObjects() {
        programId = if (isEs3Context) {
            CameraGlShaders.createProgram(CameraGlShaders.VERTEX_SHADER, CameraGlShaders.FRAGMENT_SHADER)
        } else 0
        if (programId == 0) {
            isEs3Context = false
            programId = CameraGlShaders.createProgram(
                CameraGlShaders.VERTEX_SHADER_ES2,
                CameraGlShaders.FRAGMENT_SHADER_ES2
            )
        }

        val vbo = IntArray(1)
        GLES30.glGenBuffers(1, vbo, 0)
        vboId = vbo[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, FULL_QUAD.size * 4, quadBuffer, GLES30.GL_STATIC_DRAW)

        val tex = IntArray(3)
        GLES30.glGenTextures(3, tex, 0)
        oesTextureId = tex[0]
        lutTextureId = tex[1]
        depthTextureId = tex[2]

        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        if (isEs3Context) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTextureId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        }

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, depthTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        val defaultDepth = ByteBuffer.allocateDirect(4).apply {
            put(128.toByte()); put(128.toByte()); put(128.toByte()); put(128.toByte()); rewind()
        }
        val internalFmt = if (isEs3Context) GLES30.GL_R8 else GLES30.GL_LUMINANCE
        val pixelFmt = if (isEs3Context) GLES30.GL_RED else GLES30.GL_LUMINANCE
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFmt, 2, 2, 0, pixelFmt, GLES30.GL_UNSIGNED_BYTE, defaultDepth)
    }

    fun release() {
        if (isReleased.getAndSet(true)) return
        glHandler?.post {
            runCatching {
                cameraInputSurface?.release()
                cameraSurfaceTexture?.release()
                releaseBackdropFbo()
                if (vboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
                val textures = intArrayOf(oesTextureId, lutTextureId, depthTextureId)
                GLES30.glDeleteTextures(3, textures, 0)
                if (programId != 0) GLES30.glDeleteProgram(programId)
                val dpy = eglDisplay
                if (dpy != null && dpy != EGL14.EGL_NO_DISPLAY) {
                    previewEglSurface?.takeIf { it != EGL14.EGL_NO_SURFACE }?.let { EGL14.eglDestroySurface(dpy, it) }
                    encoderEglSurface?.takeIf { it != EGL14.EGL_NO_SURFACE }?.let { EGL14.eglDestroySurface(dpy, it) }
                    pbufferSurface?.takeIf { it != EGL14.EGL_NO_SURFACE }?.let { EGL14.eglDestroySurface(dpy, it) }
                    eglContext?.takeIf { it != EGL14.EGL_NO_CONTEXT }?.let { EGL14.eglDestroyContext(dpy, it) }
                    EGL14.eglTerminate(dpy)
                }
            }
            glThread?.quitSafely()
        }
    }
}
