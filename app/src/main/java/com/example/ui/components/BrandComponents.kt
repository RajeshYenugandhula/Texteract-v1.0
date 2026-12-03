package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.CreateStep
import com.example.ui.theme.TexteractBorder
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TexteractSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletBright
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletDeep
import com.example.ui.theme.VioletPrimary

/**
 * Displays the exact uploaded Texteract logo on a clean light badge surface so the
 * original dark wordmark and purple pen artwork remain crisp on the dark UI.
 */
@Composable
fun TexteractFullLogoCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFFF6F4FF),
        border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.35f)),
        shadowElevation = 6.dp
    ) {
        Image(
            painter = painterResource(id = R.drawable.texteract_logo),
            contentDescription = stringResource(R.string.cd_texteract_logo),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .height(76.dp)
        )
    }
}

@Composable
fun TexteractTopBar(
    onLogoClick: () -> Unit,
    onTemplateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = TexteractSurface,
        border = BorderStroke(1.dp, TexteractBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onLogoClick)
                    .padding(end = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF5F3FF),
                    modifier = Modifier.size(36.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.texteract_icon_mark),
                        contentDescription = stringResource(R.string.cd_texteract_mark),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.padding(4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Handwriting to Font",
                        style = MaterialTheme.typography.labelSmall,
                        color = VioletBright
                    )
                }
            }

            OutlinedButton(
                onClick = onTemplateClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, TexteractBorder),
                modifier = Modifier.testTag("topbar_template_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = VioletBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Template PDF",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CreateStepperHeader(
    currentStep: CreateStep,
    onStepSelected: (CreateStep) -> Unit,
    canNavigateToStep: (CreateStep) -> Boolean,
    modifier: Modifier = Modifier
) {
    val steps = CreateStep.entries
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TexteractSurfaceElevated, RoundedCornerShape(14.dp))
            .border(1.dp, TexteractBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEach { step ->
            val isCurrent = step == currentStep
            val isCompleted = step.stepNumber < currentStep.stepNumber
            val clickable = canNavigateToStep(step)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (clickable) Modifier.clickable { onStepSelected(step) } else Modifier
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCurrent -> Brush.linearGradient(listOf(VioletDeep, VioletPrimary))
                                isCompleted -> Brush.linearGradient(listOf(VioletContainer, VioletContainer))
                                else -> Brush.linearGradient(listOf(TexteractBorder, TexteractBorder))
                            }
                        )
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = VioletBright,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Text(
                            text = step.stepNumber.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) Color.White else TextMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = step.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        isCurrent -> TextPrimary
                        isCompleted -> VioletBright
                        else -> TextMuted
                    },
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TemplatePreviewDialog(
    pages: List<Bitmap>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onDownloadPdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(22.dp),
            color = TexteractSurface,
            border = BorderStroke(1.dp, TexteractBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Official Template v1.0",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "2 A4 pages • Write naturally with one dark pen",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close preview",
                            tint = TextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VioletContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = "Tips: Print both pages on A4 paper and write naturally using the same dark pen throughout. Do not trace, stylize, or deliberately alter your handwriting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = VioletPrimary)
                        }
                    } else {
                        pages.forEachIndexed { idx, bmp ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (idx == 0) "Page 1 — Uppercase A–Z & Lowercase a–z"
                                    else "Page 2 — Numbers 0–9, Symbols & Natural Sentences",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = VioletBright
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, TexteractBorder)
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Template page ${idx + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSharePdf,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TexteractBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share / Print")
                    }
                    Button(
                        onClick = onDownloadPdf,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dialog_save_template_pdf")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF")
                    }
                }
            }
        }
    }
}
