package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StatusError
import com.example.ui.theme.TexteractBorder
import com.example.ui.theme.TexteractSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletBright

@Composable
fun HelpScreen(
    onDeleteAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmWipe by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Help & Privacy",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )

            HelpCard(
                title = "Scanning & Photo Tips",
                body = "• Photograph pages flat in bright, even lighting without harsh shadows.\n" +
                    "• Keep all four corners and box grids visible inside the frame.\n" +
                    "• Use black or dark blue ink on white A4 paper.\n" +
                    "• If a character looks faint or clipped on Step 3, tap its tile and adjust Ink Sensitivity, then tap Retry Extraction."
            )

            HelpCard(
                title = "About Your Generated Font (.ttf)",
                body = "• Texteract compiles real TrueType (.ttf) files containing quadratic Bezier vector contours.\n" +
                    "• Generated fonts are digital approximations of your handwriting rather than exact replicas of every pen pressure nuance.\n" +
                    "• You can install the exported .ttf file on Windows, macOS, Linux, or compatible Android note-taking and document apps."
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TexteractSurface,
                border = BorderStroke(1.dp, TexteractBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = VioletBright, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Data Privacy & Misuse Prevention",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "• Handwriting samples are processed entirely on-device inside Texteract and are never uploaded publicly.\n" +
                            "• Only submit your own handwriting or samples you have explicit permission to convert.\n" +
                            "• Texteract fonts must never be used to impersonate another person, copy signatures, or forge documents.\n" +
                            "• You can delete all stored samples and generated fonts at any time below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    OutlinedButton(
                        onClick = { confirmWipe = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear All Samples & Fonts", color = StatusError)
                    }
                }
            }
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            containerColor = TexteractSurface,
            title = { Text("Delete All Data?", color = TextPrimary) },
            text = {
                Text(
                    "Remove all uploaded handwriting caches and saved TTF fonts from this device?",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmWipe = false
                        onDeleteAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun HelpCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TexteractSurface,
        border = BorderStroke(1.dp, TexteractBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}
