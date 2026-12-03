package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.model.CreateStep
import com.example.model.TemplateSpec
import com.example.ui.TexteractViewModel
import com.example.ui.components.CreateStepperHeader
import com.example.ui.components.TemplatePreviewDialog
import com.example.ui.components.TexteractTopBar
import com.example.ui.screens.CharacterReviewStep
import com.example.ui.screens.FontGenerationStep
import com.example.ui.screens.FontPreviewDownloadStep
import com.example.ui.screens.HelpScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HowItWorksScreen
import com.example.ui.screens.MyFontsScreen
import com.example.ui.screens.UploadSamplesStep
import com.example.ui.theme.TexteractBg
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.VioletBright
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.TexteractTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TexteractTheme {
                TexteractApp()
            }
        }
    }
}

private data class NavItem(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun TexteractApp(viewModel: TexteractViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val saveTemplatePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.exportTemplatePdfToUri(uri)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    // Ensure hardware back navigates smoothly across sub-steps and dialogs
    val hasBackTarget = state.showTemplatePreviewDialog ||
        state.inspectedGlyph != null ||
        state.currentTab != AppTab.HOME
    BackHandler(enabled = hasBackTarget) {
        viewModel.handleBackPress()
    }

    val navItems = remember {
        listOf(
            NavItem(AppTab.HOME, Icons.Filled.Home, Icons.Outlined.Home),
            NavItem(AppTab.CREATE, Icons.Filled.Create, Icons.Outlined.Create),
            NavItem(AppTab.MY_FONTS, Icons.Filled.FolderSpecial, Icons.Outlined.FolderSpecial),
            NavItem(AppTab.HOW_IT_WORKS, Icons.Filled.Info, Icons.Outlined.Info),
            NavItem(AppTab.HELP, Icons.AutoMirrored.Filled.HelpOutline, Icons.AutoMirrored.Filled.HelpOutline)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = TexteractBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TexteractTopBar(
                    onLogoClick = { viewModel.selectTab(AppTab.HOME) },
                    onTemplateClick = { viewModel.openTemplatePreview() },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = TexteractSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        navItems.forEach { item ->
                            val selected = state.currentTab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = VioletBright,
                                    selectedTextColor = VioletBright,
                                    indicatorColor = VioletContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = TexteractSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        navItems.forEach { item ->
                            val selected = state.currentTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label
                                    )
                                },
                                label = { Text(item.tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = VioletBright,
                                    selectedTextColor = VioletBright,
                                    indicatorColor = VioletContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("rail_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    AnimatedContent(targetState = state.currentTab, label = "tab_transition") { tab ->
                        when (tab) {
                            AppTab.HOME -> HomeScreen(
                                savedFontsCount = state.savedFonts.size,
                                onCreateFontClick = { viewModel.startCreateFlow() },
                                onDownloadTemplateClick = {
                                    saveTemplatePdfLauncher.launch(TemplateSpec.TEMPLATE_DOWNLOAD_FILENAME)
                                },
                                onPreviewTemplateClick = { viewModel.openTemplatePreview() },
                                onOpenMyFontsClick = { viewModel.selectTab(AppTab.MY_FONTS) }
                            )

                            AppTab.CREATE -> Column(modifier = Modifier.fillMaxSize()) {
                                CreateStepperHeader(
                                    currentStep = state.createStep,
                                    onStepSelected = { viewModel.navigateCreateStep(it) },
                                    canNavigateToStep = { target ->
                                        when (target) {
                                            CreateStep.UPLOAD -> true
                                            CreateStep.REVIEW -> state.extractedGlyphs.isNotEmpty()
                                            CreateStep.GENERATE -> state.extractedGlyphs.isNotEmpty()
                                            CreateStep.PREVIEW -> state.activeGeneratedFont != null
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )

                                AnimatedContent(
                                    targetState = state.createStep,
                                    label = "step_transition",
                                    modifier = Modifier.weight(1f)
                                ) { step ->
                                    when (step) {
                                        CreateStep.UPLOAD -> UploadSamplesStep(
                                            uploadedPages = state.uploadedPages,
                                            ownershipConfirmed = state.ownershipConfirmed,
                                            isProcessing = state.isProcessingPages,
                                            processingStatusText = state.processingStatusText,
                                            uploadErrorMessage = state.uploadErrorMessage,
                                            createCameraUri = { viewModel.createTempCameraUri() },
                                            onUrisAdded = { uris, replaceId -> viewModel.addUploadedUris(uris, replaceId) },
                                            onRoleChanged = { id, role -> viewModel.updatePageRole(id, role) },
                                            onRemovePage = { viewModel.removeUploadedPage(it) },
                                            onOwnershipChanged = { viewModel.setOwnershipConfirmed(it) },
                                            onPreviewTemplate = { viewModel.openTemplatePreview() },
                                            onProcessAndExtract = { viewModel.processSamplesAndExtractCharacters() }
                                        )

                                        CreateStep.REVIEW -> CharacterReviewStep(
                                            extractedGlyphs = state.extractedGlyphs,
                                            naturalMetrics = state.naturalMetrics,
                                            selectedCategory = state.selectedCategory,
                                            inspectedGlyph = state.inspectedGlyph,
                                            showMissingWarningDialog = state.showMissingGlyphsWarningDialog,
                                            onSelectCategory = { viewModel.selectCategory(it) },
                                            onInspectGlyph = { viewModel.inspectGlyph(it) },
                                            onDismissInspect = { viewModel.dismissInspectedGlyph() },
                                            onToggleFlag = { viewModel.toggleFlagGlyph(it) },
                                            onReassignChar = { id, ch -> viewModel.reassignGlyphCharacter(id, ch) },
                                            onRetryExtraction = { id, sens -> viewModel.retryGlyphExtraction(id, sens) },
                                            onBackToUpload = { viewModel.navigateCreateStep(CreateStep.UPLOAD) },
                                            onRequestContinue = { viewModel.requestProceedToGeneration() },
                                            onDismissMissingWarning = { proceed -> viewModel.dismissMissingGlyphsWarning(proceed) }
                                        )

                                        CreateStep.GENERATE -> FontGenerationStep(
                                            customFontName = state.customFontName,
                                            extractedGlyphs = state.extractedGlyphs,
                                            naturalMetrics = state.naturalMetrics,
                                            isGenerating = state.isGeneratingFont,
                                            progress = state.generationProgress,
                                            generationError = state.generationError,
                                            onFontNameChanged = { viewModel.updateCustomFontName(it) },
                                            onGenerateClick = { viewModel.generateFont() },
                                            onBackToReview = { viewModel.navigateCreateStep(CreateStep.REVIEW) }
                                        )

                                        CreateStep.PREVIEW -> FontPreviewDownloadStep(
                                            fontRecord = state.activeGeneratedFont,
                                            composeFontFamily = state.activeComposeFontFamily,
                                            validationReport = state.validationReport,
                                            previewText = state.previewText,
                                            previewFontSizeSp = state.previewFontSizeSp,
                                            previewLightPaper = state.previewLightPaper,
                                            onPreviewTextChanged = { viewModel.updatePreviewText(it) },
                                            onPreviewFontSizeChanged = { viewModel.updatePreviewFontSize(it) },
                                            onToggleBackground = { viewModel.togglePreviewBackground() },
                                            onResetPreview = { viewModel.resetPreviewText() },
                                            onExportTtf = { rec, uri -> viewModel.exportFontToUri(rec, uri) },
                                            onShareTtf = { rec ->
                                                val intent = Intent.createChooser(
                                                    viewModel.createShareFontIntent(rec),
                                                    "Share ${rec.fontName}.ttf"
                                                )
                                                context.startActivity(intent)
                                            },
                                            onBackToInspect = { viewModel.navigateCreateStep(CreateStep.REVIEW) }
                                        )
                                    }
                                }
                            }

                            AppTab.MY_FONTS -> MyFontsScreen(
                                fonts = state.savedFonts,
                                loadFontFamily = { file -> viewModel.loadFontFamilyFromFile(file) },
                                onCreateNewFont = { viewModel.startCreateFlow() },
                                onPreviewFont = { viewModel.openSavedFontInPreview(it) },
                                onExportFont = { rec, uri -> viewModel.exportFontToUri(rec, uri) },
                                onShareFont = { rec ->
                                    val intent = Intent.createChooser(
                                        viewModel.createShareFontIntent(rec),
                                        "Share ${rec.fontName}.ttf"
                                    )
                                    context.startActivity(intent)
                                },
                                onDeleteFont = { viewModel.deleteSavedFont(it) },
                                onDeleteAllData = { viewModel.deleteAllSamplesAndFonts() }
                            )

                            AppTab.HOW_IT_WORKS -> HowItWorksScreen(
                                templatePages = state.templatePreviewPages,
                                isLoading = state.isTemplatePreviewLoading,
                                onDownloadTemplate = {
                                    saveTemplatePdfLauncher.launch(TemplateSpec.TEMPLATE_DOWNLOAD_FILENAME)
                                },
                                onShareTemplate = {
                                    val intent = Intent.createChooser(
                                        viewModel.getShareTemplateIntent(),
                                        "Share Texteract Template PDF"
                                    )
                                    context.startActivity(intent)
                                },
                                onStartCreate = { viewModel.startCreateFlow() }
                            )

                            AppTab.HELP -> HelpScreen(
                                onDeleteAllData = { viewModel.deleteAllSamplesAndFonts() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showTemplatePreviewDialog) {
        TemplatePreviewDialog(
            pages = state.templatePreviewPages,
            isLoading = state.isTemplatePreviewLoading,
            onDismiss = { viewModel.closeTemplatePreview() },
            onDownloadPdf = {
                saveTemplatePdfLauncher.launch(TemplateSpec.TEMPLATE_DOWNLOAD_FILENAME)
            },
            onSharePdf = {
                val intent = Intent.createChooser(
                    viewModel.getShareTemplateIntent(),
                    "Share Texteract Template PDF"
                )
                context.startActivity(intent)
            }
        )
    }
}
