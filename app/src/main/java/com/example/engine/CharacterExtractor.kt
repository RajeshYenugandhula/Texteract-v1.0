package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.ExtractedGlyph
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import com.example.model.TemplateBoxSpec
import com.example.model.TemplateSpec
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object CharacterExtractor {
    const val GLYPH_MASK_SIZE = 128

    fun extractPageGlyphs(
        preprocessed: PreprocessedPage,
        transform: TemplateGridTransform
    ): List<ExtractedGlyph> {
        val boxes = TemplateSpec.allCharacterBoxes.filter { it.pageIndex == transform.pageIndex }
        return boxes.map { box ->
            extractSingleBox(preprocessed, transform, box, sensitivityOffset = 0)
        }
    }

    fun extractSingleBox(
        preprocessed: PreprocessedPage,
        transform: TemplateGridTransform,
        box: TemplateBoxSpec,
        sensitivityOffset: Int = 0
    ): ExtractedGlyph {
        val img = preprocessed.normalizedBitmap
        val rect = transform.mapRectPx(
            box.xNorm, box.yNorm, box.wNorm, box.hNorm,
            img.width, img.height
        )
        val rx = rect[0]
        val ry = rect[1]
        val rw = rect[2]
        val rh = rect[3]

        val rawCell = Bitmap.createBitmap(img, rx, ry, rw, rh)

        // Inset inside borders to eliminate the printed outer frame
        val insetX = max(3, (rw * 0.08f).roundToInt())
        val insetY = max(3, (rh * 0.08f).roundToInt())
        val iw = max(8, rw - insetX * 2)
        val ih = max(8, rh - insetY * 2)

        val cellPixels = IntArray(iw * ih)
        rawCell.getPixels(cellPixels, 0, iw, insetX, insetY, iw, ih)
        val gray = IntArray(iw * ih) { i ->
            val c = cellPixels[i]
            (77 * ((c shr 16) and 0xFF) + 150 * ((c shr 8) and 0xFF) + 29 * (c and 0xFF)) shr 8
        }

        // Estimate local paper background luminance (80th percentile) so faint printed guides don't dominate
        val sorted = gray.sorted()
        val paperLum = sorted[(sorted.size * 0.80f).roundToInt().coerceIn(0, sorted.lastIndex)]
        // Dark ink threshold: distinctly darker than paper & printed light-gray guides
        val threshold = (paperLum - 52 + sensitivityOffset * 10).coerceIn(75, 225)
        val rawInk = BooleanArray(iw * ih) { gray[it] < threshold }

        // Connected component filtering to isolate handwritten glyph and suppress corner label + dotted guide line
        val cleaned = filterHandwritingComponents(rawInk, iw, ih)

        // Compute ink bounding box and metrics
        var minX = iw
        var maxX = -1
        var minY = ih
        var maxY = -1
        var inkCount = 0
        for (y in 0 until ih) {
            for (x in 0 until iw) {
                if (cleaned[y * iw + x]) {
                    inkCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val inkRatio = inkCount.toFloat() / max(1, iw * ih)
        val emptyMask = ByteArray(GLYPH_MASK_SIZE * GLYPH_MASK_SIZE)
        if (inkCount < 14 || maxX < minX || maxY < minY) {
            return ExtractedGlyph(
                id = box.id,
                boxSpec = box,
                assignedChar = box.character,
                category = box.category,
                isEssential = box.isEssential,
                rawCellBitmap = rawCell,
                cleanGlyphBitmap = maskToPreviewBitmap(emptyMask, GLYPH_MASK_SIZE),
                binaryMask = emptyMask,
                inkRatio = 0f,
                baselineNormalized = 0.80f,
                slantDeg = 0f,
                status = GlyphStatus.MISSING,
                issueNote = "No handwritten stroke detected inside '${box.character}' box."
            )
        }

        // Check quality: touches cropped inset edge heavily or extremely sparse/fragmented
        val touchesEdge = (minX <= 0 || maxX >= iw - 1 || minY <= 0 || maxY >= ih - 1)
        val bboxW = maxX - minX + 1
        val bboxH = maxY - minY + 1

        // Normalize into 128x128 mask preserving aspect ratio (fit inside 96x96 padded core so contours never touch edges)
        val normalizedMask = normalizeToMask(
            src = cleaned,
            srcW = iw,
            minX = minX,
            minY = minY,
            bboxW = bboxW,
            bboxH = bboxH,
            outSize = GLYPH_MASK_SIZE
        )

        // Record vertical baseline position inside the original cell (dotted baseline sits around ~0.82 of box height)
        val baselineNormalized = (maxY + insetY).toFloat() / max(1, rh)
        val slantDeg = estimateComponentSlant(cleaned, iw, ih)

        var status = GlyphStatus.DETECTED
        var note: String? = null
        if (inkRatio < 0.008f || (bboxW <= 3 && bboxH <= 3)) {
            status = GlyphStatus.UNCLEAR
            note = "Stroke is very faint or tiny for '${box.character}'. Adjust sensitivity or re-upload."
        } else if (touchesEdge && inkRatio > 0.35f) {
            status = GlyphStatus.UNCLEAR
            note = "Ink touches the border of '${box.character}'. Verify no border artifact was included."
        }

        return ExtractedGlyph(
            id = box.id,
            boxSpec = box,
            assignedChar = box.character,
            category = box.category,
            isEssential = box.isEssential,
            rawCellBitmap = rawCell,
            cleanGlyphBitmap = maskToPreviewBitmap(normalizedMask, GLYPH_MASK_SIZE),
            binaryMask = normalizedMask,
            inkRatio = inkRatio,
            baselineNormalized = baselineNormalized,
            slantDeg = slantDeg,
            status = status,
            issueNote = note,
            sensitivityOffset = sensitivityOffset
        )
    }

    private fun filterHandwritingComponents(rawInk: BooleanArray, w: Int, h: Int): BooleanArray {
        val labels = IntArray(w * h)
        var currentLabel = 0
        val queue = IntArray(w * h)

        data class CompStats(
            val label: Int,
            var count: Int = 0,
            var minX: Int = Int.MAX_VALUE,
            var maxX: Int = Int.MIN_VALUE,
            var minY: Int = Int.MAX_VALUE,
            var maxY: Int = Int.MIN_VALUE
        )

        val statsList = mutableListOf<CompStats>()

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                if (!rawInk[idx] || labels[idx] != 0) continue
                currentLabel++
                val stats = CompStats(currentLabel)
                var head = 0
                var tail = 0
                queue[tail++] = idx
                labels[idx] = currentLabel

                while (head < tail) {
                    val p = queue[head++]
                    val px = p % w
                    val py = p / w
                    stats.count++
                    if (px < stats.minX) stats.minX = px
                    if (px > stats.maxX) stats.maxX = px
                    if (py < stats.minY) stats.minY = py
                    if (py > stats.maxY) stats.maxY = py

                    for (dy in -1..1) {
                        val ny = py + dy
                        if (ny !in 0 until h) continue
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = px + dx
                            if (nx !in 0 until w) continue
                            val nIdx = ny * w + nx
                            if (rawInk[nIdx] && labels[nIdx] == 0) {
                                labels[nIdx] = currentLabel
                                queue[tail++] = nIdx
                            }
                        }
                    }
                }
                statsList.add(stats)
            }
        }

        val maxCompArea = statsList.maxOfOrNull { it.count } ?: 0
        val keepLabels = HashSet<Int>()

        for (s in statsList) {
            val cw = s.maxX - s.minX + 1
            val ch = s.maxY - s.minY + 1

            // Skip tiny isolated noise speckles
            if (s.count < 6) continue

            // Skip dotted baseline dashes (small flat blobs in bottom 70%-92% band)
            val isDottedGuideDash = s.minY > h * 0.68f && s.maxY < h * 0.94f &&
                ch <= max(3, (h * 0.06f).roundToInt()) && cw <= max(7, (w * 0.14f).roundToInt()) &&
                s.count < max(16, maxCompArea / 6)
            if (isDottedGuideDash) continue

            // Skip small printed character label strictly confined to top-left corner
            val inTopLeftLabelZone = s.maxX < w * 0.30f && s.maxY < h * 0.32f
            val isSmallPrintedLabel = inTopLeftLabelZone &&
                ch < h * 0.25f && cw < w * 0.24f &&
                (maxCompArea > s.count * 2 || s.count < 35)
            if (isSmallPrintedLabel) continue

            keepLabels.add(s.label)
        }

        return BooleanArray(w * h) { i -> labels[i] in keepLabels }
    }

    private fun normalizeToMask(
        src: BooleanArray,
        srcW: Int,
        minX: Int,
        minY: Int,
        bboxW: Int,
        bboxH: Int,
        outSize: Int
    ): ByteArray {
        val out = ByteArray(outSize * outSize)
        val targetInner = (outSize * 0.78f) // leave 11% clean margin all around
        val scale = min(targetInner / max(1, bboxW), targetInner / max(1, bboxH))
        val scaledW = max(1f, bboxW * scale)
        val scaledH = max(1f, bboxH * scale)
        val offsetX = (outSize - scaledW) / 2f
        val offsetY = (outSize - scaledH) / 2f

        for (oy in 0 until outSize) {
            val syFloat = (oy - offsetY) / scale + minY
            val sy0 = syFloat.toInt()
            if (sy0 < minY || sy0 > minY + bboxH - 1) continue
            for (ox in 0 until outSize) {
                val sxFloat = (ox - offsetX) / scale + minX
                val sx0 = sxFloat.toInt()
                if (sx0 < minX || sx0 > minX + bboxW - 1) continue
                // Nearest/2x2 check for crisp continuity
                if (src[sy0 * srcW + sx0]) {
                    out[oy * outSize + ox] = 1
                }
            }
        }
        return out
    }

    private fun maskToPreviewBitmap(mask: ByteArray, size: Int): Bitmap {
        val pixels = IntArray(size * size) { i ->
            if (mask[i] != 0.toByte()) Color.WHITE else Color.TRANSPARENT
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun estimateComponentSlant(mask: BooleanArray, w: Int, h: Int): Float {
        // Central moments mu11 / mu02 give principal axis slant angle
        var count = 0.0
        var sumX = 0.0
        var sumY = 0.0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (mask[y * w + x]) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }
        if (count < 15) return 0f
        val mx = sumX / count
        val my = sumY / count
        var mu11 = 0.0
        var mu02 = 0.0
        for (y in 0 until h) {
            val dy = y - my
            for (x in 0 until w) {
                if (mask[y * w + x]) {
                    mu11 += (x - mx) * dy
                    mu02 += dy * dy
                }
            }
        }
        if (mu02 < 1.0) return 0f
        val deg = Math.toDegrees(atan2(-mu11, mu02)).toFloat()
        return deg.coerceIn(-25f, 25f)
    }

    /**
     * Analyzes the 3 natural handwriting sentences on Page 2 to measure height, slant,
     * baseline consistency, word spacing, and stroke thickness.
     */
    fun analyzeNaturalSentences(
        page2Preprocessed: PreprocessedPage?,
        page2Transform: TemplateGridTransform?
    ): NaturalWritingMetrics {
        if (page2Preprocessed == null || page2Transform == null) {
            return NaturalWritingMetrics(
                analyzedSentencesCount = 0,
                avgLetterHeightRatio = 0.48f,
                slantAngleDeg = 0f,
                baselineJitterRatio = 0.03f,
                wordSpacingRatio = 0.38f,
                avgStrokeWidthPx = 2.6f,
                consistencyScore = 0f,
                summaryNote = "Page 2 natural sentence samples not yet analyzed; using balanced default spacing."
            )
        }

        val img = page2Preprocessed.normalizedBitmap
        val heights = mutableListOf<Float>()
        val baselines = mutableListOf<Float>()
        val slants = mutableListOf<Float>()
        val wordGaps = mutableListOf<Float>()
        var totalInkPx = 0
        var totalPerimeterPx = 0
        var populatedSentences = 0

        for (box in TemplateSpec.sentenceBoxes) {
            val rect = page2Transform.mapRectPx(box.xNorm, box.yNorm, box.wNorm, box.hNorm, img.width, img.height)
            val insetX = max(6, (rect[2] * 0.015f).roundToInt())
            val insetY = max(6, (rect[3] * 0.12f).roundToInt())
            val iw = max(20, rect[2] - insetX * 2)
            val ih = max(12, rect[3] - insetY * 2)

            val pixels = IntArray(iw * ih)
            img.getPixels(pixels, 0, iw, rect[0] + insetX, rect[1] + insetY, iw, ih)
            val ink = BooleanArray(iw * ih) { i ->
                val c = pixels[i]
                val lum = (77 * ((c shr 16) and 0xFF) + 150 * ((c shr 8) and 0xFF) + 29 * (c and 0xFF)) shr 8
                lum < 155
            }

            // Collect vertical column ink projections to find character/word segments
            val colHasInk = BooleanArray(iw)
            var sentenceInk = 0
            for (x in 0 until iw) {
                for (y in 0 until ih) {
                    if (ink[y * iw + x]) {
                        colHasInk[x] = true
                        sentenceInk++
                        // Check boundary pixel for stroke width estimation
                        val isEdge = x == 0 || x == iw - 1 || y == 0 || y == ih - 1 ||
                            !ink[y * iw + x - 1] || !ink[y * iw + x + 1] ||
                            !ink[(y - 1) * iw + x] || !ink[(y + 1) * iw + x]
                        if (isEdge) totalPerimeterPx++
                    }
                }
            }
            totalInkPx += sentenceInk
            if (sentenceInk < 120) continue
            populatedSentences++

            // Segment horizontal runs of ink
            var inRun = false
            var runStart = 0
            var prevRunEnd = -1
            for (x in 0 until iw) {
                if (colHasInk[x] && !inRun) {
                    inRun = true
                    runStart = x
                    if (prevRunEnd >= 0) {
                        val gap = runStart - prevRunEnd
                        if (gap > ih * 0.25f && gap < ih * 2.2f) {
                            wordGaps.add(gap.toFloat() / ih)
                        }
                    }
                } else if (!colHasInk[x] && inRun) {
                    inRun = false
                    val runEnd = x - 1
                    prevRunEnd = runEnd
                    if (runEnd - runStart >= 3) {
                        var minY = ih
                        var maxY = -1
                        for (rx in runStart..runEnd) {
                            for (ry in 0 until ih) {
                                if (ink[ry * iw + rx]) {
                                    if (ry < minY) minY = ry
                                    if (ry > maxY) maxY = ry
                                }
                            }
                        }
                        if (maxY > minY) {
                            heights.add((maxY - minY).toFloat() / ih)
                            baselines.add(maxY.toFloat() / ih)
                        }
                    }
                }
            }
            slants.add(estimateComponentSlant(ink, iw, ih))
        }

        if (populatedSentences == 0 || heights.isEmpty()) {
            return NaturalWritingMetrics(
                analyzedSentencesCount = 0,
                avgLetterHeightRatio = 0.48f,
                slantAngleDeg = 0f,
                baselineJitterRatio = 0.03f,
                wordSpacingRatio = 0.38f,
                avgStrokeWidthPx = 2.6f,
                consistencyScore = 0f,
                summaryNote = "Natural sentence boxes on Page 2 were empty; using standard character metrics."
            )
        }

        val avgHeight = heights.average().toFloat().coerceIn(0.25f, 0.85f)
        val avgSlant = slants.average().toFloat().coerceIn(-18f, 18f)
        val meanBaseline = baselines.average().toFloat()
        val jitter = sqrt(baselines.map { (it - meanBaseline) * (it - meanBaseline) }.average()).toFloat()
        val avgWordGap = if (wordGaps.isNotEmpty()) wordGaps.average().toFloat().coerceIn(0.24f, 0.70f) else 0.38f
        val strokeWidth = if (totalPerimeterPx > 0) (2f * totalInkPx / totalPerimeterPx).coerceIn(1.5f, 8f) else 2.6f
        val consistency = (1f - (jitter * 6f)).coerceIn(0.35f, 0.98f)

        val slantDesc = when {
            avgSlant > 3f -> "right-slanted (${"%.1f".format(avgSlant)}°)"
            avgSlant < -3f -> "left-slanted (${"%.1f".format(abs(avgSlant))}°)"
            else -> "upright (${"%.1f".format(avgSlant)}°)"
        }

        return NaturalWritingMetrics(
            analyzedSentencesCount = populatedSentences,
            avgLetterHeightRatio = avgHeight,
            slantAngleDeg = avgSlant,
            baselineJitterRatio = jitter,
            wordSpacingRatio = avgWordGap,
            avgStrokeWidthPx = strokeWidth,
            consistencyScore = consistency,
            summaryNote = "Analyzed $populatedSentences/3 sentence lines: $slantDesc style, ${(consistency * 100).roundToInt()}% baseline consistency."
        )
    }
}
