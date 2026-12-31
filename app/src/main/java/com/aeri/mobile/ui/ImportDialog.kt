package com.aeri.mobile.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun ImportPlaylistDialog(
    importState: ImportUiState,
    onDismiss: () -> Unit,
    onImportYouTubeUrl: (String) -> Unit,
    onImportSpotifyUrl: (String) -> Unit,
    onImportSpotifyJson: (rawJson: String, name: String) -> Unit
) {
    val colors = LocalAeriColors.current
    val context = LocalContext.current
    var urlInput by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { raw ->
                onImportSpotifyJson(raw, "Spotify-export")
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!importState.importing) onDismiss() },
        containerColor = colors.surfaceElevated,
        title = {
            Text(
                "Importera spellista",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Klistra in en publik Spotify- eller YouTube/YT Music-länk, eller välj en exporterad Spotify JSON-fil.",
                    color = colors.textDim,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text("https://open.spotify.com/playlist/... eller youtube.com/playlist?list=...") },
                    singleLine = true,
                    enabled = !importState.importing,
                    modifier = Modifier.fillMaxWidth()
                )

                if (importState.importing) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent
                    )
                    Text(
                        importState.statusText,
                        color = colors.accent,
                        fontSize = 12.sp
                    )
                }

                if (importState.error != null) {
                    Text(
                        importState.error,
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("application/json", "*/*")) },
                    enabled = !importState.importing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Välj Spotify JSON-fil (Playlist1.json)", color = colors.textPrimary)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val u = urlInput.trim()
                        if (u.contains("spotify.com", ignoreCase = true) || (!u.contains("youtube", true) && !u.startsWith("PL"))) {
                            onImportSpotifyUrl(u)
                        } else {
                            onImportYouTubeUrl(u)
                        }
                    },
                    enabled = urlInput.isNotBlank() && !importState.importing,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Text("Importera länk", color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !importState.importing
            ) {
                Text("Avbryt", color = colors.textDim)
            }
        }
    )
}
