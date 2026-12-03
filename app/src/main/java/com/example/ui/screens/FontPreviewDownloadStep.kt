package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.FontValidationReport
import com.example.model.GeneratedFontRecord
import com.example.ui.theme.PreviewInkDark
import com.example.ui.theme.PreviewPaperLight
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessBg
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TexteractBorder
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TexteractSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletBright
import com.example.ui.theme.VioletPrimary
import kotlin.math.roundToInt

@Composable
fun FontPreviewDownloadStep(
    fontRecord: GeneratedFontRecord?,
    composeFontFamily: FontFamily?,
    validationReport: FontValidationReport?,
    previewText: String,
    previewFontSizeSp: Float,
    previewLightPaper: Boolean,
    onPreviewTextChanged: (String) -> Unit,
    onPreviewFontSizeChanged: (Float) -> Unit,
    onToggleBackground: () -> Unit,
    onResetPreview: () -> Unit,
    onExportTtf: (GeneratedFontRecord, android.net.Uri) -> Unit,
    onShareTtf: (GeneratedFontRecord) -> Unit,
    onBackToInspect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("font/ttf")
    ) { uri ->
        if (uri != null && fontRecord != null) {
            onExportTtf(fontRecord, uri)
        }
    }

    if (fontRecord == null || composeFontFamily == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("No generated font loaded yet.", color = TextSecondary)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onBackToInspect) { Text("Back to Inspection") }
        }
        return
    }

    val previewBg = if (previewLightPaper) PreviewPaperLight else TexteractSurface
    val previewFg = if (previewLightPaper) PreviewInkDark else TextPrimary
    val previewSubFg = if (previewLightPaper) PreviewInkDark.copy(alpha = 0.6f) else TextSecondary

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Success Banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StatusSuccessBg,
                border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusSuccess)
                    Column {
                        Text(
                            text = stringResource(R.string.font_ready_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Digital vector approximation of your handwriting • Validated TrueType (.ttf)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Live Interactive Text Editor using actual TTF FontFamily
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = previewBg,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Live Handwriting Preview",
                            style = MaterialTheme.typography.titleSmall,
                            color = previewSubFg
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleBackground) {
                                Icon(
                                    imageVector = if (previewLightPaper) Icons.Default.DarkMode else Icons.Default.LightMode,
                                    contentDescription = "Toggle light or dark preview paper",
                                    tint = VioletPrimary
                                )
                            }
                            TextButton(onClick = onResetPreview) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = previewText,
                        onValueChange = onPreviewTextChanged,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.preview_placeholder),
                                style = TextStyle(
                                    fontFamily = composeFontFamily,
                                    fontSize = previewFontSizeSp.sp,
                                    color = previewSubFg.copy(alpha = 0.65f)
                                )
                            )
                        },
                        textStyle = TextStyle(
                            fontFamily = composeFontFamily,
                            fontSize = previewFontSizeSp.sp,
                            lineHeight = (previewFontSizeSp * 1.35f).sp,
                            color = previewFg
                        ),
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VioletPrimary.copy(alpha = 0.6f),
                            unfocusedBorderColor = TexteractBorder.copy(alpha = 0.4f),
                            focusedTextColor = previewFg,
                            unfocusedTextColor = previewFg,
                            cursorColor = VioletPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_font_preview_input")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${previewFontSizeSp.roundToInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = previewSubFg
                        )
                        Slider(
                            value = previewFontSizeSp,
                            onValueChange = onPreviewFontSizeChanged,
                            valueRange = 16f..60f,
                            colors = SliderDefaults.colors(thumbColor = VioletPrimary, activeTrackColor = VioletPrimary),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Full Specimen Showcase rendered with the actual generated TTF font
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = previewBg,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Character & Sentence Specimen",
                        style = MaterialTheme.typography.titleSmall,
                        color = previewSubFg
                    )
                    SpecimenBlock("Uppercase", "A B C D E F G H I J K L M N O P Q R S T U V W X Y Z", composeFontFamily, previewFg, previewSubFg)
                    HorizontalDivider(color = TexteractBorder.copy(alpha = 0.35f))
                    SpecimenBlock("Lowercase", "a b c d e f g h i j k l m n o p q r s t u v w x y z", composeFontFamily, previewFg, previewSubFg)
                    HorizontalDivider(color = TexteractBorder.copy(alpha = 0.35f))
                    SpecimenBlock("Numbers & Symbols", "0 1 2 3 4 5 6 7 8 9  ! ? @ # $ % & * ( ) - + = / \\ : ; ' \" , . _ [ ] { } < >", composeFontFamily, previewFg, previewSubFg)
                    HorizontalDivider(color = TexteractBorder.copy(alpha = 0.35f))
                    SpecimenBlock(
                        "Sample Sentences",
                        "The quick brown fox jumps over the lazy dog.\nPack my box with five dozen liquor jugs.\nBright stars shine quietly while curious students explore amazing ideas.",
                        composeFontFamily,
                        previewFg,
                        previewSubFg
                    )
                }
            }

            // Validation Report Card
            if (validationReport != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TexteractSurface,
                    border = BorderStroke(1.dp, TexteractBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Font Validation Report",
                            style = MaterialTheme.typography.titleSmall,
                            color = VioletBright
                        )
                        Text(
                            text = "SFNT tables: ${if (validationReport.sfntChecksPassed) "Verified" else "Failed"} • " +
                                "Android Typeface load: ${if (validationReport.typefaceLoadVerified) "Passed" else "Failed"} • " +
                                "Coverage: ${validationReport.generatedGlyphsCount}/${validationReport.totalExpectedGlyphs} glyphs",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        if (validationReport.warnings.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = StatusWarningBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = validationReport.warnings.joinToString("\n"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Download Section
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = TexteractSurface,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = fontRecord.fontName,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "TrueType Font (.ttf) • ${(fontRecord.fileSizeBytes / 1024.0).roundToInt().coerceAtLeast(1)} KB • ${fontRecord.generatedGlyphsCount}/${fontRecord.totalExpectedGlyphs} glyphs",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = StatusSuccessBg
                        ) {
                            Text(
                                text = "Validated",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusSuccess,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val fileName = fontRecord.fontName.replace(Regex("[^A-Za-z0-9_\\-]"), "_") + ".ttf"
                                createDocLauncher.launch(fileName)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                            modifier = Modifier
                                .weight(1.4f)
                                .height(50.dp)
                                .testTag("download_ttf_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download TTF")
                        }

                        OutlinedButton(
                            onClick = { onShareTtf(fontRecord) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, TexteractBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }

                    OutlinedButton(
                        onClick = onBackToInspect,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TexteractBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Return to Character Inspection")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecimenBlock(
    title: String,
    sample: String,
    fontFamily: FontFamily,
    fg: Color,
    subFg: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelSmall, color = subFg)
        Text(
            text = sample,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = 23.sp,
                lineHeight = 32.sp,
                color = fg
            )
        )
    }
}
