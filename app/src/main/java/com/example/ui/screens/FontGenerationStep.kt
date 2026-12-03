package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ExtractedGlyph
import com.example.model.FontGenerationProgress
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.TexteractBorder
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TexteractSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletBright
import com.example.ui.theme.VioletPrimary

@Composable
fun FontGenerationStep(
    customFontName: String,
    extractedGlyphs: List<ExtractedGlyph>,
    naturalMetrics: NaturalWritingMetrics?,
    isGenerating: Boolean,
    progress: FontGenerationProgress?,
    generationError: String?,
    onFontNameChanged: (String) -> Unit,
    onGenerateClick: () -> Unit,
    onBackToReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val readyCount = extractedGlyphs.count { it.status == GlyphStatus.DETECTED || it.status == GlyphStatus.UNCLEAR }
    val missingCount = extractedGlyphs.size - readyCount

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Step 4 — Font Generation Engine",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Vectorize extracted glyphs into quadratic TrueType outlines and compile your installable .ttf file.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = TexteractSurface,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = customFontName,
                        onValueChange = onFontNameChanged,
                        label = { Text("Font Family Name") },
                        placeholder = { Text("Texteract Custom") },
                        singleLine = true,
                        enabled = !isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_font_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetaInfoBox(
                            label = "Style",
                            value = "Regular",
                            modifier = Modifier.weight(1f)
                        )
                        MetaInfoBox(
                            label = "Format",
                            value = "TrueType (.ttf)",
                            modifier = Modifier.weight(1f)
                        )
                        MetaInfoBox(
                            label = "Coverage",
                            value = "$readyCount / ${extractedGlyphs.size}",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (missingCount > 0) {
                        Text(
                            text = "$missingCount unextracted characters will fall back to spacing without phantom glyphs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    if (naturalMetrics != null && naturalMetrics.analyzedSentencesCount > 0) {
                        Text(
                            text = "Spacing & vertical metrics calibrated from ${naturalMetrics.analyzedSentencesCount} natural handwriting sentences.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VioletBright
                        )
                    }
                }
            }

            if (isGenerating && progress != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TexteractSurfaceElevated,
                    border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFF5F3FF),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Image(
                                    painter = painterResource(id = R.drawable.texteract_icon_mark),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        Text(
                            text = progress.stageTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            color = VioletPrimary,
                            trackColor = TexteractBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                    }
                }
            }

            if (generationError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusErrorBg,
                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = StatusError)
                        Text(
                            text = generationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onBackToReview,
                    enabled = !isGenerating,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TexteractBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Inspect")
                }

                Button(
                    onClick = onGenerateClick,
                    enabled = !isGenerating && readyCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                    modifier = Modifier
                        .weight(1.7f)
                        .height(52.dp)
                        .testTag("generate_font_button")
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isGenerating) "Compiling TTF..." else "Build TrueType Font")
                }
            }
        }
    }
}

@Composable
private fun MetaInfoBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = TexteractSurfaceElevated,
        border = BorderStroke(1.dp, TexteractBorder)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
        }
    }
}
