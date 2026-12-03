package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.example.engine.CharacterExtractor
import com.example.engine.FontValidator
import com.example.engine.GlyphVectorizer
import com.example.engine.ImagePreprocessor
import com.example.engine.TemplateDetector
import com.example.engine.TrueTypeFontBuilder
import com.example.model.GlyphCategory
import com.example.model.GlyphStatus
import com.example.model.TemplatePageRole
import com.example.model.TemplateSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TexteractPipelineTest {

    @Test
    fun `template spec covers all 90 expected characters and 3 sentences`() {
        val boxes = TemplateSpec.allCharacterBoxes
        assertEquals(26, boxes.count { it.category == GlyphCategory.UPPERCASE })
        assertEquals(26, boxes.count { it.category == GlyphCategory.LOWERCASE })
        assertEquals(10, boxes.count { it.category == GlyphCategory.NUMBERS })
        assertEquals(28, boxes.count { it.category == GlyphCategory.SYMBOLS })
        assertEquals(90, boxes.size)
        assertEquals(3, TemplateSpec.sentenceBoxes.size)
    }

    @Test
    fun `bundled pdf asset exists and is readable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(TemplateSpec.PDF_ASSET_NAME).use { it.readBytes() }
        assertTrue(bytes.size > 10_000)
        assertEquals("%PDF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
    }

    @Test
    fun `vectorizes glyph mask and builds valid SFNT TrueType TTF file`() {
        val mask = ByteArray(128 * 128)
        // Draw a thick 'O' ring (outer box with inner hole)
        for (y in 20..108) {
            for (x in 24..104) {
                val inOuter = x in 24..104 && y in 20..108
                val inInner = x in 44..84 && y in 40..88
                if (inOuter && !inInner) {
                    mask[y * 128 + x] = 1
                }
            }
        }
        val contours = GlyphVectorizer.vectorizeMask(mask, 128)
        assertEquals(2, contours.size) // 1 outer + 1 hole

        val page1Bitmap = renderSyntheticTemplatePage(pageIndex = 0, skipChars = emptySet())
        val pre1 = ImagePreprocessor.preprocess(page1Bitmap)
        val det1 = TemplateDetector.detect(pre1, TemplatePageRole.AUTO)
        assertTrue("Page 1 detection failed: ${det1.qualityReport.blockingError}", det1.qualityReport.isAcceptable)
        assertEquals(0, det1.qualityReport.detectedPageIndex)
        val glyphs1 = CharacterExtractor.extractPageGlyphs(pre1, det1.transform!!)
        assertTrue(glyphs1.count { it.status == GlyphStatus.DETECTED } >= 45)

        val page2Bitmap = renderSyntheticTemplatePage(pageIndex = 1, skipChars = emptySet())
        val pre2 = ImagePreprocessor.preprocess(page2Bitmap)
        val det2 = TemplateDetector.detect(pre2, TemplatePageRole.AUTO)
        assertTrue("Page 2 detection failed: ${det2.qualityReport.blockingError}", det2.qualityReport.isAcceptable)
        assertEquals(1, det2.qualityReport.detectedPageIndex)
        val glyphs2 = CharacterExtractor.extractPageGlyphs(pre2, det2.transform!!)
        val metrics = CharacterExtractor.analyzeNaturalSentences(pre2, det2.transform)
        assertTrue(metrics.analyzedSentencesCount > 0)

        val built = TrueTypeFontBuilder.buildTtf("Texteract Test", glyphs1 + glyphs2, metrics)
        assertTrue(built.ttfBytes.size > 1000)

        // Verify SFNT whole-file checksum invariant: sum of all uint32 words == 0xB1B0AFBA
        val buf = ByteBuffer.wrap(built.ttfBytes)
        var sum = 0L
        while (buf.remaining() >= 4) {
            sum = (sum + (buf.int.toLong() and 0xFFFFFFFFL)) and 0xFFFFFFFFL
        }
        assertEquals(0xB1B0AFBAL, sum)

        val tmpFile = File.createTempFile("texteract_unit_", ".ttf")
        tmpFile.writeBytes(built.ttfBytes)
        val report = FontValidator.validate(built, tmpFile, verifyWithAndroidTypeface = false)
        tmpFile.delete()
        assertTrue("Validation errors: ${report.errors}", report.isValid)
        assertTrue(report.sfntChecksPassed)
        assertTrue(report.generatedGlyphsCount >= 60)
    }

    @Test
    fun `partially completed template identifies missing glyphs accurately`() {
        val skipped = setOf('G', 'Q', 'z')
        val page1 = renderSyntheticTemplatePage(pageIndex = 0, skipChars = skipped)
        val pre = ImagePreprocessor.preprocess(page1)
        val det = TemplateDetector.detect(pre, TemplatePageRole.PAGE_1)
        assertTrue(det.qualityReport.isAcceptable)
        val glyphs = CharacterExtractor.extractPageGlyphs(pre, det.transform!!)

        for (ch in skipped) {
            val g = glyphs.first { it.assignedChar == ch }
            assertEquals("Expected '$ch' to be MISSING", GlyphStatus.MISSING, g.status)
        }
        val aGlyph = glyphs.first { it.assignedChar == 'A' }
        assertEquals(GlyphStatus.DETECTED, aGlyph.status)
    }

    @Test
    fun `rotated template scan is deskewed and detected`() {
        val page1 = renderSyntheticTemplatePage(pageIndex = 0, skipChars = emptySet())
        val rotated = Bitmap.createBitmap(page1.width, page1.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rotated)
        canvas.drawColor(Color.WHITE)
        val m = Matrix().apply {
            postRotate(4.0f, page1.width / 2f, page1.height / 2f)
        }
        canvas.drawBitmap(page1, m, Paint(Paint.FILTER_BITMAP_FLAG))

        val pre = ImagePreprocessor.preprocess(rotated)
        val det = TemplateDetector.detect(pre, TemplatePageRole.AUTO)
        assertTrue("Rotated scan should be accepted", det.qualityReport.isAcceptable)
        assertEquals(0, det.qualityReport.detectedPageIndex)
    }

    @Test
    fun `blank or uniform blurry image is rejected`() {
        val blank = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888)
        blank.eraseColor(Color.rgb(235, 235, 235))
        val pre = ImagePreprocessor.preprocess(blank)
        val det = TemplateDetector.detect(pre, TemplatePageRole.AUTO)
        assertFalse(det.qualityReport.isAcceptable)
        assertNotNull(det.qualityReport.blockingError)
    }

    private fun renderSyntheticTemplatePage(pageIndex: Int, skipChars: Set<Char>): Bitmap {
        val w = 1240
        val h = 1754
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val borderPaint = Paint().apply {
            color = Color.rgb(120, 120, 120)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val labelPaint = Paint().apply {
            color = Color.rgb(160, 160, 160)
            textSize = 14f
        }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 20, 28)
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val boxes = TemplateSpec.allCharacterBoxes.filter { it.pageIndex == pageIndex }
        for (b in boxes) {
            val left = b.xNorm * w
            val top = b.yNorm * h
            val bw = b.wNorm * w
            val bh = b.hNorm * h
            canvas.drawRect(left, top, left + bw, top + bh, borderPaint)
            canvas.drawText(b.character.toString(), left + 4f, top + 14f, labelPaint)

            if (b.character !in skipChars) {
                // Draw a clear stylized stroke inside the safe interior of the box
                val cx = left + bw * 0.52f
                val cy = top + bh * 0.54f
                val rx = bw * 0.22f
                val ry = bh * 0.24f
                val path = Path().apply {
                    moveTo(cx - rx, cy + ry)
                    lineTo(cx, cy - ry)
                    lineTo(cx + rx, cy + ry)
                    moveTo(cx - rx * 0.6f, cy + ry * 0.2f)
                    lineTo(cx + rx * 0.6f, cy + ry * 0.2f)
                }
                canvas.drawPath(path, inkPaint)
            }
        }

        if (pageIndex == 1) {
            for (s in TemplateSpec.sentenceBoxes) {
                val left = s.xNorm * w
                val top = s.yNorm * h
                val bw = s.wNorm * w
                val bh = s.hNorm * h
                canvas.drawRect(left, top, left + bw, top + bh, borderPaint)
                // Draw handwritten-like words inside the sentence box
                var x = left + 24f
                while (x < left + bw * 0.7f) {
                    canvas.drawLine(x, top + bh * 0.72f, x + 26f, top + bh * 0.35f, inkPaint)
                    canvas.drawLine(x + 26f, top + bh * 0.35f, x + 44f, top + bh * 0.72f, inkPaint)
                    x += 66f
                }
            }
        }
        return bmp
    }
}
