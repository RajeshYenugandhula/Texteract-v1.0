package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class PreprocessedPage(
    val normalizedBitmap: Bitmap, // Upright grayscale-contrasted A4-proportioned bitmap (1240 x 1754)
    val binaryMask: BooleanArray, // true = dark ink/line pixel, false = paper
    val width: Int,
    val height: Int,
    val sharpnessScore: Float,
    val contrastSpread: Float,
    val detectedAngleDeg: Float,
    val perspectiveApplied: Boolean
)

object ImagePreprocessor {
    const val TARGET_W = 1240
    const val TARGET_H = 1754 // Exact A4 ratio (1 : 1.4145)

    fun preprocess(raw: Bitmap): PreprocessedPage {
        // Step 1: Ensure portrait orientation if user photographed landscape sheet sideways?
        // Wait: only auto-rotate 90deg if aspect is strongly landscape (> 1.25), wait - a photo of an A4 page might be taken landscape with dark desk margins!
        // First detect paper quad in raw image if there is a dark background around a bright paper sheet.
        val working = resizeForAnalysis(raw, maxDim = 1800)
        val quadResult = detectAndWarpDocumentQuad(working)
        val deskewSource = quadResult.first
        val perspectiveApplied = quadResult.second

        // If still landscape without perspective warp, rotate -90 or check? Keep upright unless clearly wider than tall by 1.2x AND no desk background
        val uprightSource = if (!perspectiveApplied && deskewSource.width > deskewSource.height * 1.2f) {
            rotateBitmap(deskewSource, 90f)
        } else {
            deskewSource
        }

        // Step 2: Estimate fine skew angle using horizontal projection variance (-12..+12 deg)
        val coarseGray = toGrayscaleArray(uprightSource)
        val skewAngle = estimateSkewAngle(coarseGray, uprightSource.width, uprightSource.height)
        val rotated = if (abs(skewAngle) >= 0.4f) {
            rotateBitmap(uprightSource, -skewAngle)
        } else {
            uprightSource
        }

        // Step 3: Scale cleanly to TARGET_W x TARGET_H preserving aspect via white padding if needed
        val normalized = fitToTargetCanvas(rotated, TARGET_W, TARGET_H)

        // Step 4: Contrast enhancement + sharpness + adaptive thresholding
        val gray = toGrayscaleArray(normalized)
        val sharpness = computeLaplacianSharpness(gray, TARGET_W, TARGET_H)
        val contrastSpread = computeContrastSpread(gray)
        val enhanced = enhanceContrastGrayscale(gray)
        val enhancedBitmap = grayscaleToBitmap(enhanced, TARGET_W, TARGET_H)
        val binary = bradleyAdaptiveThreshold(enhanced, TARGET_W, TARGET_H, windowRatio = 26, t = 0.14f)
        despeckleIsolatedPixels(binary, TARGET_W, TARGET_H)

        if (working !== raw && working !== deskewSource && working !== uprightSource && working !== rotated) {
            working.recycle()
        }

        return PreprocessedPage(
            normalizedBitmap = enhancedBitmap,
            binaryMask = binary,
            width = TARGET_W,
            height = TARGET_H,
            sharpnessScore = sharpness,
            contrastSpread = contrastSpread,
            detectedAngleDeg = skewAngle,
            perspectiveApplied = perspectiveApplied
        )
    }

    private fun resizeForAnalysis(src: Bitmap, maxDim: Int): Bitmap {
        val largest = max(src.width, src.height)
        if (largest <= maxDim) return src
        val scale = maxDim.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            max(1, (src.width * scale).roundToInt()),
            max(1, (src.height * scale).roundToInt()),
            true
        )
    }

    /**
     * Detects bright rectangular paper sheet surrounded by darker background and applies 4-point
     * perspective transform (Matrix.setPolyToPoly) when confidence is high.
     */
    private fun detectAndWarpDocumentQuad(src: Bitmap): Pair<Bitmap, Boolean> {
        val sampleW = 240
        val sampleH = max(1, (sampleW.toFloat() * src.height / src.width).roundToInt())
        val small = Bitmap.createScaledBitmap(src, sampleW, sampleH, true)
        val gray = toGrayscaleArray(small)
        small.recycle()

        // Check border luminance vs center luminance. If borders are already bright paper, skip quad warp.
        var borderSum = 0L
        var borderCount = 0
        for (x in 0 until sampleW) {
            borderSum += gray[x] + gray[(sampleH - 1) * sampleW + x]
            borderCount += 2
        }
        for (y in 0 until sampleH) {
            borderSum += gray[y * sampleW] + gray[y * sampleW + (sampleW - 1)]
            borderCount += 2
        }
        val borderMean = borderSum.toFloat() / max(1, borderCount)

        var centerSum = 0L
        var centerCount = 0
        for (y in sampleH / 4 until (3 * sampleH) / 4) {
            for (x in sampleW / 4 until (3 * sampleW) / 4) {
                centerSum += gray[y * sampleW + x]
                centerCount++
            }
        }
        val centerMean = centerSum.toFloat() / max(1, centerCount)

        // Only warp if there's a distinct dark surround around a brighter document sheet
        if (centerMean - borderMean < 35f) {
            return src to false
        }

        val threshold = ((borderMean + centerMean) * 0.5f).roundToInt().coerceIn(60, 210)
        val mask = BooleanArray(gray.size) { gray[it] >= threshold }

        // Find extreme corners using (x+y), (x-y) projections of bright paper pixels
        var tlBest = Int.MAX_VALUE
        var trBest = Int.MIN_VALUE
        var brBest = Int.MIN_VALUE
        var blBest = Int.MAX_VALUE
        var tlPt: FloatArray? = null
        var trPt: FloatArray? = null
        var brPt: FloatArray? = null
        var blPt: FloatArray? = null
        var paperPixels = 0

        for (y in 2 until sampleH - 2) {
            for (x in 2 until sampleW - 2) {
                if (!mask[y * sampleW + x]) continue
                // Require 3x3 neighborhood support to ignore highlights on dark desk
                var neighbors = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (mask[(y + dy) * sampleW + (x + dx)]) neighbors++
                    }
                }
                if (neighbors < 7) continue
                paperPixels++
                val sum = x + y
                val diff = x - y
                if (sum < tlBest) { tlBest = sum; tlPt = floatArrayOf(x.toFloat(), y.toFloat()) }
                if (diff > trBest) { trBest = diff; trPt = floatArrayOf(x.toFloat(), y.toFloat()) }
                if (sum > brBest) { brBest = sum; brPt = floatArrayOf(x.toFloat(), y.toFloat()) }
                if (diff < blBest) { blBest = diff; blPt = floatArrayOf(x.toFloat(), y.toFloat()) }
            }
        }

        val coverage = paperPixels.toFloat() / (sampleW * sampleH)
        if (coverage !in 0.25f..0.93f || tlPt == null || trPt == null || brPt == null || blPt == null) {
            return src to false
        }

        val sx = src.width.toFloat() / sampleW
        val sy = src.height.toFloat() / sampleH
        val srcPts = floatArrayOf(
            tlPt[0] * sx, tlPt[1] * sy,
            trPt[0] * sx, trPt[1] * sy,
            brPt[0] * sx, brPt[1] * sy,
            blPt[0] * sx, blPt[1] * sy
        )
        val dstPts = floatArrayOf(
            0f, 0f,
            TARGET_W.toFloat(), 0f,
            TARGET_W.toFloat(), TARGET_H.toFloat(),
            0f, TARGET_H.toFloat()
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) return src to false

        val warped = Bitmap.createBitmap(TARGET_W, TARGET_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return warped to true
    }

    private fun estimateSkewAngle(gray: IntArray, w: Int, h: Int): Float {
        // Downsample 4x for fast projection variance sweep over -10..+10 deg
        val step = max(2, w / 300)
        val sw = w / step
        val sh = h / step
        val dark = BooleanArray(sw * sh)
        for (y in 0 until sh) {
            for (x in 0 until sw) {
                dark[y * sw + x] = gray[(y * step) * w + (x * step)] < 175
            }
        }

        var bestAngle = 0f
        var bestScore = -1.0
        val cx = sw * 0.5
        val cy = sh * 0.5

        var angle = -10.0f
        while (angle <= 10.0f) {
            val rad = Math.toRadians(angle.toDouble())
            val cosA = cos(rad)
            val sinA = sin(rad)
            val rowCounts = IntArray(sh)
            for (y in 0 until sh) {
                val dy = y - cy
                for (x in 0 until sw) {
                    if (!dark[y * sw + x]) continue
                    val ny = ((x - cx) * sinA + dy * cosA + cy).roundToInt()
                    if (ny in 0 until sh) rowCounts[ny]++
                }
            }
            var sumSq = 0.0
            for (c in rowCounts) {
                sumSq += c.toDouble() * c.toDouble()
            }
            if (sumSq > bestScore) {
                bestScore = sumSq
                bestAngle = angle
            }
            angle += 0.5f
        }
        return bestAngle
    }

    private fun rotateBitmap(src: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        val result = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val rad = Math.toRadians(degrees.toDouble())
        val cx = src.width / 2f
        val cy = src.height / 2f
        matrix.reset()
        matrix.postTranslate(-cx, -cy)
        matrix.postRotate(degrees)
        matrix.postTranslate(cx, cy)
        canvas.drawBitmap(src, matrix, paint)
        return result
    }

    private fun fitToTargetCanvas(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        if (src.width == targetW && src.height == targetH) return src
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val scale = min(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val dw = src.width * scale
        val dh = src.height * scale
        val dx = (targetW - dw) / 2f
        val dy = (targetH - dh) / 2f
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun toGrayscaleArray(bmp: Bitmap): IntArray {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = (77 * r + 150 * g + 29 * b) shr 8
        }
        return gray
    }

    private fun computeLaplacianSharpness(gray: IntArray, w: Int, h: Int): Float {
        // Sample central 60% of the page on a 2px stride
        val x0 = (w * 0.15f).roundToInt()
        val x1 = (w * 0.85f).roundToInt()
        val y0 = (h * 0.15f).roundToInt()
        val y1 = (h * 0.65f).roundToInt()
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in y0 + 2 until y1 - 2 step 2) {
            val row = y * w
            for (x in x0 + 2 until x1 - 2 step 2) {
                val lap = 4 * gray[row + x] -
                    gray[row + x - 2] - gray[row + x + 2] -
                    gray[(y - 2) * w + x] - gray[(y + 2) * w + x]
                sum += lap
                sumSq += lap.toDouble() * lap.toDouble()
                count++
            }
        }
        if (count == 0) return 0f
        val mean = sum / count
        return (sumSq / count - mean * mean).toFloat().coerceAtLeast(0f)
    }

    private fun computeContrastSpread(gray: IntArray): Float {
        val hist = IntArray(256)
        for (i in gray.indices step 4) {
            hist[gray[i].coerceIn(0, 255)]++
        }
        val total = hist.sum()
        val p5Target = (total * 0.05f).roundToInt()
        val p95Target = (total * 0.95f).roundToInt()
        var acc = 0
        var p5 = 0
        var p95 = 255
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= p5Target && p5 == 0) p5 = v
            if (acc >= p95Target) {
                p95 = v
                break
            }
        }
        return (p95 - p5).toFloat()
    }

    private fun enhanceContrastGrayscale(gray: IntArray): IntArray {
        val hist = IntArray(256)
        for (i in gray.indices step 4) hist[gray[i].coerceIn(0, 255)]++
        val total = hist.sum()
        val lowTarget = (total * 0.01f).roundToInt()
        val highTarget = (total * 0.96f).roundToInt()
        var acc = 0
        var low = 0
        var high = 255
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= lowTarget && low == 0) low = v
            if (acc >= highTarget) {
                high = v
                break
            }
        }
        val span = max(24, high - low)
        return IntArray(gray.size) { i ->
            (((gray[i] - low) * 255) / span).coerceIn(0, 255)
        }
    }

    private fun grayscaleToBitmap(gray: IntArray, w: Int, h: Int): Bitmap {
        val pixels = IntArray(gray.size) { i ->
            val v = gray[i].coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun bradleyAdaptiveThreshold(
        gray: IntArray,
        w: Int,
        h: Int,
        windowRatio: Int = 26,
        t: Float = 0.14f
    ): BooleanArray {
        val integral = LongArray(w * h)
        for (y in 0 until h) {
            var rowSum = 0L
            val rowOffset = y * w
            for (x in 0 until w) {
                rowSum += gray[rowOffset + x]
                integral[rowOffset + x] = if (y == 0) rowSum else integral[(y - 1) * w + x] + rowSum
            }
        }
        val s = max(12, w / windowRatio)
        val halfS = s / 2
        val out = BooleanArray(w * h)
        val factor = 1f - t
        for (y in 0 until h) {
            val y1 = max(0, y - halfS)
            val y2 = min(h - 1, y + halfS)
            for (x in 0 until w) {
                val x1 = max(0, x - halfS)
                val x2 = min(w - 1, x + halfS)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)
                var sum = integral[y2 * w + x2]
                if (x1 > 0) sum -= integral[y2 * w + (x1 - 1)]
                if (y1 > 0) sum -= integral[(y1 - 1) * w + x2]
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * w + (x1 - 1)]
                out[y * w + x] = (gray[y * w + x] * count) < (sum * factor) && gray[y * w + x] < 218
            }
        }
        return out
    }

    private fun despeckleIsolatedPixels(binary: BooleanArray, w: Int, h: Int) {
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                if (!binary[row + x]) continue
                var n = 0
                if (binary[row - w + x]) n++
                if (binary[row + w + x]) n++
                if (binary[row + x - 1]) n++
                if (binary[row + x + 1]) n++
                if (n == 0) binary[row + x] = false
            }
        }
    }
}
