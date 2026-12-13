package com.example.camera.color

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.camera.model.LutEntry
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cbrt
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class ParsedLut3D(
    val id: String,
    val name: String,
    val size: Int,
    /** RGBA8 packed bytes of length size * size * size * 4, ready for GL_TEXTURE_3D */
    val rgbaBytes: ByteBuffer
)

object LutParser {

    val builtInLuts: List<LutEntry> = listOf(
        LutEntry(id = "builtin_apple_log_restore", name = "Apple Log 2 Restore", size = 17, isBuiltIn = true),
        LutEntry(id = "builtin_cine_2383", name = "Kodak 2383 Print", size = 17, isBuiltIn = true),
        LutEntry(id = "builtin_warm_film", name = "Warm Film Hald", size = 17, isBuiltIn = true)
    )

    fun loadBuiltInLut(id: String): ParsedLut3D {
        val size = 17
        val buf = ByteBuffer.allocateDirect(size * size * size * 4).order(ByteOrder.nativeOrder())
        for (b in 0 until size) {
            val bf = b.toFloat() / (size - 1)
            for (g in 0 until size) {
                val gf = g.toFloat() / (size - 1)
                for (r in 0 until size) {
                    val rf = r.toFloat() / (size - 1)
                    val (or, og, ob) = when (id) {
                        "builtin_apple_log_restore" -> appleLogRestoreTransform(rf, gf, bf)
                        "builtin_cine_2383" -> kodak2383Transform(rf, gf, bf)
                        else -> warmFilmTransform(rf, gf, bf)
                    }
                    buf.put((or.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((og.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put((ob.coerceIn(0f, 1f) * 255f).roundToInt().toByte())
                    buf.put(255.toByte())
                }
            }
        }
        buf.rewind()
        val name = builtInLuts.firstOrNull { it.id == id }?.name ?: "Built-in LUT"
        return ParsedLut3D(id = id, name = name, size = size, rgbaBytes = buf)
    }

    fun parseFromUri(context: Context, uri: Uri, displayName: String, id: String): ParsedLut3D {
        val lower = displayName.lowercase()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            return if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".webp")) {
                parseHaldPng(stream, id, displayName)
            } else {
                parseCubeStream(stream, id, displayName)
            }
        }
        throw IllegalArgumentException("Unable to open LUT stream: $uri")
    }

    fun parseCubeStream(inputStream: InputStream, id: String, fallbackName: String): ParsedLut3D {
        var title = fallbackName.substringBeforeLast('.')
        var lutSize = 0
        var domainMin = floatArrayOf(0f, 0f, 0f)
        var domainMax = floatArrayOf(1f, 1f, 1f)
        val entries = ArrayList<FloatArray>(33 * 33 * 33)

        BufferedReader(InputStreamReader(inputStream)).use { reader ->
            var line = reader.readLine()
            while (line != null) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    line = reader.readLine()
                    continue
                }
                when {
                    trimmed.startsWith("TITLE", ignoreCase = true) -> {
                        title = trimmed.substringAfter("TITLE").trim().trim('"').ifEmpty { title }
                    }
                    trimmed.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                        lutSize = trimmed.substringAfter("LUT_3D_SIZE").trim().toIntOrNull() ?: 0
                    }
                    trimmed.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMin = floatArrayOf(
                                parts[1].toFloatOrNull() ?: 0f,
                                parts[2].toFloatOrNull() ?: 0f,
                                parts[3].toFloatOrNull() ?: 0f
                            )
                        }
                    }
                    trimmed.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMax = floatArrayOf(
                                parts[1].toFloatOrNull() ?: 1f,
                                parts[2].toFloatOrNull() ?: 1f,
                                parts[3].toFloatOrNull() ?: 1f
                            )
                        }
                    }
                    trimmed.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                        // Ignore 1D header; handled if 3-column floats follow
                    }
                    else -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull()
                            val g = parts[1].toFloatOrNull()
                            val b = parts[2].toFloatOrNull()
                            if (r != null && g != null && b != null) {
                                val nr = ((r - domainMin[0]) / (domainMax[0] - domainMin[0]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                                val ng = ((g - domainMin[1]) / (domainMax[1] - domainMin[1]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                                val nb = ((b - domainMin[2]) / (domainMax[2] - domainMin[2]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                                entries.add(floatArrayOf(nr, ng, nb))
                            }
                        }
                    }
                }
                line = reader.readLine()
            }
        }

        if (lutSize <= 1 && entries.isNotEmpty()) {
            lutSize = cbrt(entries.size.toDouble()).roundToInt()
        }
        require(lutSize in 2..65 && entries.size >= lutSize * lutSize * lutSize) {
            "Invalid .cube 3D LUT (size=$lutSize, entries=${entries.size})"
        }

        val total = lutSize * lutSize * lutSize
        val buf = ByteBuffer.allocateDirect(total * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until total) {
            val rgb = entries[i]
            buf.put((rgb[0] * 255f).roundToInt().coerceIn(0, 255).toByte())
            buf.put((rgb[1] * 255f).roundToInt().coerceIn(0, 255).toByte())
            buf.put((rgb[2] * 255f).roundToInt().coerceIn(0, 255).toByte())
            buf.put(255.toByte())
        }
        buf.rewind()
        return ParsedLut3D(id = id, name = title, size = lutSize, rgbaBytes = buf)
    }

    fun parseHaldPng(inputStream: InputStream, id: String, fallbackName: String): ParsedLut3D {
        val bitmap = BitmapFactory.decodeStream(inputStream)
            ?: throw IllegalArgumentException("Failed to decode Hald PNG")
        return try {
            parseHaldBitmap(bitmap, id, fallbackName.substringBeforeLast('.'))
        } finally {
            bitmap.recycle()
        }
    }

    fun parseHaldBitmap(bitmap: Bitmap, id: String, name: String): ParsedLut3D {
        val width = bitmap.width
        val height = bitmap.height
        val totalPixels = width * height
        // Standard Hald CLUT: totalPixels = level^6 where cubeSize = level^2 (e.g., 512x512 -> level=8 -> cubeSize=64)
        // Or horizontal strip (width = cubeSize * cubeSize, height = cubeSize)
        val cubeSize: Int = if (width == height) {
            val root3 = cbrt(totalPixels.toDouble()).roundToInt()
            require(root3 * root3 * root3 == totalPixels) { "Unsupported square Hald dimension ${width}x${height}" }
            root3
        } else if (width == height * height) {
            height
        } else {
            throw IllegalArgumentException("Unsupported Hald LUT layout ${width}x${height}")
        }

        // Downsample large 64^3 Hald CLUTs to 33^3 if needed for mobile GPU 3D texture efficiency
        val targetSize = if (cubeSize > 33) 33 else cubeSize
        val buf = ByteBuffer.allocateDirect(targetSize * targetSize * targetSize * 4).order(ByteOrder.nativeOrder())

        val pixels = IntArray(totalPixels)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        for (b in 0 until targetSize) {
            val srcB = ((b.toFloat() / (targetSize - 1)) * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
            for (g in 0 until targetSize) {
                val srcG = ((g.toFloat() / (targetSize - 1)) * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
                for (r in 0 until targetSize) {
                    val srcR = ((r.toFloat() / (targetSize - 1)) * (cubeSize - 1)).roundToInt().coerceIn(0, cubeSize - 1)
                    val pixelIndex = if (width == height) {
                        val linear = srcR + srcG * cubeSize + srcB * cubeSize * cubeSize
                        linear.coerceIn(0, pixels.lastIndex)
                    } else {
                        val px = srcB * cubeSize + srcR
                        val py = srcG
                        (py * width + px).coerceIn(0, pixels.lastIndex)
                    }
                    val color = pixels[pixelIndex]
                    buf.put(((color shr 16) and 0xFF).toByte())
                    buf.put(((color shr 8) and 0xFF).toByte())
                    buf.put((color and 0xFF).toByte())
                    buf.put(255.toByte())
                }
            }
        }
        buf.rewind()
        return ParsedLut3D(id = id, name = name, size = targetSize, rgbaBytes = buf)
    }

    private fun appleLogRestoreTransform(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        fun sCurve(x: Float): Float {
            // Restores flat Apple Log curve back into punchy Rec.709 contrast
            val lifted = ((x - 0.10f) / 0.80f).coerceIn(0f, 1f)
            return lifted * lifted * (3f - 2f * lifted)
        }
        val sr = sCurve(r)
        val sg = sCurve(g)
        val sb = sCurve(b)
        val luma = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb
        val sat = 1.18f
        return Triple(
            luma + (sr - luma) * sat,
            luma + (sg - luma) * sat,
            luma + (sb - luma) * sat
        )
    }

    private fun kodak2383Transform(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        fun curve(v: Float): Float {
            val c = v.coerceIn(0f, 1f)
            return (c * c * (3f - 2f * c)) * 0.94f + 0.03f
        }
        val cr = curve(r) * 1.03f
        val cg = curve(g) * 0.99f
        val cb = curve(b) * 0.95f + 0.015f
        return Triple(cr, cg, cb)
    }

    private fun warmFilmTransform(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val nr = (r * 1.05f + 0.015f).coerceIn(0f, 1f)
        val ng = (g * 1.00f + 0.005f).coerceIn(0f, 1f)
        val nb = (b * 0.90f).coerceIn(0f, 1f)
        return Triple(nr, ng, nb)
    }
}
