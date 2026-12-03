package com.example.engine

import com.example.model.ExtractedGlyph
import com.example.model.GlyphCategory
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BuiltGlyphEntry(
    val unicode: Int,
    val glyphId: Int,
    val advanceWidth: Int,
    val leftSideBearing: Int,
    val xMin: Int,
    val yMin: Int,
    val xMax: Int,
    val yMax: Int,
    val contours: List<List<Pair<Int, Int>>>, // integer TTF coordinates paired with flags
    val contourFlags: List<List<Boolean>>,     // onCurve per point
    val isEmpty: Boolean
)

data class BuiltFontPackage(
    val ttfBytes: ByteArray,
    val fontName: String,
    val styleName: String,
    val entries: List<BuiltGlyphEntry>,
    val missingChars: List<Char>,
    val emptyOutlineChars: List<Char>,
    val unusualDimensionChars: List<Char>,
    val baselineWarnings: List<String>
)

object TrueTypeFontBuilder {
    const val UNITS_PER_EM = 1000
    const val ASCENDER = 820
    const val DESCENDER = -220
    const val LINE_GAP = 80
    const val X_HEIGHT = 520
    const val CAP_HEIGHT = 720

    private val DESCENDER_CHARS = setOf('g', 'j', 'p', 'q', 'y')
    private val ASCENDER_LOWER_CHARS = setOf('b', 'd', 'f', 'h', 'k', 'l', 't')
    private val HIGH_PUNCTUATION = setOf('\'', '"', '*', '^')
    private val MID_PUNCTUATION = setOf('-', '+', '=', '~')
    private val LOW_PUNCTUATION = setOf('.', ',', '_')

    data class GlyphBuildInput(
        val assignedChar: Char,
        val category: GlyphCategory,
        val binaryMask: ByteArray,
        val maskSize: Int,
        val inkRatio: Float,
        val baselineNormalized: Float,
        val status: GlyphStatus,
        val isFlagged: Boolean
    )

    fun buildTtf(
        fontName: String,
        glyphs: List<ExtractedGlyph>,
        naturalMetrics: NaturalWritingMetrics
    ): BuiltFontPackage {
        val inputs = glyphs.map { g ->
            GlyphBuildInput(
                assignedChar = g.assignedChar,
                category = g.category,
                binaryMask = g.binaryMask,
                maskSize = g.maskSize,
                inkRatio = g.inkRatio,
                baselineNormalized = g.baselineNormalized,
                status = g.status,
                isFlagged = g.isFlagged
            )
        }
        return buildTtfFromInputs(fontName, inputs, naturalMetrics)
    }

    fun buildTtfFromInputs(
        fontName: String,
        glyphs: List<GlyphBuildInput>,
        naturalMetrics: NaturalWritingMetrics
    ): BuiltFontPackage {
        val cleanFontName = fontName.trim().ifEmpty { "Texteract Custom" }.take(40)
        val styleName = "Regular"

        val missingChars = mutableListOf<Char>()
        val emptyOutlineChars = mutableListOf<Char>()
        val unusualDimensionChars = mutableListOf<Char>()
        val baselineWarnings = mutableListOf<String>()

        // Filter active valid glyphs (skip MISSING / explicitly unmapped empty)
        val validByCodePoint = linkedMapOf<Int, GlyphBuildInput>()
        for (g in glyphs) {
            if (g.status == GlyphStatus.MISSING || g.inkRatio <= 0f) {
                missingChars.add(g.assignedChar)
            } else {
                // Keep first valid or non-flagged if duplicate
                val cp = g.assignedChar.code
                val existing = validByCodePoint[cp]
                if (existing == null || existing.isFlagged) {
                    validByCodePoint[cp] = g
                }
            }
        }

        // Build Glyph 0 (.notdef) & Glyph 1 (space U+0020)
        val builtEntries = mutableListOf<BuiltGlyphEntry>()
        builtEntries.add(createNotDefGlyph(glyphId = 0))

        val spaceAdvance = (UNITS_PER_EM * naturalMetrics.wordSpacingRatio.coerceIn(0.28f, 0.55f)).roundToInt()
        builtEntries.add(
            BuiltGlyphEntry(
                unicode = 0x0020,
                glyphId = 1,
                advanceWidth = spaceAdvance,
                leftSideBearing = 0,
                xMin = 0, yMin = 0, xMax = 0, yMax = 0,
                contours = emptyList(),
                contourFlags = emptyList(),
                isEmpty = true
            )
        )

        // Sort remaining glyphs by Unicode code point for clean cmap Format 4 segments
        val sortedCodePoints = validByCodePoint.keys.filter { it != 0x0020 }.sorted()
        var nextGlyphId = 2
        val sideBearing = if (naturalMetrics.analyzedSentencesCount > 0) {
            (48f + (naturalMetrics.wordSpacingRatio - 0.35f) * 40f).roundToInt().coerceIn(32, 85)
        } else {
            54
        }

        for (cp in sortedCodePoints) {
            val g = validByCodePoint[cp] ?: continue
            val rawContours = GlyphVectorizer.vectorizeMask(g.binaryMask, g.maskSize)
            if (rawContours.isEmpty()) {
                emptyOutlineChars.add(g.assignedChar)
                continue
            }

            // Compute mask bounding box in TTF space [0..128]
            var mMinX = Float.MAX_VALUE
            var mMaxX = -Float.MAX_VALUE
            var mMinY = Float.MAX_VALUE
            var mMaxY = -Float.MAX_VALUE
            for (c in rawContours) {
                for (pt in c.points) {
                    if (pt.x < mMinX) mMinX = pt.x
                    if (pt.x > mMaxX) mMaxX = pt.x
                    if (pt.y < mMinY) mMinY = pt.y
                    if (pt.y > mMaxY) mMaxY = pt.y
                }
            }
            val maskSpanX = max(4f, mMaxX - mMinX)
            val maskSpanY = max(4f, mMaxY - mMinY)

            // Determine target typographic height & baseline offset in font units
            val (targetHeightUnits, baselineYUnits) = computeTypographicPlacement(g, naturalMetrics)
            val scale = targetHeightUnits / maskSpanY

            val ttfContours = mutableListOf<List<Pair<Int, Int>>>()
            val ttfFlags = mutableListOf<List<Boolean>>()
            var xMin = Int.MAX_VALUE
            var yMin = Int.MAX_VALUE
            var xMax = Int.MIN_VALUE
            var yMax = Int.MIN_VALUE

            for (c in rawContours) {
                val pts = ArrayList<Pair<Int, Int>>(c.points.size)
                val flgs = ArrayList<Boolean>(c.points.size)
                for (pt in c.points) {
                    val tx = ((pt.x - mMinX) * scale + sideBearing).roundToInt()
                    val ty = ((pt.y - mMinY) * scale + baselineYUnits).roundToInt()
                    if (tx < xMin) xMin = tx
                    if (tx > xMax) xMax = tx
                    if (ty < yMin) yMin = ty
                    if (ty > yMax) yMax = ty
                    pts.add(tx to ty)
                    flgs.add(pt.onCurve)
                }
                ttfContours.add(pts)
                ttfFlags.add(flgs)
            }

            val glyphWidth = max(40, xMax - xMin)
            val advanceWidth = (xMax + sideBearing).coerceIn(180, 1150)

            if (glyphWidth > 1050 || (yMax - yMin) > 1050 || glyphWidth < 18) {
                unusualDimensionChars.add(g.assignedChar)
            }
            if (g.baselineNormalized < 0.35f || g.baselineNormalized > 0.98f) {
                baselineWarnings.add("Character '${g.assignedChar}' sits unusually high or low in its box.")
            }

            builtEntries.add(
                BuiltGlyphEntry(
                    unicode = cp,
                    glyphId = nextGlyphId++,
                    advanceWidth = advanceWidth,
                    leftSideBearing = xMin,
                    xMin = xMin,
                    yMin = yMin,
                    xMax = xMax,
                    yMax = yMax,
                    contours = ttfContours,
                    contourFlags = ttfFlags,
                    isEmpty = false
                )
            )
        }

        val ttfBytes = assembleSfnt(cleanFontName, styleName, builtEntries)
        return BuiltFontPackage(
            ttfBytes = ttfBytes,
            fontName = cleanFontName,
            styleName = styleName,
            entries = builtEntries,
            missingChars = missingChars,
            emptyOutlineChars = emptyOutlineChars,
            unusualDimensionChars = unusualDimensionChars,
            baselineWarnings = baselineWarnings.distinct().take(6)
        )
    }

    private fun computeTypographicPlacement(
        g: GlyphBuildInput,
        metrics: NaturalWritingMetrics
    ): Pair<Float, Float> {
        val ch = g.assignedChar
        val naturalRatio = (metrics.avgLetterHeightRatio / 0.48f).coerceIn(0.88f, 1.12f)
        // Subtle natural baseline jitter derived from template box placement
        val boxJitter = ((0.80f - g.baselineNormalized) * 65f).coerceIn(-35f, 35f)

        return when {
            g.category == GlyphCategory.UPPERCASE || g.category == GlyphCategory.NUMBERS -> {
                (CAP_HEIGHT * naturalRatio).coerceIn(600f, 760f) to (boxJitter * 0.4f)
            }
            ch == 'i' || ch == 'j' -> {
                val h = if (ch == 'j') 700f else 620f
                val base = if (ch == 'j') -160f else 0f
                (h * naturalRatio) to base
            }
            ch in ASCENDER_LOWER_CHARS -> {
                (700f * naturalRatio).coerceIn(580f, 760f) to (boxJitter * 0.35f)
            }
            ch in DESCENDER_CHARS -> {
                (670f * naturalRatio).coerceIn(560f, 730f) to -165f
            }
            g.category == GlyphCategory.LOWERCASE -> {
                (X_HEIGHT * naturalRatio).coerceIn(430f, 590f) to (boxJitter * 0.5f)
            }
            ch in LOW_PUNCTUATION -> {
                val h = if (ch == '_') 65f else 150f
                val base = if (ch == '_') -60f else -10f
                h to base
            }
            ch in HIGH_PUNCTUATION -> {
                230f to 480f
            }
            ch in MID_PUNCTUATION -> {
                val h = if (ch == '-') 90f else 320f
                val base = if (ch == '-') 260f else 160f
                h to base
            }
            ch in setOf('(', ')', '[', ']', '{', '}', '/', '\\', '|') -> {
                740f to -80f
            }
            else -> {
                620f to 20f
            }
        }
    }

    private fun createNotDefGlyph(glyphId: Int): BuiltGlyphEntry {
        // Simple hollow box (CW outer, CCW inner)
        val outer = listOf(80 to 0, 80 to 700, 480 to 700, 480 to 0)
        val inner = listOf(140 to 60, 420 to 60, 420 to 640, 140 to 640)
        return BuiltGlyphEntry(
            unicode = -1,
            glyphId = glyphId,
            advanceWidth = 560,
            leftSideBearing = 80,
            xMin = 80, yMin = 0, xMax = 480, yMax = 700,
            contours = listOf(outer, inner),
            contourFlags = listOf(listOf(true, true, true, true), listOf(true, true, true, true)),
            isEmpty = false
        )
    }

    private fun assembleSfnt(
        fontName: String,
        styleName: String,
        entries: List<BuiltGlyphEntry>
    ): ByteArray {
        val globalXMin = entries.filter { !it.isEmpty }.minOfOrNull { it.xMin } ?: 0
        val globalYMin = entries.filter { !it.isEmpty }.minOfOrNull { it.yMin } ?: DESCENDER
        val globalXMax = entries.filter { !it.isEmpty }.maxOfOrNull { it.xMax } ?: 700
        val globalYMax = entries.filter { !it.isEmpty }.maxOfOrNull { it.yMax } ?: ASCENDER
        val maxAdvance = entries.maxOfOrNull { it.advanceWidth } ?: 600
        val minLsb = entries.minOfOrNull { it.leftSideBearing } ?: 0
        val minRsb = entries.filter { !it.isEmpty }.minOfOrNull { it.advanceWidth - it.xMax } ?: 0
        val xMaxExtent = entries.filter { !it.isEmpty }.maxOfOrNull { it.xMax } ?: 700

        // 1. Build glyf & loca
        val (glyfBytes, locaBytes) = buildGlyfAndLoca(entries)
        // 2. Build hmtx
        val hmtxBytes = buildHmtx(entries)
        // 3. Build cmap (Format 4 BMP)
        val cmapBytes = buildCmap(entries)
        // 4. Build maxp
        val maxpBytes = buildMaxp(entries)
        // 5. Build hhea
        val hheaBytes = buildHhea(entries.size, maxAdvance, minLsb, minRsb, xMaxExtent)
        // 6. Build OS/2
        val os2Bytes = buildOs2(entries)
        // 7. Build name
        val nameBytes = buildName(fontName, styleName)
        // 8. Build post
        val postBytes = buildPost()
        // 9. Build head (with checkSumAdjustment = 0 initially)
        val headBytes = buildHead(globalXMin, globalYMin, globalXMax, globalYMax)

        // SFNT requires table tags sorted in ascending ASCII order
        val tables = linkedMapOf(
            "OS/2" to os2Bytes,
            "cmap" to cmapBytes,
            "glyf" to glyfBytes,
            "head" to headBytes,
            "hhea" to hheaBytes,
            "hmtx" to hmtxBytes,
            "loca" to locaBytes,
            "maxp" to maxpBytes,
            "name" to nameBytes,
            "post" to postBytes
        )

        val numTables = tables.size
        var searchRange = 16
        var entrySelector = 0
        while (searchRange * 2 <= numTables * 16) {
            searchRange *= 2
            entrySelector++
        }
        val rangeShift = numTables * 16 - searchRange

        val headerSize = 12 + numTables * 16
        var currentOffset = headerSize
        val tableOffsets = LinkedHashMap<String, Int>()
        val paddedTables = LinkedHashMap<String, ByteArray>()
        val tableChecksums = LinkedHashMap<String, Long>()

        for ((tag, raw) in tables) {
            tableOffsets[tag] = currentOffset
            val paddedLen = (raw.size + 3) and 3.inv()
            val padded = raw.copyOf(paddedLen)
            paddedTables[tag] = padded
            tableChecksums[tag] = calcTableChecksum(padded)
            currentOffset += paddedLen
        }

        val totalBytes = ByteArray(currentOffset)
        val buf = ByteBuffer.wrap(totalBytes)
        // Offset table
        buf.putInt(0x00010000) // sfntVersion = 1.0 (TrueType)
        buf.putShort(numTables.toShort())
        buf.putShort(searchRange.toShort())
        buf.putShort(entrySelector.toShort())
        buf.putShort(rangeShift.toShort())

        for ((tag, raw) in tables) {
            val tagBytes = tag.toByteArray(StandardCharsets.US_ASCII)
            buf.put(tagBytes, 0, 4)
            buf.putInt(tableChecksums[tag]!!.toInt())
            buf.putInt(tableOffsets[tag]!!)
            buf.putInt(raw.size)
        }

        for ((tag, padded) in paddedTables) {
            val offset = tableOffsets[tag]!!
            System.arraycopy(padded, 0, totalBytes, offset, padded.size)
        }

        // Compute whole-file checksum and patch head.checkSumAdjustment (at headOffset + 8)
        val wholeChecksum = calcTableChecksum(totalBytes)
        val adjustment = (0xB1B0AFBAL - wholeChecksum) and 0xFFFFFFFFL
        val headOffset = tableOffsets["head"]!!
        ByteBuffer.wrap(totalBytes, headOffset + 8, 4).putInt(adjustment.toInt())

        return totalBytes
    }

    private fun calcTableChecksum(data: ByteArray): Long {
        var sum = 0L
        var i = 0
        while (i + 3 < data.size) {
            val v = ((data[i].toLong() and 0xFF) shl 24) or
                ((data[i + 1].toLong() and 0xFF) shl 16) or
                ((data[i + 2].toLong() and 0xFF) shl 8) or
                (data[i + 3].toLong() and 0xFF)
            sum = (sum + v) and 0xFFFFFFFFL
            i += 4
        }
        return sum
    }

    private fun buildGlyfAndLoca(entries: List<BuiltGlyphEntry>): Pair<ByteArray, ByteArray> {
        val glyfOut = ByteArrayOutputStream()
        val locaOffsets = IntArray(entries.size + 1)

        for (i in entries.indices) {
            locaOffsets[i] = glyfOut.size()
            val g = entries[i]
            if (g.isEmpty || g.contours.isEmpty()) {
                continue // empty glyph has 0 bytes in glyf (loca[i] == loca[i+1])
            }
            val gBaos = ByteArrayOutputStream()
            val dos = DataOutputStream(gBaos)
            dos.writeShort(g.contours.size)
            dos.writeShort(g.xMin)
            dos.writeShort(g.yMin)
            dos.writeShort(g.xMax)
            dos.writeShort(g.yMax)

            // endPtsOfContours
            var ptCounter = 0
            for (c in g.contours) {
                ptCounter += c.size
                dos.writeShort(ptCounter - 1)
            }
            dos.writeShort(0) // instructionLength = 0

            val flatPts = g.contours.flatten()
            val flatFlags = g.contourFlags.flatten()

            // Compute relative deltas and compact flags
            val flagsArr = ByteArray(flatPts.size)
            val xOut = ByteArrayOutputStream()
            val yOut = ByteArrayOutputStream()
            var prevX = 0
            var prevY = 0

            for (pIdx in flatPts.indices) {
                val (x, y) = flatPts[pIdx]
                val dx = x - prevX
                val dy = y - prevY
                prevX = x
                prevY = y

                var flag = if (flatFlags[pIdx]) 0x01 else 0x00
                when {
                    dx == 0 -> flag = flag or 0x10 // x-same
                    dx in -255..255 -> {
                        flag = flag or 0x02 // x-short
                        if (dx > 0) flag = flag or 0x10
                        xOut.write(kotlin.math.abs(dx))
                    }
                    else -> {
                        xOut.write((dx shr 8) and 0xFF)
                        xOut.write(dx and 0xFF)
                    }
                }
                when {
                    dy == 0 -> flag = flag or 0x20 // y-same
                    dy in -255..255 -> {
                        flag = flag or 0x04 // y-short
                        if (dy > 0) flag = flag or 0x20
                        yOut.write(kotlin.math.abs(dy))
                    }
                    else -> {
                        yOut.write((dy shr 8) and 0xFF)
                        yOut.write(dy and 0xFF)
                    }
                }
                flagsArr[pIdx] = flag.toByte()
            }

            dos.write(flagsArr)
            dos.write(xOut.toByteArray())
            dos.write(yOut.toByteArray())
            dos.flush()

            val glyphData = gBaos.toByteArray()
            glyfOut.write(glyphData)
            // Pad individual glyph record to 4 bytes
            val rem = glyphData.size % 4
            if (rem != 0) {
                repeat(4 - rem) { glyfOut.write(0) }
            }
        }
        locaOffsets[entries.size] = glyfOut.size()

        val locaBytes = ByteArray(locaOffsets.size * 4)
        val locaBuf = ByteBuffer.wrap(locaBytes)
        for (off in locaOffsets) {
            locaBuf.putInt(off)
        }
        return glyfOut.toByteArray() to locaBytes
    }

    private fun buildHmtx(entries: List<BuiltGlyphEntry>): ByteArray {
        val bytes = ByteArray(entries.size * 4)
        val buf = ByteBuffer.wrap(bytes)
        for (e in entries) {
            buf.putShort(e.advanceWidth.coerceIn(0, 65535).toShort())
            buf.putShort(e.leftSideBearing.coerceIn(-32768, 32767).toShort())
        }
        return bytes
    }

    private fun buildCmap(entries: List<BuiltGlyphEntry>): ByteArray {
        // Build segments of contiguous (unicode, glyphId) mappings
        val mapped = entries.filter { it.unicode in 0..0xFFFE }.sortedBy { it.unicode }
        data class Segment(val startCode: Int, val endCode: Int, val idDelta: Int)
        val segments = mutableListOf<Segment>()

        var i = 0
        while (i < mapped.size) {
            val startU = mapped[i].unicode
            val startG = mapped[i].glyphId
            var endU = startU
            var j = i + 1
            while (j < mapped.size &&
                mapped[j].unicode == endU + 1 &&
                mapped[j].glyphId == startG + (mapped[j].unicode - startU)
            ) {
                endU = mapped[j].unicode
                j++
            }
            val delta = (startG - startU) and 0xFFFF
            segments.add(Segment(startU, endU, delta))
            i = j
        }
        // Mandatory sentinel segment
        segments.add(Segment(0xFFFF, 0xFFFF, 1))

        val segCount = segments.size
        val segCountX2 = segCount * 2
        var searchRange = 2
        var entrySelector = 0
        while (searchRange * 2 <= segCountX2) {
            searchRange *= 2
            entrySelector++
        }
        val rangeShift = segCountX2 - searchRange

        val subtableLen = 16 + segCount * 8
        val totalLen = 12 + subtableLen
        val bytes = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(bytes)

        // cmap header (version 0, 1 encoding record)
        buf.putShort(0)
        buf.putShort(1)
        // EncodingRecord: Platform 3 (Windows), Encoding 1 (Unicode BMP), offset 12
        buf.putShort(3)
        buf.putShort(1)
        buf.putInt(12)

        // Format 4 subtable
        buf.putShort(4)
        buf.putShort(subtableLen.toShort())
        buf.putShort(0) // language
        buf.putShort(segCountX2.toShort())
        buf.putShort(searchRange.toShort())
        buf.putShort(entrySelector.toShort())
        buf.putShort(rangeShift.toShort())

        for (s in segments) buf.putShort(s.endCode.toShort())
        buf.putShort(0) // reservedPad
        for (s in segments) buf.putShort(s.startCode.toShort())
        for (s in segments) buf.putShort(s.idDelta.toShort())
        for (s in segments) buf.putShort(0) // idRangeOffset = 0 (direct idDelta)

        return bytes
    }

    private fun buildMaxp(entries: List<BuiltGlyphEntry>): ByteArray {
        val maxPts = entries.maxOfOrNull { e -> e.contours.sumOf { it.size } } ?: 4
        val maxContours = entries.maxOfOrNull { it.contours.size } ?: 2
        val bytes = ByteArray(32)
        val buf = ByteBuffer.wrap(bytes)
        buf.putInt(0x00010000) // version 1.0
        buf.putShort(entries.size.toShort())
        buf.putShort(maxPts.toShort())
        buf.putShort(maxContours.toShort())
        buf.putShort(0) // maxCompositePoints
        buf.putShort(0) // maxCompositeContours
        buf.putShort(2) // maxZones
        buf.putShort(0) // maxTwilightPoints
        buf.putShort(0) // maxStorage
        buf.putShort(0) // maxFunctionDefs
        buf.putShort(0) // maxInstructionDefs
        buf.putShort(0) // maxStackElements
        buf.putShort(0) // maxSizeOfInstructions
        buf.putShort(0) // maxComponentElements
        buf.putShort(0) // maxComponentDepth
        return bytes
    }

    private fun buildHhea(
        numGlyphs: Int,
        maxAdvance: Int,
        minLsb: Int,
        minRsb: Int,
        xMaxExtent: Int
    ): ByteArray {
        val bytes = ByteArray(36)
        val buf = ByteBuffer.wrap(bytes)
        buf.putInt(0x00010000)
        buf.putShort(ASCENDER.toShort())
        buf.putShort(DESCENDER.toShort())
        buf.putShort(LINE_GAP.toShort())
        buf.putShort(maxAdvance.coerceIn(0, 65535).toShort())
        buf.putShort(minLsb.coerceIn(-32768, 32767).toShort())
        buf.putShort(minRsb.coerceIn(-32768, 32767).toShort())
        buf.putShort(xMaxExtent.coerceIn(-32768, 32767).toShort())
        buf.putShort(1) // caretSlopeRise
        buf.putShort(0) // caretSlopeRun
        buf.putShort(0) // caretOffset
        buf.putShort(0); buf.putShort(0); buf.putShort(0); buf.putShort(0) // reserved
        buf.putShort(0) // metricDataFormat
        buf.putShort(numGlyphs.toShort()) // numberOfHMetrics
        return bytes
    }

    private fun buildOs2(entries: List<BuiltGlyphEntry>): ByteArray {
        val avgWidth = entries.map { it.advanceWidth }.average().roundToInt().coerceIn(250, 900)
        val firstChar = entries.filter { it.unicode in 0x20..0xFFFF }.minOfOrNull { it.unicode } ?: 0x20
        val lastChar = entries.filter { it.unicode in 0x20..0xFFFF }.maxOfOrNull { it.unicode } ?: 0x7E
        val bytes = ByteArray(96)
        val buf = ByteBuffer.wrap(bytes)
        buf.putShort(4) // version 4
        buf.putShort(avgWidth.toShort())
        buf.putShort(400) // usWeightClass (Regular)
        buf.putShort(5)   // usWidthClass (Medium)
        buf.putShort(0)   // fsType = 0 (Installable)
        buf.putShort(650); buf.putShort(600); buf.putShort(0); buf.putShort(140) // subscript
        buf.putShort(650); buf.putShort(600); buf.putShort(0); buf.putShort(480) // superscript
        buf.putShort(50); buf.putShort(260) // strikeout
        buf.putShort(0)   // sFamilyClass
        buf.put(byteArrayOf(3, 0, 5, 2, 0, 0, 0, 0, 0, 0)) // PANOSE: Script/Handwriting
        buf.putInt(3)     // ulUnicodeRange1 (Basic Latin + Latin-1)
        buf.putInt(0); buf.putInt(0); buf.putInt(0)
        buf.put("TXTR".toByteArray(StandardCharsets.US_ASCII)) // achVendID
        buf.putShort(0x0040) // fsSelection: REGULAR
        buf.putShort(firstChar.toShort())
        buf.putShort(lastChar.toShort())
        buf.putShort(ASCENDER.toShort())   // sTypoAscender
        buf.putShort(DESCENDER.toShort())  // sTypoDescender
        buf.putShort(LINE_GAP.toShort())   // sTypoLineGap
        buf.putShort((ASCENDER + 40).toShort())  // usWinAscent
        buf.putShort((-DESCENDER + 40).toShort()) // usWinDescent
        buf.putInt(1) // ulCodePageRange1 (Latin 1)
        buf.putInt(0)
        buf.putShort(X_HEIGHT.toShort())   // sxHeight
        buf.putShort(CAP_HEIGHT.toShort()) // sCapHeight
        buf.putShort(0)  // usDefaultChar
        buf.putShort(32) // usBreakChar
        buf.putShort(0)  // usMaxContext
        return bytes
    }

    private fun buildName(fontName: String, styleName: String): ByteArray {
        val psName = fontName.replace(Regex("[^A-Za-z0-9]"), "").ifEmpty { "TexteractCustom" }.take(50) + "-Regular"
        val fullName = "$fontName $styleName"
        val uniqueId = "Texteract-$psName-${System.currentTimeMillis()}"
        val records = listOf(
            0 to "Generated locally by Texteract Handwriting-to-Font Engine.",
            1 to fontName,
            2 to styleName,
            3 to uniqueId,
            4 to fullName,
            5 to "Version 1.0",
            6 to psName
        )

        val stringStorage = ByteArrayOutputStream()
        val encoded = records.map { (id, text) ->
            val utf16 = text.toByteArray(StandardCharsets.UTF_16BE)
            val offset = stringStorage.size()
            stringStorage.write(utf16)
            Triple(id, utf16.size, offset)
        }

        val count = encoded.size
        val storageOffset = 6 + count * 12
        val storageBytes = stringStorage.toByteArray()
        val total = ByteArray(storageOffset + storageBytes.size)
        val buf = ByteBuffer.wrap(total)
        buf.putShort(0) // format 0
        buf.putShort(count.toShort())
        buf.putShort(storageOffset.toShort())
        for ((nameId, len, off) in encoded) {
            buf.putShort(3)      // platformID: Windows
            buf.putShort(1)      // encodingID: Unicode BMP
            buf.putShort(0x0409) // languageID: en-US
            buf.putShort(nameId.toShort())
            buf.putShort(len.toShort())
            buf.putShort(off.toShort())
        }
        System.arraycopy(storageBytes, 0, total, storageOffset, storageBytes.size)
        return total
    }

    private fun buildPost(): ByteArray {
        val bytes = ByteArray(32)
        val buf = ByteBuffer.wrap(bytes)
        buf.putInt(0x00030000) // format 3.0 (no glyph names)
        buf.putInt(0) // italicAngle
        buf.putShort(-100) // underlinePosition
        buf.putShort(50)   // underlineThickness
        buf.putInt(0) // isFixedPitch
        buf.putInt(0); buf.putInt(0); buf.putInt(0); buf.putInt(0)
        return bytes
    }

    private fun buildHead(xMin: Int, yMin: Int, xMax: Int, yMax: Int): ByteArray {
        val bytes = ByteArray(54)
        val buf = ByteBuffer.wrap(bytes)
        buf.putShort(1); buf.putShort(0) // version 1.0
        buf.putInt(0x00010000) // fontRevision 1.0
        buf.putInt(0) // checkSumAdjustment (patched later)
        buf.putInt(0x5F0F3CF5) // magicNumber
        buf.putShort(0x000B) // flags
        buf.putShort(UNITS_PER_EM.toShort())
        // Mac epoch (1904-01-01 to 1970-01-01 = 2082844800s)
        val macTime = (System.currentTimeMillis() / 1000L) + 2082844800L
        buf.putLong(macTime)
        buf.putLong(macTime)
        buf.putShort(xMin.coerceIn(-32768, 32767).toShort())
        buf.putShort(yMin.coerceIn(-32768, 32767).toShort())
        buf.putShort(xMax.coerceIn(-32768, 32767).toShort())
        buf.putShort(yMax.coerceIn(-32768, 32767).toShort())
        buf.putShort(0) // macStyle
        buf.putShort(8) // lowestRecPPEM
        buf.putShort(2) // fontDirectionHint
        buf.putShort(1) // indexToLocFormat = 1 (32-bit long offsets)
        buf.putShort(0) // glyphDataFormat
        return bytes
    }
}
