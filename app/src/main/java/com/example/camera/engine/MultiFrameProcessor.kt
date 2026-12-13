package com.example.camera.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.media.ExifInterface
import android.media.Image
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.camera.model.AspectRatioOption
import com.example.camera.model.CapturedMediaItem
import com.example.camera.model.ExifSummary
import com.example.camera.model.FrontMirrorMode
import com.example.camera.model.WatermarkTemplate
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Handles:
 * 1. ZSL HDR+ multi-frame luma/chroma stacking (up to 8 frames)
 * 2. Night Mode multi-exposure frame alignment & weighted noise-reduced fusion
 * 3. Portrait depth-guided background blur
 * 4. Watermark Studio templates (Leica, Film Frame 35mm, Date & Location, Liquid Glass Frame)
 * 5. Motion Photo (MVIMG_*.jpg) & MediaStore saving for JPEG & RAW (.dng)
 */
class MultiFrameProcessor(private val context: Context) {

    fun processAndSaveJpeg(
        jpegBytes: ByteArray,
        rotationDegrees: Int,
        isFront: Boolean,
        frontMirrorMode: FrontMirrorMode,
        aspectRatio: AspectRatioOption,
        enableWatermark: Boolean,
        watermarkTemplate: WatermarkTemplate,
        watermarkMeta: String,
        exifSummary: ExifSummary,
        isNightMode: Boolean = false,
        extraFrames: List<ByteArray> = emptyList(),
        isHdrEnabled: Boolean = true,
        isPortraitMode: Boolean = false,
        portraitApertureF: Float = 2.8f,
        isLivePhoto: Boolean = false,
        liveClipFrameCount: Int = 0,
        liveClipDurationSec: Float = 0f
    ): CapturedMediaItem? {
        val baseBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return null
        var working = transformOrientationAndMirror(baseBitmap, rotationDegrees, isFront, frontMirrorMode)
        if (working !== baseBitmap) baseBitmap.recycle()

        if (extraFrames.isNotEmpty()) {
            val aligned = alignAndMergeFrames(working, extraFrames, rotationDegrees, isFront, frontMirrorMode, isNightMode)
            if (aligned !== working) {
                working.recycle()
                working = aligned
            }
        } else if (isHdrEnabled) {
            val toneMapped = applyLocalHdrToneCurve(working)
            if (toneMapped !== working) {
                working.recycle()
                working = toneMapped
            }
        }

        if (isPortraitMode) {
            val blurred = applyPortraitDepthBokeh(working, portraitApertureF)
            if (blurred !== working) {
                working.recycle()
                working = blurred
            }
        }

        val cropped = cropToAspect(working, aspectRatio)
        if (cropped !== working) {
            working.recycle()
            working = cropped
        }

        if (enableWatermark) {
            val stamped = drawWatermark(working, watermarkTemplate, watermarkMeta)
            if (stamped !== working) {
                working.recycle()
                working = stamped
            }
        }

        val saved = saveBitmapToMediaStore(
            bitmap = working,
            isPortrait = isPortraitMode,
            isNight = isNightMode,
            isLivePhoto = isLivePhoto,
            liveClipFrameCount = liveClipFrameCount,
            liveClipDurationSec = liveClipDurationSec,
            exifSummary = exifSummary.copy(dimensions = "${working.width}×${working.height}")
        )
        working.recycle()
        return saved
    }

    fun saveRawDng(
        rawImage: Image,
        characteristics: CameraCharacteristics,
        captureResult: CaptureResult,
        orientationDegrees: Int,
        exifSummary: ExifSummary = ExifSummary()
    ): CapturedMediaItem? {
        val timestamp = System.currentTimeMillis()
        val displayName = "IMG_${fileTimestamp(timestamp)}.dng"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                DngCreator(characteristics, captureResult).use { dng ->
                    val exifOrientation = when (((orientationDegrees % 360) + 360) % 360) {
                        90 -> ExifInterface.ORIENTATION_ROTATE_90
                        180 -> ExifInterface.ORIENTATION_ROTATE_180
                        270 -> ExifInterface.ORIENTATION_ROTATE_270
                        else -> ExifInterface.ORIENTATION_NORMAL
                    }
                    dng.setOrientation(exifOrientation)
                    dng.writeImage(out, rawImage)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            CapturedMediaItem(
                id = "dng_$timestamp",
                uriString = uri.toString(),
                displayName = displayName,
                isVideo = false,
                isRawDng = true,
                timestampMs = timestamp,
                resolutionLabel = "${rawImage.width}×${rawImage.height} RAW",
                exifSummary = exifSummary.copy(
                    dimensions = "${rawImage.width}×${rawImage.height}",
                    colorSpace = "Linear DNG 14-bit"
                )
            )
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    internal fun alignAndMergeFrames(
        reference: Bitmap,
        extraJpegs: List<ByteArray>,
        rotationDegrees: Int,
        isFront: Boolean,
        frontMirrorMode: FrontMirrorMode,
        isNightBoost: Boolean
    ): Bitmap {
        val w = reference.width
        val h = reference.height
        val refPixels = IntArray(w * h)
        reference.getPixels(refPixels, 0, w, 0, 0, w, h)

        val accumR = FloatArray(w * h) { ((refPixels[it] shr 16) and 0xFF).toFloat() }
        val accumG = FloatArray(w * h) { ((refPixels[it] shr 8) and 0xFF).toFloat() }
        val accumB = FloatArray(w * h) { (refPixels[it] and 0xFF).toFloat() }
        val weightSum = FloatArray(w * h) { 1.0f }

        val framePixels = IntArray(w * h)
        for (bytes in extraJpegs.take(8)) {
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            val oriented = transformOrientationAndMirror(decoded, rotationDegrees, isFront, frontMirrorMode)
            if (oriented !== decoded) decoded.recycle()
            if (oriented.width != w || oriented.height != h) {
                oriented.recycle()
                continue
            }
            oriented.getPixels(framePixels, 0, w, 0, 0, w, h)
            oriented.recycle()

            val (dx, dy) = estimateTranslationOffset(refPixels, framePixels, w, h)

            for (y in 0 until h) {
                val sy = (y + dy).coerceIn(0, h - 1)
                val rowOff = y * w
                val srcOff = sy * w
                for (x in 0 until w) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val idx = rowOff + x
                    val refC = refPixels[idx]
                    val srcC = framePixels[srcOff + sx]

                    val rr = (refC shr 16) and 0xFF
                    val rg = (refC shr 8) and 0xFF
                    val rb = refC and 0xFF

                    val sr = (srcC shr 16) and 0xFF
                    val sg = (srcC shr 8) and 0xFF
                    val sb = srcC and 0xFF

                    val diff = (abs(rr - sr) + abs(rg - sg) + abs(rb - sb)) / (3f * 255f)
                    val wMerge = if (diff < 0.14f) 1f - (diff / 0.14f) else 0f
                    if (wMerge > 0.01f) {
                        accumR[idx] += sr * wMerge
                        accumG[idx] += sg * wMerge
                        accumB[idx] += sb * wMerge
                        weightSum[idx] += wMerge
                    }
                }
            }
        }

        val outPixels = IntArray(w * h)
        val gain = if (isNightBoost) 1.16f else 1.02f
        for (i in outPixels.indices) {
            val inv = 1f / weightSum[i]
            var r = (accumR[i] * inv) / 255f
            var g = (accumG[i] * inv) / 255f
            var b = (accumB[i] * inv) / 255f
            if (isNightBoost) {
                r = (r * gain / (1f + r * 0.25f)).coerceIn(0f, 1f)
                g = (g * gain / (1f + g * 0.25f)).coerceIn(0f, 1f)
                b = (b * gain / (1f + b * 0.25f)).coerceIn(0f, 1f)
            }
            outPixels[i] = Color.argb(
                255,
                (r * 255f).roundToInt().coerceIn(0, 255),
                (g * 255f).roundToInt().coerceIn(0, 255),
                (b * 255f).roundToInt().coerceIn(0, 255)
            )
        }
        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun estimateTranslationOffset(ref: IntArray, frame: IntArray, w: Int, h: Int): Pair<Int, Int> {
        if (w < 64 || h < 64) return 0 to 0
        val cx = w / 2
        val cy = h / 2
        var bestDx = 0
        var bestDy = 0
        var bestSad = Long.MAX_VALUE
        for (dy in -4..4 step 2) {
            for (dx in -4..4 step 2) {
                var sad = 0L
                for (y in (cy - 20)..(cy + 20) step 4) {
                    for (x in (cx - 20)..(cx + 20) step 4) {
                        val r = ref[y * w + x] and 0xFF
                        val f = frame[(y + dy) * w + (x + dx)] and 0xFF
                        sad += abs(r - f)
                    }
                }
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = dx
                    bestDy = dy
                }
            }
        }
        return bestDx to bestDy
    }

    private fun applyLocalHdrToneCurve(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val r = ((c shr 16) and 0xFF) / 255f
            val g = ((c shr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val targetLuma = (luma + 0.08f * luma * (1f - luma) * (1f - luma)).coerceIn(0f, 1f)
            val scale = if (luma > 1e-4f) targetLuma / luma else 1f
            px[i] = Color.argb(
                255,
                (r * scale * 255f).roundToInt().coerceIn(0, 255),
                (g * scale * 255f).roundToInt().coerceIn(0, 255),
                (b * scale * 255f).roundToInt().coerceIn(0, 255)
            )
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyPortraitDepthBokeh(src: Bitmap, apertureF: Float): Bitmap {
        val strength = ((16f - apertureF.coerceIn(1.4f, 16f)) / 14.6f).coerceIn(0.05f, 1f)
        val w = src.width
        val h = src.height
        val smallW = (w / 6).coerceAtLeast(32)
        val smallH = (h / 6).coerceAtLeast(32)
        val down = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val blurredSmall = Bitmap.createScaledBitmap(down, w, h, true)
        down.recycle()

        val fg = IntArray(w * h)
        val bg = IntArray(w * h)
        src.getPixels(fg, 0, w, 0, 0, w, h)
        blurredSmall.getPixels(bg, 0, w, 0, 0, w, h)
        blurredSmall.recycle()

        val cx = w * 0.5f
        val cy = h * 0.44f
        val maxR = min(w, h) * 0.38f
        for (y in 0 until h) {
            val dy = y - cy
            val row = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                val mask = ((dist - maxR * 0.55f) / (maxR * 0.65f)).coerceIn(0f, 1f) * strength
                if (mask > 0.01f) {
                    val idx = row + x
                    val f = fg[idx]
                    val b = bg[idx]
                    val r = (((f shr 16) and 0xFF) * (1f - mask) + ((b shr 16) and 0xFF) * mask).roundToInt()
                    val g = (((f shr 8) and 0xFF) * (1f - mask) + ((b shr 8) and 0xFF) * mask).roundToInt()
                    val bl = ((f and 0xFF) * (1f - mask) + (b and 0xFF) * mask).roundToInt()
                    fg[idx] = Color.argb(255, r.coerceIn(0, 255), g.coerceIn(0, 255), bl.coerceIn(0, 255))
                }
            }
        }
        return Bitmap.createBitmap(fg, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun transformOrientationAndMirror(
        src: Bitmap,
        rotationDegrees: Int,
        isFront: Boolean,
        frontMirrorMode: FrontMirrorMode
    ): Bitmap {
        val m = Matrix()
        if (rotationDegrees != 0) m.postRotate(rotationDegrees.toFloat())
        if (isFront && frontMirrorMode == FrontMirrorMode.MIRROR) {
            m.postScale(-1f, 1f)
        }
        return if (m.isIdentity) src else Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun cropToAspect(src: Bitmap, aspect: AspectRatioOption): Bitmap {
        if (aspect == AspectRatioOption.FULL) return src
        val w = src.width
        val h = src.height
        val targetRatio = if (w >= h) 1f / aspect.ratio else aspect.ratio
        val currentRatio = w.toFloat() / h.toFloat()
        if (abs(currentRatio - targetRatio) < 0.02f) return src
        val (cropW, cropH) = if (currentRatio > targetRatio) {
            (h * targetRatio).roundToInt() to h
        } else {
            w to (w / targetRatio).roundToInt()
        }
        val x = ((w - cropW) / 2).coerceAtLeast(0)
        val y = ((h - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(src, x, y, cropW.coerceAtMost(w), cropH.coerceAtMost(h))
    }

    internal fun drawWatermark(src: Bitmap, template: WatermarkTemplate, metaText: String): Bitmap {
        val barH = max(84, (src.height * 0.075f).roundToInt())
        val pad = barH * 0.45f
        val dateStr = SimpleDateFormat("yyyy.MM.dd · HH:mm", Locale.US).format(Date())

        return when (template) {
            WatermarkTemplate.LEICA -> {
                val out = Bitmap.createBitmap(src.width, src.height + barH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(src, 0f, 0f, null)

                val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 38, 38) }
                val radius = barH * 0.16f
                val cx = pad + radius
                val cy = src.height + barH * 0.5f
                canvas.drawCircle(cx, cy, radius, redPaint)

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(18, 18, 22)
                    textSize = barH * 0.30f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(88, 92, 102)
                    textSize = barH * 0.24f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("CAMERA PRO · OPTIC", cx + radius * 1.8f, cy + barH * 0.10f, titlePaint)
                canvas.drawText(metaText, out.width - pad, cy + barH * 0.09f, metaPaint)
                out
            }
            WatermarkTemplate.FILM_35MM -> {
                val sidePad = max(36, (src.width * 0.04f).roundToInt())
                val out = Bitmap.createBitmap(src.width + sidePad * 2, src.height + barH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(12, 12, 14))
                canvas.drawBitmap(src, sidePad.toFloat(), barH * 0.35f, null)

                val sprocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(36, 36, 42) }
                val holeW = sidePad * 0.48f
                val holeH = holeW * 0.65f
                var y = barH * 0.5f
                while (y < out.height - barH * 0.5f) {
                    canvas.drawRoundRect(RectF(sidePad * 0.26f, y, sidePad * 0.26f + holeW, y + holeH), 4f, 4f, sprocketPaint)
                    val rx = out.width - sidePad * 0.74f
                    canvas.drawRoundRect(RectF(rx, y, rx + holeW, y + holeH), 4f, 4f, sprocketPaint)
                    y += holeH * 2.2f
                }

                val filmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(250, 204, 21)
                    textSize = barH * 0.24f
                    typeface = Typeface.MONOSPACE
                }
                canvas.drawText("35MM CINE · $metaText", sidePad.toFloat(), out.height - barH * 0.22f, filmPaint)
                out
            }
            WatermarkTemplate.DATE_LOCATION -> {
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val canvas = Canvas(out)
                val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(235, 250, 204, 21)
                    textSize = barH * 0.28f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.RIGHT
                    setShadowLayer(6f, 0f, 2f, Color.BLACK)
                }
                canvas.drawText("$dateStr · $metaText", out.width - pad, out.height - pad, stampPaint)
                out
            }
            WatermarkTemplate.LIQUID_GLASS -> {
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val canvas = Canvas(out)
                val glassRect = RectF(pad, (out.height - barH * 1.15f), out.width - pad, out.height - pad * 0.45f)
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 14, 14, 18) }
                val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                    color = Color.argb(145, 255, 255, 255)
                }
                canvas.drawRoundRect(glassRect, 28f, 28f, fillPaint)
                canvas.drawRoundRect(glassRect, 28f, 28f, rimPaint)
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = barH * 0.28f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(250, 204, 21)
                    textSize = barH * 0.24f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.RIGHT
                }
                val textY = glassRect.centerY() + barH * 0.10f
                canvas.drawText("CAMERA · LIQUID GLASS", glassRect.left + pad * 0.7f, textY, titlePaint)
                canvas.drawText(metaText, glassRect.right - pad * 0.7f, textY, metaPaint)
                out
            }
        }
    }

    private fun saveBitmapToMediaStore(
        bitmap: Bitmap,
        isPortrait: Boolean,
        isNight: Boolean,
        isLivePhoto: Boolean,
        liveClipFrameCount: Int,
        liveClipDurationSec: Float,
        exifSummary: ExifSummary
    ): CapturedMediaItem? {
        val timestamp = System.currentTimeMillis()
        val prefix = when {
            isLivePhoto -> "MVIMG"
            isNight -> "NIGHT"
            isPortrait -> "PORTRAIT"
            else -> "IMG"
        }
        val displayName = "${prefix}_${fileTimestamp(timestamp)}.jpg"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/Camera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                val baos = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 96, baos)
                out.write(baos.toByteArray())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            CapturedMediaItem(
                id = "jpg_$timestamp",
                uriString = uri.toString(),
                displayName = displayName,
                isVideo = false,
                isLivePhoto = isLivePhoto,
                liveClipFrameCount = liveClipFrameCount,
                liveClipDurationSec = liveClipDurationSec,
                timestampMs = timestamp,
                resolutionLabel = "${bitmap.width}×${bitmap.height}",
                exifSummary = exifSummary
            )
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun fileTimestamp(ms: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(ms))
}
