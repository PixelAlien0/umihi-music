package ca.ilianokokoro.umihi.music.ui.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import ca.ilianokokoro.umihi.music.core.cache.CoilImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

object ArtworkColorExtractor {

    fun extractAccentColorFromBitmap(bitmap: Bitmap): Color? {
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            return null
        }

        val scaled = if (bitmap.width > 24 || bitmap.height > 24) {
            Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        } else {
            bitmap
        }

        val width = scaled.width
        val height = scaled.height
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val bucketScores = FloatArray(12)
        val bucketR = FloatArray(12)
        val bucketG = FloatArray(12)
        val bucketB = FloatArray(12)
        val bucketCount = IntArray(12)

        var fallbackR = 0L
        var fallbackG = 0L
        var fallbackB = 0L
        var fallbackCount = 0

        val hsv = FloatArray(3)
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue

            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF

            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val hue = hsv[0]
            val saturation = hsv[1]
            val value = hsv[2]

            if (value < 0.15f) continue

            fallbackR += r
            fallbackG += g
            fallbackB += b
            fallbackCount++

            if (value > 0.95f && saturation < 0.12f) continue

            val weight = saturation * (1f - abs(value - 0.55f))
            if (weight <= 0.01f) continue

            val bucket = ((hue / 30f).toInt()).coerceIn(0, 11)
            bucketScores[bucket] += weight
            bucketR[bucket] += r
            bucketG[bucket] += g
            bucketB[bucket] += b
            bucketCount[bucket]++
        }

        var bestBucket = -1
        var bestScore = 0f
        for (i in bucketScores.indices) {
            if (bucketScores[i] > bestScore && bucketCount[i] > 0) {
                bestScore = bucketScores[i]
                bestBucket = i
            }
        }

        if (bestBucket >= 0) {
            val count = bucketCount[bestBucket].toFloat()
            return Color(
                red = (bucketR[bestBucket] / count).roundToInt().coerceIn(0, 255),
                green = (bucketG[bestBucket] / count).roundToInt().coerceIn(0, 255),
                blue = (bucketB[bestBucket] / count).roundToInt().coerceIn(0, 255)
            )
        }

        if (fallbackCount > 0) {
            return Color(
                red = (fallbackR / fallbackCount).toInt().coerceIn(0, 255),
                green = (fallbackG / fallbackCount).toInt().coerceIn(0, 255),
                blue = (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
            )
        }

        return null
    }

    suspend fun extractAccentColor(context: Context, uri: String?): Color? {
        if (uri.isNullOrBlank()) {
            return null
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(uri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                val result = CoilImageLoader.get(context).execute(request) as? SuccessResult
                    ?: return@runCatching null
                val bitmap = result.image.toBitmap()
                extractAccentColorFromBitmap(bitmap)
            }.getOrNull()
        }
    }

    fun blendAmbientSurface(accent: Color?, baseSurface: Color, isDarkTheme: Boolean): Color {
        if (accent == null) {
            return baseSurface
        }
        val fraction = if (isDarkTheme) 0.24f else 0.14f
        return lerp(baseSurface, accent, fraction)
    }
}
