package com.example.engine

import android.graphics.Typeface
import com.example.model.FontValidationReport
import com.example.model.TemplateSpec
import java.io.File
import java.nio.ByteBuffer

object FontValidator {

    fun validate(
        built: BuiltFontPackage,
        outputFile: File,
        verifyWithAndroidTypeface: Boolean = true
    ): FontValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val bytes = built.ttfBytes
        val sfntOk = verifySfntStructure(bytes, errors)

        val generatedGlyphs = built.entries.count { it.unicode > 0x0020 }
        val totalExpected = TemplateSpec.allCharacterBoxes.size

        if (generatedGlyphs == 0) {
            errors.add("No character outlines were generated. At least one valid handwritten glyph is required.")
        }

        if (built.missingChars.isNotEmpty()) {
            warnings.add(
                "${built.missingChars.size} characters were missing and will fall back to default spacing: " +
                    built.missingChars.take(12).joinToString(" ") +
                    if (built.missingChars.size > 12) "…" else ""
            )
        }
        if (built.emptyOutlineChars.isNotEmpty()) {
            warnings.add(
                "${built.emptyOutlineChars.size} characters produced empty vector contours: " +
                    built.emptyOutlineChars.joinToString(" ")
            )
        }
        if (built.unusualDimensionChars.isNotEmpty()) {
            warnings.add(
                "Unusual aspect ratios detected for: ${built.unusualDimensionChars.joinToString(" ")}"
            )
        }
        warnings.addAll(built.baselineWarnings)

        val invalidContours = built.entries
            .filter { !it.isEmpty && it.contours.any { c -> c.size < 3 } }
            .mapNotNull { if (it.unicode > 0) it.unicode.toChar() else null }
        if (invalidContours.isNotEmpty()) {
            errors.add("Invalid contours found in: ${invalidContours.joinToString(" ")}")
        }

        var typefaceLoaded = false
        if (verifyWithAndroidTypeface && sfntOk && outputFile.exists() && outputFile.length() > 0L) {
            typefaceLoaded = try {
                val tf = Typeface.createFromFile(outputFile)
                tf != null && tf !== Typeface.DEFAULT
            } catch (e: Exception) {
                errors.add("Android font engine failed to load the generated TTF: ${e.message}")
                false
            }
        } else if (!verifyWithAndroidTypeface && sfntOk) {
            typefaceLoaded = true
        }

        val isValid = errors.isEmpty() && sfntOk && (typefaceLoaded || !verifyWithAndroidTypeface)

        return FontValidationReport(
            isValid = isValid,
            fontName = built.fontName,
            totalExpectedGlyphs = totalExpected,
            generatedGlyphsCount = generatedGlyphs,
            missingCharacters = built.missingChars,
            emptyOutlines = built.emptyOutlineChars,
            invalidContours = invalidContours,
            unusualDimensions = built.unusualDimensionChars,
            baselineWarnings = built.baselineWarnings,
            sfntChecksPassed = sfntOk,
            typefaceLoadVerified = typefaceLoaded,
            fileSizeBytes = bytes.size.toLong(),
            errors = errors,
            warnings = warnings
        )
    }

    private fun verifySfntStructure(bytes: ByteArray, errors: MutableList<String>): Boolean {
        if (bytes.size < 64) {
            errors.add("Generated TTF file is unexpectedly small (${bytes.size} bytes).")
            return false
        }
        val buf = ByteBuffer.wrap(bytes)
        val version = buf.getInt()
        if (version != 0x00010000) {
            errors.add("Invalid SFNT version header.")
            return false
        }
        val numTables = buf.getShort().toInt() and 0xFFFF
        if (numTables < 9 || bytes.size < 12 + numTables * 16) {
            errors.add("Corrupted SFNT table directory.")
            return false
        }
        buf.position(12)
        val tags = HashSet<String>()
        for (i in 0 until numTables) {
            val tagBytes = ByteArray(4)
            buf.get(tagBytes)
            val tag = String(tagBytes, Charsets.US_ASCII)
            val checksum = buf.getInt()
            val offset = buf.getInt()
            val length = buf.getInt()
            tags.add(tag)
            if (offset < 0 || length < 0 || offset + length > bytes.size) {
                errors.add("Table '$tag' points outside file bounds.")
                return false
            }
        }
        val required = listOf("head", "hhea", "maxp", "OS/2", "hmtx", "cmap", "loca", "glyf", "name", "post")
        for (req in required) {
            if (req !in tags) {
                errors.add("Missing required OpenType table '$req'.")
                return false
            }
        }
        return true
    }
}
