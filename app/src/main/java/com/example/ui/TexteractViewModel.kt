package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FontRepository
import com.example.engine.CharacterExtractor
import com.example.engine.DocumentLoadResult
import com.example.engine.FontValidator
import com.example.engine.ImagePreprocessor
import com.example.engine.PdfAndImageLoader
import com.example.engine.PreprocessedPage
import com.example.engine.TemplateDetector
import com.example.engine.TemplateGridTransform
import com.example.engine.TrueTypeFontBuilder
import com.example.model.AppTab
import com.example.model.CreateStep
import com.example.model.ExtractedGlyph
import com.example.model.FontGenerationProgress
import com.example.model.FontValidationReport
import com.example.model.GeneratedFontRecord
import com.example.model.GlyphCategory
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import com.example.model.TemplatePageRole
import com.example.model.TemplateSpec
import com.example.model.UploadedSamplePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class TexteractUiState(
    val currentTab: AppTab = AppTab.HOME,
    val createStep: CreateStep = CreateStep.UPLOAD,
    val templatePreviewPages: List<Bitmap> = emptyList(),
    val isTemplatePreviewLoading: Boolean = false,
    val showTemplatePreviewDialog: Boolean = false,
    val uploadedPages: List<UploadedSamplePage> = emptyList(),
    val ownershipConfirmed: Boolean = false,
    val isProcessingPages: Boolean = false,
    val processingStatusText: String? = null,
    val uploadErrorMessage: String? = null,
    val extractedGlyphs: List<ExtractedGlyph> = emptyList(),
    val naturalMetrics: NaturalWritingMetrics? = null,
    val selectedCategory: GlyphCategory = GlyphCategory.UPPERCASE,
    val inspectedGlyph: ExtractedGlyph? = null,
    val customFontName: String = "Texteract Custom",
    val isGeneratingFont: Boolean = false,
    val generationProgress: FontGenerationProgress? = null,
    val generationError: String? = null,
    val validationReport: FontValidationReport? = null,
    val activeGeneratedFont: GeneratedFontRecord? = null,
    val activeComposeFontFamily: FontFamily? = null,
    val previewText: String = "",
    val previewFontSizeSp: Float = 28f,
    val previewLightPaper: Boolean = false,
    val savedFonts: List<GeneratedFontRecord> = emptyList(),
    val showMissingGlyphsWarningDialog: Boolean = false,
    val snackbarMessage: String? = null
)

class TexteractViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FontRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(TexteractUiState())
    val uiState: StateFlow<TexteractUiState> = _uiState.asStateFlow()

    // Cached preprocessed pages & grid transforms by UploadedSamplePage.id
    private val processedPageCache = mutableMapOf<String, Pair<PreprocessedPage, TemplateGridTransform>>()

    init {
        loadTemplatePreviewPages()
        refreshSavedFonts()
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == AppTab.MY_FONTS) {
            refreshSavedFonts()
        }
    }

    fun startCreateFlow() {
        _uiState.update {
            it.copy(
                currentTab = AppTab.CREATE,
                createStep = CreateStep.UPLOAD
            )
        }
    }

    fun navigateCreateStep(step: CreateStep) {
        _uiState.update { it.copy(createStep = step) }
    }

    fun handleBackPress(): Boolean {
        val state = _uiState.value
        if (state.showTemplatePreviewDialog) {
            closeTemplatePreview()
            return true
        }
        if (state.inspectedGlyph != null) {
            dismissInspectedGlyph()
            return true
        }
        if (state.currentTab == AppTab.CREATE) {
            when (state.createStep) {
                CreateStep.PREVIEW -> {
                    _uiState.update { it.copy(createStep = CreateStep.GENERATE) }
                    return true
                }
                CreateStep.GENERATE -> {
                    _uiState.update { it.copy(createStep = CreateStep.REVIEW) }
                    return true
                }
                CreateStep.REVIEW -> {
                    _uiState.update { it.copy(createStep = CreateStep.UPLOAD) }
                    return true
                }
                CreateStep.UPLOAD -> {
                    _uiState.update { it.copy(currentTab = AppTab.HOME) }
                    return true
                }
            }
        }
        if (state.currentTab != AppTab.HOME) {
            _uiState.update { it.copy(currentTab = AppTab.HOME) }
            return true
        }
        return false
    }

    fun openTemplatePreview() {
        _uiState.update { it.copy(showTemplatePreviewDialog = true) }
        if (_uiState.value.templatePreviewPages.isEmpty()) {
            loadTemplatePreviewPages()
        }
    }

    fun closeTemplatePreview() {
        _uiState.update { it.copy(showTemplatePreviewDialog = false) }
    }

    private fun loadTemplatePreviewPages() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTemplatePreviewLoading = true) }
            try {
                val pages = PdfAndImageLoader.renderBundledTemplatePages(getApplication())
                _uiState.update {
                    it.copy(
                        templatePreviewPages = pages,
                        isTemplatePreviewLoading = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isTemplatePreviewLoading = false,
                        snackbarMessage = "Could not render template preview: ${e.message}"
                    )
                }
            }
        }
    }

    fun exportTemplatePdfToUri(destinationUri: Uri) {
        viewModelScope.launch {
            try {
                getApplication<Application>().contentResolver.openOutputStream(destinationUri)?.use { out ->
                    PdfAndImageLoader.copyBundledTemplateToStream(getApplication(), out)
                } ?: throw IllegalStateException("Unable to write to destination.")
                _uiState.update { it.copy(snackbarMessage = "Official template PDF saved!") }
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Failed to save template: ${e.message}") }
            }
        }
    }

    fun getShareTemplateIntent() = repository.createShareTemplatePdfIntent()

    fun createTempCameraUri(): Uri {
        val dir = File(getApplication<Application>().cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "texteract_capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            getApplication(),
            "${getApplication<Application>().packageName}.fileprovider",
            file
        )
    }

    fun setOwnershipConfirmed(confirmed: Boolean) {
        _uiState.update { it.copy(ownershipConfirmed = confirmed, uploadErrorMessage = null) }
    }

    fun addUploadedUris(uris: List<Uri>, replacePageId: String? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingPages = true,
                    processingStatusText = "Loading & validating uploaded files...",
                    uploadErrorMessage = null
                )
            }
            val newPages = mutableListOf<UploadedSamplePage>()
            val loadErrors = mutableListOf<String>()

            for (uri in uris) {
                when (val result = PdfAndImageLoader.loadUri(getApplication(), uri)) {
                    is DocumentLoadResult.Failure -> loadErrors.add(result.message)
                    is DocumentLoadResult.Success -> {
                        for (docPage in result.pages) {
                            val pageId = replacePageId ?: UUID.randomUUID().toString().take(8)
                            val role = if (docPage.mimeType == "application/pdf" && result.pages.size == 2) {
                                if (docPage.pageNumberInFile == 1) TemplatePageRole.PAGE_1 else TemplatePageRole.PAGE_2
                            } else {
                                TemplatePageRole.AUTO
                            }
                            newPages.add(
                                UploadedSamplePage(
                                    id = pageId,
                                    fileName = docPage.fileName,
                                    fileSizeBytes = docPage.fileSizeBytes,
                                    mimeType = docPage.mimeType,
                                    sourceUri = uri.toString(),
                                    assignedRole = role,
                                    rawBitmap = docPage.bitmap,
                                    statusText = "Pending preprocessing"
                                )
                            )
                        }
                    }
                }
            }

            // Preprocess & run layout quality check immediately so bad scans are caught right away
            val analyzedPages = withContext(Dispatchers.Default) {
                newPages.map { page ->
                    val pre = ImagePreprocessor.preprocess(page.rawBitmap)
                    val detection = TemplateDetector.detect(pre, page.assignedRole)
                    if (detection.transform != null) {
                        processedPageCache[page.id] = pre to detection.transform
                    } else {
                        processedPageCache.remove(page.id)
                    }
                    val detectedRole = when (detection.qualityReport.detectedPageIndex) {
                        0 -> TemplatePageRole.PAGE_1
                        1 -> TemplatePageRole.PAGE_2
                        else -> page.assignedRole
                    }
                    val status = when {
                        !detection.qualityReport.isAcceptable -> "Needs clearer scan"
                        detection.qualityReport.detectedPageIndex == 0 -> "Page 1 detected (${(detection.qualityReport.layoutConfidence * 100).toInt()}% match)"
                        detection.qualityReport.detectedPageIndex == 1 -> "Page 2 detected (${(detection.qualityReport.layoutConfidence * 100).toInt()}% match)"
                        else -> "Layout checked"
                    }
                    page.copy(
                        assignedRole = if (page.assignedRole == TemplatePageRole.AUTO) detectedRole else page.assignedRole,
                        alignedBitmap = pre.normalizedBitmap,
                        qualityReport = detection.qualityReport,
                        statusText = status,
                        errorMessage = detection.qualityReport.blockingError
                    )
                }
            }

            _uiState.update { state ->
                val updatedList = if (replacePageId != null && analyzedPages.isNotEmpty()) {
                    state.uploadedPages.map { if (it.id == replacePageId) analyzedPages.first() else it }
                } else {
                    state.uploadedPages + analyzedPages
                }
                state.copy(
                    uploadedPages = updatedList,
                    isProcessingPages = false,
                    processingStatusText = null,
                    uploadErrorMessage = loadErrors.firstOrNull()
                )
            }
        }
    }

    fun updatePageRole(pageId: String, newRole: TemplatePageRole) {
        viewModelScope.launch {
            val current = _uiState.value.uploadedPages.find { it.id == pageId } ?: return@launch
            val updated = withContext(Dispatchers.Default) {
                val pre = ImagePreprocessor.preprocess(current.rawBitmap)
                val detection = TemplateDetector.detect(pre, newRole)
                if (detection.transform != null) {
                    processedPageCache[current.id] = pre to detection.transform
                }
                current.copy(
                    assignedRole = newRole,
                    alignedBitmap = pre.normalizedBitmap,
                    qualityReport = detection.qualityReport,
                    errorMessage = detection.qualityReport.blockingError,
                    statusText = if (detection.qualityReport.isAcceptable) {
                        "${newRole.label} (${(detection.qualityReport.layoutConfidence * 100).toInt()}% match)"
                    } else {
                        "Layout mismatch — check page"
                    }
                )
            }
            _uiState.update { state ->
                state.copy(uploadedPages = state.uploadedPages.map { if (it.id == pageId) updated else it })
            }
        }
    }

    fun removeUploadedPage(pageId: String) {
        processedPageCache.remove(pageId)
        _uiState.update { state ->
            state.copy(
                uploadedPages = state.uploadedPages.filterNot { it.id == pageId },
                uploadErrorMessage = null
            )
        }
    }

    fun processSamplesAndExtractCharacters() {
        val state = _uiState.value
        if (!state.ownershipConfirmed) {
            _uiState.update {
                it.copy(uploadErrorMessage = "Please confirm that this handwriting belongs to you or you have explicit permission to use it.")
            }
            return
        }
        val validPages = state.uploadedPages.filter { it.qualityReport?.isAcceptable == true }
        if (validPages.isEmpty()) {
            _uiState.update {
                it.copy(uploadErrorMessage = "Please upload at least one clear, valid template page before continuing.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingPages = true,
                    processingStatusText = "Extracting character boxes & analyzing natural handwriting...",
                    uploadErrorMessage = null
                )
            }

            val extractionResult = withContext(Dispatchers.Default) {
                val page1Entry = validPages.firstOrNull {
                    it.assignedRole == TemplatePageRole.PAGE_1 ||
                        (it.assignedRole == TemplatePageRole.AUTO && it.qualityReport?.detectedPageIndex == 0)
                }?.let { processedPageCache[it.id] }

                val page2Entry = validPages.firstOrNull {
                    it.assignedRole == TemplatePageRole.PAGE_2 ||
                        (it.assignedRole == TemplatePageRole.AUTO && it.qualityReport?.detectedPageIndex == 1)
                }?.let { processedPageCache[it.id] }

                val allExtracted = mutableListOf<ExtractedGlyph>()
                if (page1Entry != null) {
                    allExtracted.addAll(CharacterExtractor.extractPageGlyphs(page1Entry.first, page1Entry.second))
                }
                if (page2Entry != null) {
                    allExtracted.addAll(CharacterExtractor.extractPageGlyphs(page2Entry.first, page2Entry.second))
                }

                // Ensure all expected template boxes appear in the inspection list so missing pages/characters are blatantly visible!
                val extractedById = allExtracted.associateBy { it.id }
                val completeList = TemplateSpec.allCharacterBoxes.map { spec ->
                    extractedById[spec.id] ?: createMissingPlaceholderGlyph(spec)
                }

                val metrics = CharacterExtractor.analyzeNaturalSentences(
                    page2Entry?.first,
                    page2Entry?.second
                )
                completeList to metrics
            }

            _uiState.update {
                it.copy(
                    isProcessingPages = false,
                    processingStatusText = null,
                    extractedGlyphs = extractionResult.first,
                    naturalMetrics = extractionResult.second,
                    createStep = CreateStep.REVIEW,
                    validationReport = null,
                    generationError = null
                )
            }
        }
    }

    private fun createMissingPlaceholderGlyph(spec: com.example.model.TemplateBoxSpec): ExtractedGlyph {
        val emptyBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        return ExtractedGlyph(
            id = spec.id,
            boxSpec = spec,
            assignedChar = spec.character,
            category = spec.category,
            isEssential = spec.isEssential,
            rawCellBitmap = emptyBmp,
            cleanGlyphBitmap = emptyBmp,
            binaryMask = ByteArray(128 * 128),
            inkRatio = 0f,
            baselineNormalized = 0.80f,
            slantDeg = 0f,
            status = GlyphStatus.MISSING,
            issueNote = "Template Page ${spec.pageIndex + 1} was not uploaded."
        )
    }

    fun selectCategory(category: GlyphCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun inspectGlyph(glyph: ExtractedGlyph) {
        _uiState.update { it.copy(inspectedGlyph = glyph) }
    }

    fun dismissInspectedGlyph() {
        _uiState.update { it.copy(inspectedGlyph = null) }
    }

    fun toggleFlagGlyph(glyphId: String) {
        _uiState.update { state ->
            val updated = state.extractedGlyphs.map { g ->
                if (g.id != glyphId) g
                else {
                    val nowFlagged = !g.isFlagged
                    val newStatus = if (nowFlagged) GlyphStatus.FLAGGED else {
                        if (g.inkRatio <= 0f) GlyphStatus.MISSING else GlyphStatus.DETECTED
                    }
                    g.copy(isFlagged = nowFlagged, status = newStatus)
                }
            }
            val updatedInspected = updated.find { it.id == state.inspectedGlyph?.id }
            state.copy(extractedGlyphs = updated, inspectedGlyph = updatedInspected)
        }
    }

    fun reassignGlyphCharacter(glyphId: String, newCharText: String) {
        val ch = newCharText.firstOrNull() ?: return
        _uiState.update { state ->
            val updated = state.extractedGlyphs.map { g ->
                if (g.id == glyphId) g.copy(assignedChar = ch) else g
            }
            val updatedInspected = updated.find { it.id == state.inspectedGlyph?.id }
            state.copy(extractedGlyphs = updated, inspectedGlyph = updatedInspected)
        }
    }

    fun retryGlyphExtraction(glyphId: String, sensitivityOffset: Int) {
        val target = _uiState.value.extractedGlyphs.find { it.id == glyphId } ?: return
        val pageEntry = processedPageCache.values.firstOrNull { it.second.pageIndex == target.boxSpec.pageIndex } ?: return
        viewModelScope.launch {
            val reExtracted = withContext(Dispatchers.Default) {
                CharacterExtractor.extractSingleBox(
                    preprocessed = pageEntry.first,
                    transform = pageEntry.second,
                    box = target.boxSpec,
                    sensitivityOffset = sensitivityOffset.coerceIn(-4, 4)
                ).copy(assignedChar = target.assignedChar)
            }
            _uiState.update { state ->
                val updated = state.extractedGlyphs.map { if (it.id == glyphId) reExtracted else it }
                state.copy(extractedGlyphs = updated, inspectedGlyph = reExtracted)
            }
        }
    }

    fun updateCustomFontName(name: String) {
        _uiState.update { it.copy(customFontName = name) }
    }

    fun requestProceedToGeneration() {
        val state = _uiState.value
        val missingEssential = state.extractedGlyphs.filter {
            it.isEssential && (it.status == GlyphStatus.MISSING || it.status == GlyphStatus.FLAGGED)
        }
        val detectedCount = state.extractedGlyphs.count { it.status == GlyphStatus.DETECTED || it.status == GlyphStatus.UNCLEAR }
        if (detectedCount == 0) {
            _uiState.update {
                it.copy(snackbarMessage = "No handwritten glyphs were detected. Please upload a clearer completed template.")
            }
            return
        }
        if (missingEssential.isNotEmpty()) {
            _uiState.update { it.copy(showMissingGlyphsWarningDialog = true) }
        } else {
            _uiState.update { it.copy(createStep = CreateStep.GENERATE) }
        }
    }

    fun dismissMissingGlyphsWarning(proceedAnyway: Boolean) {
        _uiState.update {
            it.copy(
                showMissingGlyphsWarningDialog = false,
                createStep = if (proceedAnyway) CreateStep.GENERATE else it.createStep
            )
        }
    }

    fun generateFont() {
        val state = _uiState.value
        if (state.isGeneratingFont) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingFont = true,
                    generationError = null,
                    validationReport = null,
                    generationProgress = FontGenerationProgress(1, "Cleaning glyph masks & removing noise...", 0.18f)
                )
            }

            try {
                val metrics = state.naturalMetrics ?: CharacterExtractor.analyzeNaturalSentences(null, null)
                val fontName = state.customFontName.trim().ifEmpty { "Texteract Custom" }

                _uiState.update {
                    it.copy(generationProgress = FontGenerationProgress(2, "Tracing vector contours & quadratic Bezier splines...", 0.45f))
                }

                val built = withContext(Dispatchers.Default) {
                    TrueTypeFontBuilder.buildTtf(fontName, state.extractedGlyphs, metrics)
                }

                _uiState.update {
                    it.copy(generationProgress = FontGenerationProgress(3, "Compiling SFNT tables & writing TrueType font...", 0.72f))
                }

                val tempOut = File(getApplication<Application>().cacheDir, "validate_${System.currentTimeMillis()}.ttf")
                withContext(Dispatchers.IO) { tempOut.writeBytes(built.ttfBytes) }

                _uiState.update {
                    it.copy(generationProgress = FontGenerationProgress(4, "Validating SFNT checksums, cmap & Android rasterizer...", 0.90f))
                }

                val validation = withContext(Dispatchers.IO) {
                    FontValidator.validate(built, tempOut, verifyWithAndroidTypeface = true)
                }
                tempOut.delete()

                if (!validation.isValid) {
                    _uiState.update {
                        it.copy(
                            isGeneratingFont = false,
                            generationProgress = null,
                            validationReport = validation,
                            generationError = validation.errors.firstOrNull() ?: "Font validation failed."
                        )
                    }
                    return@launch
                }

                val savedRecord = repository.saveGeneratedFont(fontName, built.ttfBytes, validation, metrics)
                val composeFamily = loadFontFamilyFromFile(File(savedRecord.filePath))
                val updatedList = repository.listFonts()

                _uiState.update {
                    it.copy(
                        isGeneratingFont = false,
                        generationProgress = FontGenerationProgress(5, "Done!", 1.0f),
                        validationReport = validation,
                        activeGeneratedFont = savedRecord,
                        activeComposeFontFamily = composeFamily,
                        savedFonts = updatedList,
                        createStep = CreateStep.PREVIEW
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGeneratingFont = false,
                        generationProgress = null,
                        generationError = "Font generation failed: ${e.message ?: "Unexpected error"}"
                    )
                }
            }
        }
    }

    fun openSavedFontInPreview(record: GeneratedFontRecord) {
        viewModelScope.launch {
            val file = File(record.filePath)
            if (!file.exists()) {
                _uiState.update { it.copy(snackbarMessage = "Font file not found on disk.") }
                refreshSavedFonts()
                return@launch
            }
            val family = loadFontFamilyFromFile(file)
            if (family == null) {
                _uiState.update { it.copy(snackbarMessage = "Could not load TTF file for preview.") }
                return@launch
            }
            _uiState.update {
                it.copy(
                    activeGeneratedFont = record,
                    activeComposeFontFamily = family,
                    currentTab = AppTab.CREATE,
                    createStep = CreateStep.PREVIEW
                )
            }
        }
    }

    fun loadFontFamilyFromFile(file: File): FontFamily? {
        return try {
            val typeface = Typeface.createFromFile(file)
            FontFamily(typeface)
        } catch (_: Exception) {
            null
        }
    }

    fun updatePreviewText(text: String) {
        _uiState.update { it.copy(previewText = text) }
    }

    fun updatePreviewFontSize(sizeSp: Float) {
        _uiState.update { it.copy(previewFontSizeSp = sizeSp.coerceIn(14f, 64f)) }
    }

    fun togglePreviewBackground() {
        _uiState.update { it.copy(previewLightPaper = !it.previewLightPaper) }
    }

    fun resetPreviewText() {
        _uiState.update { it.copy(previewText = "", previewFontSizeSp = 28f) }
    }

    fun exportFontToUri(record: GeneratedFontRecord, destination: Uri) {
        viewModelScope.launch {
            try {
                repository.copyFontToUri(File(record.filePath), destination)
                _uiState.update { it.copy(snackbarMessage = "Saved \"${record.fontName}.ttf\"!") }
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Download failed: ${e.message}") }
            }
        }
    }

    fun createShareFontIntent(record: GeneratedFontRecord) =
        repository.createShareFontIntent(File(record.filePath), record.fontName)

    fun refreshSavedFonts() {
        viewModelScope.launch {
            val list = repository.listFonts()
            _uiState.update { it.copy(savedFonts = list) }
        }
    }

    fun deleteSavedFont(id: String) {
        viewModelScope.launch {
            repository.deleteFont(id)
            val updated = repository.listFonts()
            _uiState.update { state ->
                val clearActive = state.activeGeneratedFont?.id == id
                state.copy(
                    savedFonts = updated,
                    activeGeneratedFont = if (clearActive) null else state.activeGeneratedFont,
                    activeComposeFontFamily = if (clearActive) null else state.activeComposeFontFamily,
                    snackbarMessage = "Font deleted."
                )
            }
        }
    }

    fun deleteAllSamplesAndFonts() {
        viewModelScope.launch {
            repository.deleteAllData()
            processedPageCache.clear()
            _uiState.update {
                it.copy(
                    uploadedPages = emptyList(),
                    extractedGlyphs = emptyList(),
                    naturalMetrics = null,
                    validationReport = null,
                    activeGeneratedFont = null,
                    activeComposeFontFamily = null,
                    savedFonts = emptyList(),
                    createStep = CreateStep.UPLOAD,
                    snackbarMessage = "All uploaded handwriting samples and generated fonts have been deleted."
                )
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
