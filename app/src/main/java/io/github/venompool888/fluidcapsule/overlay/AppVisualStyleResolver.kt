package io.github.venompool888.fluidcapsule.overlay

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.roundToInt

data class DynamicColorPalette(
    val primaryColor: Int,
    val secondaryColor: Int,
    val highlightColor: Int,
    val glowColor: Int,
)

data class AppVisualStyle(
    val appIconBitmap: Bitmap?,
    val palette: DynamicColorPalette,
)

object AppVisualStyleResolver {
    private const val DEFAULT_PRIMARY = 0xFF38BDF8.toInt()
    private const val HUE_BINS = 24
    private const val ICON_SIZE_PX = 96
    private const val SAMPLE_SIZE_PX = 24

    private val cache = LruCache<String, AppVisualStyle>(32)

    fun resolve(
        context: Context,
        packageName: String?,
        fallbackSeedColor: Int = Notification.COLOR_DEFAULT,
    ): AppVisualStyle {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) {
            val palette = extractVibrantPalette(IntArray(0), fallbackSeedColor)
            return AppVisualStyle(appIconBitmap = null, palette = palette)
        }
        cache.get(pkg)?.let { return it }

        val drawable = runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
        val iconBitmap = drawable?.let { drawableToBitmap(it, ICON_SIZE_PX) }
        val samplePixels = drawable?.let {
            val sampleBitmap = drawableToBitmap(it, SAMPLE_SIZE_PX)
            IntArray(SAMPLE_SIZE_PX * SAMPLE_SIZE_PX).also { pixels ->
                sampleBitmap.getPixels(pixels, 0, SAMPLE_SIZE_PX, 0, 0, SAMPLE_SIZE_PX, SAMPLE_SIZE_PX)
                if (sampleBitmap !== iconBitmap) {
                    sampleBitmap.recycle()
                }
            }
        } ?: IntArray(0)

        val palette = extractVibrantPalette(samplePixels, fallbackSeedColor)
        val style = AppVisualStyle(appIconBitmap = iconBitmap, palette = palette)
        if (iconBitmap != null) {
            cache.put(pkg, style)
        }
        return style
    }

    internal fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val prevBounds = drawable.copyBounds()
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        drawable.bounds = prevBounds
        return bitmap
    }

    internal fun extractVibrantPalette(
        pixels: IntArray,
        fallbackSeedColor: Int,
    ): DynamicColorPalette {
        val binWeight = FloatArray(HUE_BINS)
        val binR = FloatArray(HUE_BINS)
        val binG = FloatArray(HUE_BINS)
        val binB = FloatArray(HUE_BINS)

        val hsv = FloatArray(3)
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 96) continue
            rgbToHsv(pixel, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]
            if (sat < 0.18f || value < 0.14f) continue
            if (value > 0.95f && sat < 0.16f) continue

            val bin = ((hue / 360f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
            val alphaFactor = alpha / 255f
            val vibrancy = 0.35f + sat * 1.45f
            val tonalFocus = (1.15f - abs(value - 0.68f)).coerceAtLeast(0.25f)
            val weight = alphaFactor * vibrancy * tonalFocus

            binWeight[bin] += weight
            binR[bin] += ((pixel ushr 16) and 0xFF) * weight
            binG[bin] += ((pixel ushr 8) and 0xFF) * weight
            binB[bin] += (pixel and 0xFF) * weight
        }

        var bestBin = -1
        var bestWeight = 0f
        for (i in 0 until HUE_BINS) {
            if (binWeight[i] > bestWeight) {
                bestWeight = binWeight[i]
                bestBin = i
            }
        }

        val rawPrimary = if (bestBin >= 0 && bestWeight > 0f) {
            argbFromRgb(
                r = (binR[bestBin] / bestWeight).roundToInt(),
                g = (binG[bestBin] / bestWeight).roundToInt(),
                b = (binB[bestBin] / bestWeight).roundToInt(),
            )
        } else {
            resolveSeedColor(fallbackSeedColor)
        }

        val primaryColor = boostToOledLuminous(rawPrimary)
        rgbToHsv(primaryColor, hsv)
        val primaryHue = hsv[0]

        var secondBin = -1
        var secondWeight = 0f
        if (bestBin >= 0 && bestWeight > 0f) {
            for (i in 0 until HUE_BINS) {
                if (i == bestBin || binWeight[i] < bestWeight * 0.22f) continue
                val binHue = (i + 0.5f) * (360f / HUE_BINS)
                if (minHueDistance(binHue, primaryHue) >= 36f && binWeight[i] > secondWeight) {
                    secondWeight = binWeight[i]
                    secondBin = i
                }
            }
        }

        val secondaryColor = if (secondBin >= 0 && secondWeight > 0f) {
            boostToOledLuminous(
                argbFromRgb(
                    r = (binR[secondBin] / secondWeight).roundToInt(),
                    g = (binG[secondBin] / secondWeight).roundToInt(),
                    b = (binB[secondBin] / secondWeight).roundToInt(),
                ),
            )
        } else {
            hsvToArgb(
                alpha = 0xFF,
                h = (primaryHue + 38f) % 360f,
                s = hsv[1].coerceIn(0.76f, 0.94f),
                v = hsv[2].coerceIn(0.94f, 1.0f),
            )
        }

        rgbToHsv(secondaryColor, hsv)
        val highlightColor = hsvToArgb(
            alpha = 0xFF,
            h = hsv[0],
            s = (hsv[1] * 0.42f).coerceIn(0.20f, 0.46f),
            v = 1.0f,
        )
        val glowColor = (0x8A shl 24) or (primaryColor and 0x00FFFFFF)
        return DynamicColorPalette(
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            highlightColor = highlightColor,
            glowColor = glowColor,
        )
    }

    private fun resolveSeedColor(fallbackSeedColor: Int): Int {
        if (fallbackSeedColor == Notification.COLOR_DEFAULT || fallbackSeedColor == 0) {
            return DEFAULT_PRIMARY
        }
        val hsv = FloatArray(3)
        rgbToHsv(fallbackSeedColor, hsv)
        return if (hsv[1] < 0.16f || hsv[2] < 0.12f) {
            DEFAULT_PRIMARY
        } else {
            fallbackSeedColor or (0xFF shl 24)
        }
    }

    private fun boostToOledLuminous(argb: Int): Int {
        val hsv = FloatArray(3)
        rgbToHsv(argb, hsv)
        if (hsv[1] < 0.16f) {
            return DEFAULT_PRIMARY
        }
        return hsvToArgb(
            alpha = 0xFF,
            h = hsv[0],
            s = hsv[1].coerceIn(0.76f, 0.96f),
            v = hsv[2].coerceIn(0.92f, 1.0f),
        )
    }

    private fun minHueDistance(a: Float, b: Float): Float {
        val raw = abs(a - b) % 360f
        return minOf(raw, 360f - raw)
    }

    internal fun rgbToHsv(argb: Int, out: FloatArray) {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min

        var h = if (delta < 1e-5f) {
            0f
        } else {
            when (max) {
                r -> 60f * (((g - b) / delta) % 6f)
                g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }
        }
        if (h < 0f) h += 360f

        out[0] = h
        out[1] = if (max < 1e-5f) 0f else delta / max
        out[2] = max
    }

    internal fun hsvToArgb(alpha: Int, h: Float, s: Float, v: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)

        val c = value * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - c

        val r1: Float
        val g1: Float
        val b1: Float
        when ((hue / 60f).toInt().coerceIn(0, 5)) {
            0 -> {
                r1 = c
                g1 = x
                b1 = 0f
            }
            1 -> {
                r1 = x
                g1 = c
                b1 = 0f
            }
            2 -> {
                r1 = 0f
                g1 = c
                b1 = x
            }
            3 -> {
                r1 = 0f
                g1 = x
                b1 = c
            }
            4 -> {
                r1 = x
                g1 = 0f
                b1 = c
            }
            else -> {
                r1 = c
                g1 = 0f
                b1 = x
            }
        }
        return argbFromRgb(
            alpha = alpha,
            r = ((r1 + m) * 255f).roundToInt(),
            g = ((g1 + m) * 255f).roundToInt(),
            b = ((b1 + m) * 255f).roundToInt(),
        )
    }

    private fun argbFromRgb(alpha: Int = 0xFF, r: Int, g: Int, b: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
    }
}
