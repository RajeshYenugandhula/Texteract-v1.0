package com.example

import com.example.engine.FontValidator
import com.example.engine.GlyphVectorizer
import com.example.engine.ImagePreprocessor
import com.example.engine.TrueTypeFontBuilder
import com.example.model.GlyphCategory
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import com.example.model.TemplateSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * Pure JVM unit tests for Texteract's template geometry, adaptive thresholding,
 * contour vectorization, and binary TrueType (.ttf) SFNT compiler.
 */
class TexteractCoreUnitTest {

    @Test
    fun `template spec contains all 90 expected characters and 3 sentences`() {
        val boxes = TemplateSpec.allCharacterBoxes
        assertEquals(26, boxes.count { it.category == GlyphCategory.UPPERCASE })
        assertEquals(26, boxes.count { it.category == GlyphCategory.LOWERCASE })
        assertEquals(10, boxes.count { it.category == GlyphCategory.NUMBERS })
        assertEquals(28, boxes.count { it.category == GlyphCategory.SYMBOLS })
        assertEquals(90, boxes.size)
        assertEquals(3, TemplateSpec.sentenceBoxes.size)
        for (b in boxes) {
            assertTrue(b.xNorm in 0f..1f)
            assertTrue(b.yNorm in 0f..1f)
            assertTrue(b.wNorm > 0f && b.hNorm > 0f)
        }
    }

    @Test
    fun `vectorizes glyph with outer contour and inner hole in proper TTF winding`() {
        val size = 128
        val mask = ByteArray(size * size)
        for (y in 20..108) {
            for (x in 20..108) {
                val inHole = x in 42..86 && y in 42..86
                if (!inHole) mask[y * size + x] = 1
            }
        }
        val contours = GlyphVectorizer.vectorizeMask(mask, size)
        assertEquals(2, contours.size)

        val areas = contours.map { c ->
            var sum = 0f
            val pts = c.points
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                sum += a.x * b.y - b.x * a.y
            }
            sum * 0.5f
        }.sorted()

        assertTrue("Outer contour should be CW (negative area), got ${areas[0]}", areas[0] < -1000f)
        assertTrue("Inner hole should be CCW (positive area), got ${areas[1]}", areas[1] > 500f)
    }

    @Test
    fun `adaptive threshold extracts dark strokes cleanly`() {
        val w = 120
        val h = 120
        val gray = IntArray(w * h) { 242 }
        for (y in 30..90) {
            for (x in 55..65) {
                gray[y * w + x] = 28
            }
        }
        val binary = ImagePreprocessor.bradleyAdaptiveThreshold(gray, w, h)
        assertTrue(binary[60 * w + 60])
        assertTrue(!binary[10 * w + 10])
    }

    @Test
    fun `builds and validates genuine SFNT TrueType font binary for all 90 glyphs`() {
        val size = 128
        val sampleMask = ByteArray(size * size)
        for (y in 22..106) {
            for (x in 30..98) {
                if (x in 30..44 || x in 84..98 || y in 22..36) {
                    sampleMask[y * size + x] = 1
                }
            }
        }

        val inputs = TemplateSpec.allCharacterBoxes.map { spec ->
            TrueTypeFontBuilder.GlyphBuildInput(
                assignedChar = spec.character,
                category = spec.category,
                binaryMask = sampleMask,
                maskSize = size,
                inkRatio = 0.25f,
                baselineNormalized = 0.82f,
                status = GlyphStatus.DETECTED,
                isFlagged = false
            )
        }
        val metrics = NaturalWritingMetrics(
            analyzedSentencesCount = 3,
            avgLetterHeightRatio = 0.50f,
            slantAngleDeg = 4.2f,
            baselineJitterRatio = 0.02f,
            wordSpacingRatio = 0.36f,
            avgStrokeWidthPx = 3.1f,
            consistencyScore = 0.88f,
            summaryNote = "Test metrics"
        )

        val built = TrueTypeFontBuilder.buildTtfFromInputs("Texteract Custom", inputs, metrics)
        assertTrue(built.ttfBytes.size > 4000)

        // Verify SFNT whole-file checksum invariant: sum of all uint32 words == 0xB1B0AFBA
        val buf = ByteBuffer.wrap(built.ttfBytes)
        assertEquals(0x00010000, buf.getInt())
        buf.position(0)
        var sum = 0L
        while (buf.remaining() >= 4) {
            sum = (sum + (buf.int.toLong() and 0xFFFFFFFFL)) and 0xFFFFFFFFL
        }
        assertEquals(0xB1B0AFBAL, sum)

        val tmpFile = File.createTempFile("texteract_core_", ".ttf")
        tmpFile.writeBytes(built.ttfBytes)
        val report = FontValidator.validate(built, tmpFile, verifyWithAndroidTypeface = false)
        tmpFile.delete()

        assertTrue("Expected valid font report, got errors=${report.errors}", report.isValid)
        assertTrue(report.sfntChecksPassed)
        assertEquals(90, report.generatedGlyphsCount)
        assertEquals(0, report.missingCharacters.size)
        assertEquals(0, report.invalidContours.size)
    }
}
