package com.example.engine

import com.example.model.ScanQualityReport
import com.example.model.TemplatePageRole
import com.example.model.TemplateSpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class TemplateGridTransform(
    val pageIndex: Int, // 0 = Page 1, 1 = Page 2
    val scaleX: Float,
    val scaleY: Float,
    val offsetX: Float, // in normalized [0..1] units of TARGET_W
    val offsetY: Float  // in normalized [0..1] units of TARGET_H
) {
    fun mapRectPx(
        xNorm: Float,
        yNorm: Float,
        wNorm: Float,
        hNorm: Float,
        imgW: Int,
        imgH: Int
    ): IntArray {
        val x0 = ((xNorm * scaleX + offsetX) * imgW).roundToInt().coerceIn(0, imgW - 2)
        val y0 = ((yNorm * scaleY + offsetY) * imgH).roundToInt().coerceIn(0, imgH - 2)
        val x1 = (((xNorm + wNorm) * scaleX + offsetX) * imgW).roundToInt().coerceIn(x0 + 2, imgW)
        val y1 = (((yNorm + hNorm) * scaleY + offsetY) * imgH).roundToInt().coerceIn(y0 + 2, imgH)
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }
}

data class TemplateDetectionResult(
    val qualityReport: ScanQualityReport,
    val transform: TemplateGridTransform?
)

object TemplateDetector {

    // Expected horizontal grid line Y positions (top-down normalized) for Page 1 & Page 2
    private val page1HorizontalLinesNorm = listOf(
        0.1583f, 0.2020f, 0.2458f, // Uppercase top, mid, bottom
        0.2846f, 0.3284f, 0.3722f  // Lowercase top, mid, bottom
    )
    private val page1VerticalColsNorm = (0 until 13).flatMap { col ->
        val x0 = (36.85039f + col * 40.448215f) / TemplateSpec.PAGE_WIDTH_PT
        val x1 = x0 + 36.19624f / TemplateSpec.PAGE_WIDTH_PT
        listOf(x0, x1)
    }

    private val page2HorizontalLinesNorm = listOf(
        0.1583f, 0.2055f, // Numbers top, bottom
        0.2358f, 0.2796f, 0.3234f, 0.3672f, 0.4110f, 0.4547f, 0.4985f, // Symbols 6 rows
        0.5673f, 0.6347f, 0.6717f, 0.7391f, 0.7761f, 0.8434f // 3 sentence boxes
    )
    private val page2VerticalColsNorm = (0 until 10).flatMap { col ->
        val x0 = (36.85039f + col * 52.58268f) / TemplateSpec.PAGE_WIDTH_PT
        val x1 = x0 + 48.33071f / TemplateSpec.PAGE_WIDTH_PT
        listOf(x0, x1)
    }

    fun detect(
        preprocessed: PreprocessedPage,
        requestedRole: TemplatePageRole
    ): TemplateDetectionResult {
        val w = preprocessed.width
        val h = preprocessed.height
        val warnings = mutableListOf<String>()

        if (preprocessed.contrastSpread < 24f) {
            return TemplateDetectionResult(
                qualityReport = ScanQualityReport(
                    sharpnessScore = preprocessed.sharpnessScore,
                    contrastSpread = preprocessed.contrastSpread,
                    detectedAngleDeg = preprocessed.detectedAngleDeg,
                    perspectiveApplied = preprocessed.perspectiveApplied,
                    layoutConfidence = 0f,
                    detectedPageIndex = null,
                    isAcceptable = false,
                    blockingError = "The uploaded image has almost no contrast or looks blank. Please upload a clear scan or photo of the completed template."
                ),
                transform = null
            )
        }

        if (preprocessed.sharpnessScore < 16f) {
            return TemplateDetectionResult(
                qualityReport = ScanQualityReport(
                    sharpnessScore = preprocessed.sharpnessScore,
                    contrastSpread = preprocessed.contrastSpread,
                    detectedAngleDeg = preprocessed.detectedAngleDeg,
                    perspectiveApplied = preprocessed.perspectiveApplied,
                    layoutConfidence = 0f,
                    detectedPageIndex = null,
                    isAcceptable = false,
                    blockingError = "This image appears too blurry or out of focus to extract crisp glyph outlines. Please upload a sharper photo or higher-resolution scan."
                ),
                transform = null
            )
        }

        if (preprocessed.sharpnessScore < 42f) {
            warnings.add("Image sharpness is slightly soft; inspect extracted characters carefully.")
        }
        if (abs(preprocessed.detectedAngleDeg) >= 2.5f) {
            warnings.add("Auto-rotated ${"%.1f".format(preprocessed.detectedAngleDeg)}° to straighten page.")
        }
        if (preprocessed.perspectiveApplied) {
            warnings.add("Applied automatic page boundary perspective correction.")
        }

        // Compute horizontal & vertical dark-pixel density profiles across the content area (x: 5%..95%, y: 12%..88%)
        val hProfile = computeHorizontalLineProfile(preprocessed.binaryMask, w, h)
        val vProfile = computeVerticalLineProfile(preprocessed.binaryMask, w, h)

        val p1Fit = fitPageGrid(hProfile, vProfile, page1HorizontalLinesNorm, page1VerticalColsNorm, pageIndex = 0)
        val p2Fit = fitPageGrid(hProfile, vProfile, page2HorizontalLinesNorm, page2VerticalColsNorm, pageIndex = 1)

        val chosen = when (requestedRole) {
            TemplatePageRole.PAGE_1 -> p1Fit
            TemplatePageRole.PAGE_2 -> p2Fit
            TemplatePageRole.AUTO -> if (p1Fit.second >= p2Fit.second) p1Fit else p2Fit
        }

        val confidence = chosen.second
        val chosenTransform = chosen.first

        // Warn if user forced one page but the other matched far stronger
        if (requestedRole == TemplatePageRole.PAGE_1 && p2Fit.second > p1Fit.second + 0.12f) {
            warnings.add("This scan resembles Page 2 more than Page 1; verify the assigned page role.")
        } else if (requestedRole == TemplatePageRole.PAGE_2 && p1Fit.second > p2Fit.second + 0.12f) {
            warnings.add("This scan resembles Page 1 more than Page 2; verify the assigned page role.")
        }

        if (confidence < 0.20f) {
            return TemplateDetectionResult(
                qualityReport = ScanQualityReport(
                    sharpnessScore = preprocessed.sharpnessScore,
                    contrastSpread = preprocessed.contrastSpread,
                    detectedAngleDeg = preprocessed.detectedAngleDeg,
                    perspectiveApplied = preprocessed.perspectiveApplied,
                    layoutConfidence = confidence,
                    detectedPageIndex = null,
                    isAcceptable = false,
                    warnings = warnings,
                    blockingError = "We couldn't detect the Texteract template boxes on this image. Make sure the entire page with all box borders is visible and well-lit."
                ),
                transform = null
            )
        }

        return TemplateDetectionResult(
            qualityReport = ScanQualityReport(
                sharpnessScore = preprocessed.sharpnessScore,
                contrastSpread = preprocessed.contrastSpread,
                detectedAngleDeg = preprocessed.detectedAngleDeg,
                perspectiveApplied = preprocessed.perspectiveApplied,
                layoutConfidence = confidence,
                detectedPageIndex = chosenTransform.pageIndex,
                isAcceptable = true,
                warnings = warnings
            ),
            transform = chosenTransform
        )
    }

    private fun computeHorizontalLineProfile(binary: BooleanArray, w: Int, h: Int): FloatArray {
        val x0 = (w * 0.05f).roundToInt()
        val x1 = (w * 0.95f).roundToInt()
        val span = max(1, x1 - x0).toFloat()
        val profile = FloatArray(h)
        for (y in 0 until h) {
            var count = 0
            val row = y * w
            for (x in x0 until x1) {
                if (binary[row + x]) count++
            }
            profile[y] = count / span
        }
        return profile
    }

    private fun computeVerticalLineProfile(binary: BooleanArray, w: Int, h: Int): FloatArray {
        val y0 = (h * 0.14f).roundToInt()
        val y1 = (h * 0.62f).roundToInt()
        val span = max(1, y1 - y0).toFloat()
        val profile = FloatArray(w)
        for (x in 0 until w) {
            var count = 0
            for (y in y0 until y1) {
                if (binary[y * w + x]) count++
            }
            profile[x] = count / span
        }
        return profile
    }

    private fun fitPageGrid(
        hProfile: FloatArray,
        vProfile: FloatArray,
        expectedH: List<Float>,
        expectedV: List<Float>,
        pageIndex: Int
    ): Pair<TemplateGridTransform, Float> {
        val h = hProfile.size
        val w = vProfile.size

        // Coarse-to-fine search over scale [0.90..1.10] and offset [-0.06..+0.06]
        var bestScaleY = 1.0f
        var bestOffsetY = 0.0f
        var bestYScore = -1f

        var sy = 0.90f
        while (sy <= 1.10f) {
            var oy = -0.06f
            while (oy <= 0.06f) {
                var score = 0f
                for (yn in expectedH) {
                    val yPx = ((yn * sy + oy) * h).roundToInt()
                    score += maxInWindow(hProfile, yPx, radius = 3)
                }
                val avg = score / expectedH.size
                if (avg > bestYScore) {
                    bestYScore = avg
                    bestScaleY = sy
                    bestOffsetY = oy
                }
                oy += 0.005f
            }
            sy += 0.01f
        }

        // Fine refine Y
        val fineSyStart = bestScaleY - 0.012f
        val fineSyEnd = bestScaleY + 0.012f
        val fineOyStart = bestOffsetY - 0.006f
        val fineOyEnd = bestOffsetY + 0.006f
        sy = fineSyStart
        while (sy <= fineSyEnd) {
            var oy = fineOyStart
            while (oy <= fineOyEnd) {
                var score = 0f
                for (yn in expectedH) {
                    val yPx = ((yn * sy + oy) * h).roundToInt()
                    score += maxInWindow(hProfile, yPx, radius = 2)
                }
                val avg = score / expectedH.size
                if (avg > bestYScore) {
                    bestYScore = avg
                    bestScaleY = sy
                    bestOffsetY = oy
                }
                oy += 0.0015f
            }
            sy += 0.003f
        }

        var bestScaleX = bestScaleY // initial guess matches Y scale
        var bestOffsetX = 0.0f
        var bestXScore = -1f

        var sx = (bestScaleY - 0.06f).coerceAtLeast(0.88f)
        val sxEnd = (bestScaleY + 0.06f).coerceAtMost(1.12f)
        while (sx <= sxEnd) {
            var ox = -0.06f
            while (ox <= 0.06f) {
                var score = 0f
                for (xn in expectedV) {
                    val xPx = ((xn * sx + ox) * w).roundToInt()
                    score += maxInWindow(vProfile, xPx, radius = 2)
                }
                val avg = score / expectedV.size
                if (avg > bestXScore) {
                    bestXScore = avg
                    bestScaleX = sx
                    bestOffsetX = ox
                }
                ox += 0.003f
            }
            sx += 0.008f
        }

        // Combined confidence: strong horizontal borders (often 0.40..0.85 line density) + vertical column lines
        val confidence = ((bestYScore * 0.65f + bestXScore * 0.35f) * 1.6f).coerceIn(0f, 1f)
        return TemplateGridTransform(
            pageIndex = pageIndex,
            scaleX = bestScaleX,
            scaleY = bestScaleY,
            offsetX = bestOffsetX,
            offsetY = bestOffsetY
        ) to confidence
    }

    private fun maxInWindow(profile: FloatArray, center: Int, radius: Int): Float {
        var best = 0f
        val from = max(0, center - radius)
        val to = min(profile.size - 1, center + radius)
        for (i in from..to) {
            if (profile[i] > best) best = profile[i]
        }
        return best
    }
}
