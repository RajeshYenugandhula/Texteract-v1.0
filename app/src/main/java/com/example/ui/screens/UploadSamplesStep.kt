package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.TemplatePageRole
import com.example.model.UploadedSamplePage
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorBg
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
import com.example.ui.theme.VioletContainer
import com.example.ui.theme.VioletPrimary
import kotlin.math.roundToInt

@Composable
fun UploadSamplesStep(
    uploadedPages: List<UploadedSamplePage>,
    ownershipConfirmed: Boolean,
    isProcessing: Boolean,
    processingStatusText: String?,
    uploadErrorMessage: String?,
    createCameraUri: () -> android.net.Uri,
    onUrisAdded: (List<android.net.Uri>, replacePageId: String?) -> Unit,
    onRoleChanged: (String, TemplatePageRole) -> Unit,
    onRemovePage: (String) -> Unit,
    onOwnershipChanged: (Boolean) -> Unit,
    onPreviewTemplate: () -> Unit,
    onProcessAndExtract: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingReplaceId by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val multiDocPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onUrisAdded(uris, null)
        }
    }

    val singleDocReplacePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val replaceId = pendingReplaceId
        pendingReplaceId = null
        if (uri != null) {
            onUrisAdded(listOf(uri), replaceId)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onUrisAdded(uris, null)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            onUrisAdded(listOf(uri), null)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Step 2 — Upload Handwriting Samples",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.upload_instruction),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            // Upload Dropzone Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = !isProcessing) {
                        multiDocPicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf"))
                    }
                    .padding(2.dp)
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRoundRect(
                        color = VioletPrimary.copy(alpha = 0.55f),
                        style = Stroke(
                            width = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                        ),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                    )
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TexteractSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VioletContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.CloudUpload,
                                    contentDescription = null,
                                    tint = VioletBright,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Text(
                            text = "Select scanned pages or photos",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Supports JPG, JPEG, PNG, and multi-page PDF • Official 2-page template",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    multiDocPicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf"))
                                },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pick_files_button")
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Files / PDF", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, TexteractBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pick_photos_button")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Photos", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    val uri = createCameraUri()
                                    pendingCameraUri = uri
                                    cameraLauncher.launch(uri)
                                },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, TexteractBorder),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("take_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = "Take photo",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        TextButton(onClick = onPreviewTemplate) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = VioletBright, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("View official 2-page template layout", color = VioletBright)
                        }
                    }
                }
            }

            if (isProcessing) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TexteractSurfaceElevated,
                    border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = VioletPrimary,
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = processingStatusText ?: "Preprocessing & checking template boundaries...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (uploadErrorMessage != null) {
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
                            text = uploadErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Uploaded Pages List
            if (uploadedPages.isNotEmpty()) {
                Text(
                    text = "Uploaded Pages (${uploadedPages.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )

                uploadedPages.forEach { page ->
                    UploadedPageCard(
                        page = page,
                        onRoleChanged = { role -> onRoleChanged(page.id, role) },
                        onReplace = {
                            pendingReplaceId = page.id
                            singleDocReplacePicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf"))
                        },
                        onRemove = { onRemovePage(page.id) }
                    )
                }
            }

            // Mandatory Privacy & Handwriting Ownership Consent
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TexteractSurface,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOwnershipChanged(!ownershipConfirmed) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Checkbox(
                        checked = ownershipConfirmed,
                        onCheckedChange = onOwnershipChanged,
                        colors = CheckboxDefaults.colors(checkedColor = VioletPrimary),
                        modifier = Modifier.testTag("ownership_consent_checkbox")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Handwriting Ownership & Privacy Confirmation",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "I confirm that these handwriting samples belong to me (or I have explicit permission from the writer). I understand generated fonts are digital approximations and must not be used to impersonate anyone or forge documents.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            val hasAcceptablePage = uploadedPages.any { it.qualityReport?.isAcceptable == true }
            Button(
                onClick = onProcessAndExtract,
                enabled = hasAcceptablePage && ownershipConfirmed && !isProcessing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VioletPrimary,
                    disabledContainerColor = TexteractSurfaceElevated
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("extract_characters_button")
            ) {
                Text(
                    text = "Detect & Extract Characters",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun UploadedPageCard(
    page: UploadedSamplePage,
    onRoleChanged: (TemplatePageRole) -> Unit,
    onReplace: () -> Unit,
    onRemove: () -> Unit
) {
    var roleMenuOpen by remember { mutableStateOf(false) }
    val quality = page.qualityReport
    val isOk = quality?.isAcceptable == true
    val sizeKb = (page.fileSizeBytes / 1024.0).roundToInt().coerceAtLeast(1)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TexteractSurface,
        border = BorderStroke(
            1.dp,
            if (isOk) TexteractBorder else StatusError.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, TexteractBorder),
                    modifier = Modifier.size(width = 64.dp, height = 88.dp)
                ) {
                    Image(
                        bitmap = (page.alignedBitmap ?: page.rawBitmap).asImageBitmap(),
                        contentDescription = "Preview of ${page.fileName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = page.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "${sizeKb} KB • ${page.rawBitmap.width}×${page.rawBitmap.height}px",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isOk) StatusSuccessBg else StatusErrorBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isOk) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = if (isOk) StatusSuccess else StatusError,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = page.statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOk) StatusSuccess else StatusError
                            )
                        }
                    }

                    // Role Selector
                    Box {
                        OutlinedButton(
                            onClick = { roleMenuOpen = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TexteractBorder)
                        ) {
                            Text(
                                text = page.assignedRole.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = roleMenuOpen,
                            onDismissRequest = { roleMenuOpen = false }
                        ) {
                            TemplatePageRole.entries.forEach { role ->
                                DropdownMenuItem(
                                    text = { Text(role.label) },
                                    onClick = {
                                        roleMenuOpen = false
                                        onRoleChanged(role)
                                    }
                                )
                            }
                        }
                    }
                }

                Column {
                    IconButton(onClick = onReplace) {
                        Icon(Icons.Default.Refresh, contentDescription = "Replace file", tint = TextSecondary)
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove file", tint = StatusError)
                    }
                }
            }

            if (page.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StatusErrorBg
                ) {
                    Text(
                        text = page.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (quality != null && quality.warnings.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StatusWarningBg
                ) {
                    Text(
                        text = quality.warnings.joinToString(" "),
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusWarning,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}
