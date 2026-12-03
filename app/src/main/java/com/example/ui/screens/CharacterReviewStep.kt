package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.model.ExtractedGlyph
import com.example.model.GlyphCategory
import com.example.model.GlyphStatus
import com.example.model.NaturalWritingMetrics
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.TexteractBg
import com.example.ui.theme.TexteractBorder
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TexteractSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletBright
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletPrimary
import kotlin.math.roundToInt

@Composable
fun CharacterReviewStep(
    extractedGlyphs: List<ExtractedGlyph>,
    naturalMetrics: NaturalWritingMetrics?,
    selectedCategory: GlyphCategory,
    inspectedGlyph: ExtractedGlyph?,
    showMissingWarningDialog: Boolean,
    onSelectCategory: (GlyphCategory) -> Unit,
    onInspectGlyph: (ExtractedGlyph) -> Unit,
    onDismissInspect: () -> Unit,
    onToggleFlag: (String) -> Unit,
    onReassignChar: (String, String) -> Unit,
    onRetryExtraction: (String, Int) -> Unit,
    onBackToUpload: () -> Unit,
    onRequestContinue: () -> Unit,
    onDismissMissingWarning: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryGlyphs = remember(extractedGlyphs, selectedCategory) {
        extractedGlyphs.filter { it.category == selectedCategory }
    }
    val detectedTotal = remember(extractedGlyphs) {
        extractedGlyphs.count { it.status == GlyphStatus.DETECTED || it.status == GlyphStatus.UNCLEAR }
    }
    val missingEssential = remember(extractedGlyphs) {
        extractedGlyphs.filter { it.isEssential && (it.status == GlyphStatus.MISSING || it.status == GlyphStatus.FLAGGED) }
    }
    val unclearCount = remember(extractedGlyphs) {
        extractedGlyphs.count { it.status == GlyphStatus.UNCLEAR }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Step 3 — Character Inspection",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "$detectedTotal / ${extractedGlyphs.size} glyphs extracted • Tap any character to inspect or fix",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = onBackToUpload,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, TexteractBorder)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-upload")
                }
            }

            // Natural Writing Metrics Card (from Page 2 sentences)
            if (naturalMetrics != null) {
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
                            text = "Natural Handwriting Analysis",
                            style = MaterialTheme.typography.titleSmall,
                            color = VioletBright
                        )
                        Text(
                            text = naturalMetrics.summaryNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPill(
                                label = "Slant",
                                value = "${"%.1f".format(naturalMetrics.slantAngleDeg)}°",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "Height",
                                value = "${(naturalMetrics.avgLetterHeightRatio * 100).roundToInt()}%",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "Stroke",
                                value = "${"%.1f".format(naturalMetrics.avgStrokeWidthPx)}px",
                                modifier = Modifier.weight(1f)
                            )
                            MetricPill(
                                label = "Spacing",
                                value = "${(naturalMetrics.wordSpacingRatio * 100).roundToInt()}%",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Missing or Unclear Warning Banner
            if (missingEssential.isNotEmpty() || unclearCount > 0) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusWarningBg,
                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusWarning)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = buildString {
                                    if (missingEssential.isNotEmpty()) {
                                        append("${missingEssential.size} essential glyphs missing or flagged")
                                    }
                                    if (unclearCount > 0) {
                                        if (isNotEmpty()) append(" • ")
                                        append("$unclearCount unclear")
                                    }
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusWarning
                            )
                            Text(
                                text = if (missingEssential.isNotEmpty()) {
                                    "Missing: ${missingEssential.take(14).joinToString(" ") { it.assignedChar.toString() }}" +
                                        (if (missingEssential.size > 14) "…" else "") +
                                        ". Upload missing pages or tap tiles to adjust sensitivity."
                                } else {
                                    "Tap highlighted tiles to inspect and retry threshold sensitivity."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlyphCategory.entries.forEach { cat ->
                    val list = extractedGlyphs.filter { it.category == cat }
                    val okCount = list.count { it.status == GlyphStatus.DETECTED }
                    val selected = cat == selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCategory(cat) },
                        label = { Text("${cat.displayName} ($okCount/${list.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VioletContainer,
                            selectedLabelColor = VioletBright
                        ),
                        modifier = Modifier.testTag("category_chip_${cat.name.lowercase()}")
                    )
                }
            }

            // Responsive Glyph Grid
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = when {
                    maxWidth >= 600.dp -> 7
                    maxWidth >= 420.dp -> 5
                    else -> 4
                }
                val rows = categoryGlyphs.chunked(cols)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { glyph ->
                                GlyphTile(
                                    glyph = glyph,
                                    onClick = { onInspectGlyph(glyph) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Navigation Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onBackToUpload,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TexteractBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upload")
                }

                Button(
                    onClick = onRequestContinue,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                    modifier = Modifier
                        .weight(1.6f)
                        .height(50.dp)
                        .testTag("continue_to_generate_button")
                ) {
                    Text("Generate Font")
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if (inspectedGlyph != null) {
        GlyphInspectionDialog(
            glyph = inspectedGlyph,
            onDismiss = onDismissInspect,
            onToggleFlag = { onToggleFlag(inspectedGlyph.id) },
            onReassignChar = { newCh -> onReassignChar(inspectedGlyph.id, newCh) },
            onRetry = { sensitivity -> onRetryExtraction(inspectedGlyph.id, sensitivity) }
        )
    }

    if (showMissingWarningDialog) {
        AlertDialog(
            onDismissRequest = { onDismissMissingWarning(false) },
            containerColor = TexteractSurface,
            title = {
                Text("Essential Glyphs Missing", color = TextPrimary)
            },
            text = {
                Text(
                    text = "${missingEssential.size} essential characters (${missingEssential.take(10).joinToString(" ") { it.assignedChar.toString() }}${if (missingEssential.size > 10) "…" else ""}) are missing or flagged. Missing glyphs will fall back to blank spacing in the generated font. Do you want to re-upload/fix them first, or continue with partial coverage?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { onDismissMissingWarning(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary)
                ) {
                    Text("Continue Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { onDismissMissingWarning(false) }) {
                    Text("Inspect Glyphs", color = VioletBright)
                }
            }
        )
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = TexteractSurfaceElevated,
        border = BorderStroke(1.dp, TexteractBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}

@Composable
private fun GlyphTile(
    glyph: ExtractedGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (glyph.status) {
        GlyphStatus.DETECTED -> StatusSuccess
        GlyphStatus.UNCLEAR -> StatusWarning
        GlyphStatus.MISSING -> StatusError
        GlyphStatus.FLAGGED -> StatusError
    }
    Surface(
        modifier = modifier
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("glyph_tile_${glyph.id}"),
        shape = RoundedCornerShape(12.dp),
        color = TexteractSurface,
        border = BorderStroke(
            1.dp,
            if (glyph.status == GlyphStatus.DETECTED) TexteractBorder else statusColor.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = glyph.assignedChar.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(2.dp)
                    .background(TexteractBg, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (glyph.status == GlyphStatus.MISSING) {
                    Text("—", style = MaterialTheme.typography.titleMedium, color = TextMuted)
                } else {
                    Image(
                        bitmap = glyph.cleanGlyphBitmap.asImageBitmap(),
                        contentDescription = "Extracted glyph ${glyph.assignedChar}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GlyphInspectionDialog(
    glyph: ExtractedGlyph,
    onDismiss: () -> Unit,
    onToggleFlag: () -> Unit,
    onReassignChar: (String) -> Unit,
    onRetry: (Int) -> Unit
) {
    var charInput by remember(glyph.id, glyph.assignedChar) { mutableStateOf(glyph.assignedChar.toString()) }
    var sensitivity by remember(glyph.id, glyph.sensitivityOffset) { mutableIntStateOf(glyph.sensitivityOffset) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TexteractSurface,
            border = BorderStroke(1.dp, TexteractBorder)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inspect Character '${glyph.assignedChar}'",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                // Side-by-side raw cell vs cleaned glyph
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Original Cell", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(Color.White, RoundedCornerShape(12.dp))
                                .border(1.dp, TexteractBorder, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = glyph.rawCellBitmap.asImageBitmap(),
                                contentDescription = "Original cell crop",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(4.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Isolated Glyph", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(TexteractBg, RoundedCornerShape(12.dp))
                                .border(1.dp, TexteractBorder, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = glyph.cleanGlyphBitmap.asImageBitmap(),
                                contentDescription = "Isolated glyph preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Status: ${glyph.status.label} • Ink coverage: ${(glyph.inkRatio * 100).roundToInt()}%" +
                        (if (glyph.issueNote != null) "\n${glyph.issueNote}" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (glyph.status == GlyphStatus.DETECTED) TextSecondary else StatusWarning
                )

                // Re-extract threshold sensitivity
                Column {
                    Text(
                        text = "Ink Sensitivity: ${if (sensitivity > 0) "+$sensitivity" else sensitivity}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                    Slider(
                        value = sensitivity.toFloat(),
                        onValueChange = { sensitivity = it.roundToInt() },
                        valueRange = -4f..4f,
                        steps = 7,
                        colors = SliderDefaults.colors(thumbColor = VioletPrimary, activeTrackColor = VioletPrimary)
                    )
                    OutlinedButton(
                        onClick = { onRetry(sensitivity) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TexteractBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Extraction")
                    }
                }

                // Reassign character mapping
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = charInput,
                        onValueChange = { if (it.length <= 1) charInput = it },
                        label = { Text("Mapped Character") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (charInput.isNotEmpty()) onReassignChar(charInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Apply")
                    }
                }

                OutlinedButton(
                    onClick = onToggleFlag,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (glyph.isFlagged) StatusSuccess else StatusError),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = if (glyph.isFlagged) StatusSuccess else StatusError,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (glyph.isFlagged) "Unflag Glyph" else "Flag as Incorrect",
                        color = if (glyph.isFlagged) StatusSuccess else StatusError
                    )
                }
            }
        }
    }
}
