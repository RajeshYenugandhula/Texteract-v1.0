package com.example.model

import android.graphics.Bitmap

enum class AppTab(val label: String) {
    HOME("Home"),
    CREATE("Create Font"),
    MY_FONTS("My Fonts"),
    HOW_IT_WORKS("How It Works"),
    HELP("Help")
}

enum class CreateStep(val stepNumber: Int, val label: String) {
    UPLOAD(2, "Upload"),
    REVIEW(3, "Inspect"),
    GENERATE(4, "Generate"),
    PREVIEW(5, "Preview")
}

enum class TemplatePageRole(val label: String) {
    AUTO("Auto-detect page"),
    PAGE_1("Page 1 (A–Z, a–z)"),
    PAGE_2("Page 2 (0–9, Symbols)")
}

enum class GlyphStatus(val label: String) {
    DETECTED("Detected"),
    UNCLEAR("Unclear"),
    MISSING("Missing"),
    FLAGGED("Flagged")
}

data class ScanQualityReport(
    val sharpnessScore: Float,
    val contrastSpread: Float,
    val detectedAngleDeg: Float,
    val perspectiveApplied: Boolean,
    val layoutConfidence: Float,
    val detectedPageIndex: Int?, // 0 or 1 or null if unrecognized
    val isAcceptable: Boolean,
    val warnings: List<String> = emptyList(),
    val blockingError: String? = null
)

data class UploadedSamplePage(
    val id: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val sourceUri: String,
    val assignedRole: TemplatePageRole = TemplatePageRole.AUTO,
    val rawBitmap: Bitmap,
    val alignedBitmap: Bitmap? = null,
    val qualityReport: ScanQualityReport? = null,
    val statusText: String = "Ready to process",
    val errorMessage: String? = null
)

data class ExtractedGlyph(
    val id: String,
    val boxSpec: TemplateBoxSpec,
    val assignedChar: Char,
    val category: GlyphCategory,
    val isEssential: Boolean,
    val rawCellBitmap: Bitmap,
    val cleanGlyphBitmap: Bitmap,
    val binaryMask: ByteArray, // 128 x 128 values (0 = empty, 1 = ink)
    val maskSize: Int = 128,
    val inkRatio: Float,
    val baselineNormalized: Float, // relative to glyph box height
    val slantDeg: Float,
    val status: GlyphStatus,
    val isFlagged: Boolean = false,
    val issueNote: String? = null,
    val sensitivityOffset: Int = 0
)

data class NaturalWritingMetrics(
    val analyzedSentencesCount: Int,
    val avgLetterHeightRatio: Float,
    val slantAngleDeg: Float,
    val baselineJitterRatio: Float,
    val wordSpacingRatio: Float,
    val avgStrokeWidthPx: Float,
    val consistencyScore: Float,
    val summaryNote: String
)

data class FontValidationReport(
    val isValid: Boolean,
    val fontName: String,
    val totalExpectedGlyphs: Int,
    val generatedGlyphsCount: Int,
    val missingCharacters: List<Char>,
    val emptyOutlines: List<Char>,
    val invalidContours: List<Char>,
    val unusualDimensions: List<Char>,
    val baselineWarnings: List<String>,
    val sfntChecksPassed: Boolean,
    val typefaceLoadVerified: Boolean,
    val fileSizeBytes: Long,
    val errors: List<String>,
    val warnings: List<String>
)

data class GeneratedFontRecord(
    val id: String,
    val fontName: String,
    val styleName: String = "Regular",
    val filePath: String,
    val createdAtMillis: Long,
    val generatedGlyphsCount: Int,
    val totalExpectedGlyphs: Int,
    val fileSizeBytes: Long,
    val isValid: Boolean,
    val summaryNote: String
)

data class FontGenerationProgress(
    val stageIndex: Int,
    val stageTitle: String,
    val progressFraction: Float
)
