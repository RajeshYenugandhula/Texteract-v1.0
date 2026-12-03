package com.example.model

enum class GlyphCategory(val displayName: String) {
    UPPERCASE("Uppercase"),
    LOWERCASE("Lowercase"),
    NUMBERS("Numbers"),
    SYMBOLS("Symbols")
}

data class TemplateBoxSpec(
    val id: String,
    val character: Char,
    val category: GlyphCategory,
    val pageIndex: Int, // 0 = Page 1, 1 = Page 2
    val xNorm: Float,
    val yNorm: Float, // top-down normalized [0..1]
    val wNorm: Float,
    val hNorm: Float,
    val isEssential: Boolean
)

data class SentenceBoxSpec(
    val index: Int,
    val promptText: String,
    val xNorm: Float,
    val yNorm: Float,
    val wNorm: Float,
    val hNorm: Float
)

/**
 * Exact geometry derived from Texteract_Handwriting_Collection_Template_v1.pdf
 * A4 MediaBox: 595.2756 x 841.8898 pt (bottom-left PDF origin converted to top-down normalized).
 */
object TemplateSpec {
    const val PAGE_WIDTH_PT = 595.2756f
    const val PAGE_HEIGHT_PT = 841.8898f

    const val PDF_ASSET_NAME = "Texteract_Handwriting_Collection_Template_v1.pdf"
    const val TEMPLATE_DOWNLOAD_FILENAME = "Texteract_Handwriting_Collection_Template_v1.pdf"

    private fun box(
        id: String,
        ch: Char,
        category: GlyphCategory,
        pageIndex: Int,
        xPt: Float,
        yPdfBottomPt: Float,
        wPt: Float,
        hPt: Float,
        essential: Boolean
    ): TemplateBoxSpec {
        val yTopPt = PAGE_HEIGHT_PT - (yPdfBottomPt + hPt)
        return TemplateBoxSpec(
            id = id,
            character = ch,
            category = category,
            pageIndex = pageIndex,
            xNorm = xPt / PAGE_WIDTH_PT,
            yNorm = yTopPt / PAGE_HEIGHT_PT,
            wNorm = wPt / PAGE_WIDTH_PT,
            hNorm = hPt / PAGE_HEIGHT_PT,
            isEssential = essential
        )
    }

    val allCharacterBoxes: List<TemplateBoxSpec> by lazy {
        buildList {
            // Page 1: Uppercase A-Z (2 rows x 13 cols)
            val p1BoxW = 36.19624f
            val p1BoxH = 36.85039f
            val p1StartX = 36.85039f
            val p1StepX = 40.448215f

            for (i in 0 until 26) {
                val ch = ('A'.code + i).toChar()
                val row = i / 13
                val col = i % 13
                val yPdf = if (row == 0) 671.811f else 634.9606f
                add(
                    box(
                        id = "upper_$ch",
                        ch = ch,
                        category = GlyphCategory.UPPERCASE,
                        pageIndex = 0,
                        xPt = p1StartX + col * p1StepX,
                        yPdfBottomPt = yPdf,
                        wPt = p1BoxW,
                        hPt = p1BoxH,
                        essential = true
                    )
                )
            }

            // Page 1: Lowercase a-z (2 rows x 13 cols)
            for (i in 0 until 26) {
                val ch = ('a'.code + i).toChar()
                val row = i / 13
                val col = i % 13
                val yPdf = if (row == 0) 565.5118f else 528.6614f
                add(
                    box(
                        id = "lower_$ch",
                        ch = ch,
                        category = GlyphCategory.LOWERCASE,
                        pageIndex = 0,
                        xPt = p1StartX + col * p1StepX,
                        yPdfBottomPt = yPdf,
                        wPt = p1BoxW,
                        hPt = p1BoxH,
                        essential = true
                    )
                )
            }

            // Page 2: Numbers 0-9 (1 row x 10 cols)
            val numW = 47.05512f
            val numH = 39.68504f
            val numStartX = 36.85039f
            val numStepX = 52.72441f
            for (i in 0 until 10) {
                val ch = ('0'.code + i).toChar()
                add(
                    box(
                        id = "num_$ch",
                        ch = ch,
                        category = GlyphCategory.NUMBERS,
                        pageIndex = 1,
                        xPt = numStartX + i * numStepX,
                        yPdfBottomPt = 668.9764f,
                        wPt = numW,
                        hPt = numH,
                        essential = true
                    )
                )
            }

            // Page 2: Special Symbols (alternating symbol box + SPACE box across 6 rows)
            val symbolRows = listOf(
                listOf('!', '?', '@', '#', '$'),
                listOf('%', '&', '*', '(', ')'),
                listOf('-', '+', '=', '/', '\\'),
                listOf(':', ';', '\'', '"', ','),
                listOf('.', '_', '[', ']', '{'),
                listOf('}', '<', '>')
            )
            val symRowYPdf = listOf(606.6142f, 569.7638f, 532.9134f, 496.0630f, 459.2126f, 422.3622f)
            val symW = 48.33071f
            val symH = 36.85039f
            val symStartX = 36.85039f
            val symStepX = 52.58268f // Every 2 columns is a symbol box (cols 0, 2, 4, 6, 8)
            val essentialSymbols = setOf('.', ',', '!', '?', '-', '\'', '"', ':', '(', ')')

            symbolRows.forEachIndexed { rowIdx, chars ->
                val yPdf = symRowYPdf[rowIdx]
                chars.forEachIndexed { symIdx, ch ->
                    val col = symIdx * 2
                    add(
                        box(
                            id = "sym_${ch.code}",
                            ch = ch,
                            category = GlyphCategory.SYMBOLS,
                            pageIndex = 1,
                            xPt = symStartX + col * symStepX,
                            yPdfBottomPt = yPdf,
                            wPt = symW,
                            hPt = symH,
                            essential = ch in essentialSymbols
                        )
                    )
                }
            }
        }
    }

    val sentenceBoxes: List<SentenceBoxSpec> by lazy {
        val wNorm = 521.5748f / PAGE_WIDTH_PT
        val hNorm = 56.69291f / PAGE_HEIGHT_PT
        val xNorm = 36.85039f / PAGE_WIDTH_PT
        val sentences = listOf(
            "The quick brown fox jumps over the lazy dog." to 307.5591f,
            "Pack my box with five dozen liquor jugs." to 219.6850f,
            "Bright stars shine quietly while curious students explore amazing ideas." to 131.8110f
        )
        sentences.mapIndexed { idx, (text, yPdfBottom) ->
            val yTop = PAGE_HEIGHT_PT - (yPdfBottom + 56.69291f)
            SentenceBoxSpec(
                index = idx,
                promptText = text,
                xNorm = xNorm,
                yNorm = yTop / PAGE_HEIGHT_PT,
                wNorm = wNorm,
                hNorm = hNorm
            )
        }
    }
}
