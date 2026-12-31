package com.aeri.mobile.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.AppSettings
import com.aeri.mobile.model.AudioQuality
import com.aeri.mobile.model.ThemePresetId
import com.aeri.mobile.theme.LocalAeriColors
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: AppSettings,
    downloadsSizeMb: Double,
    downloadedCount: Int,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearDownloads: () -> Unit
) {
    val colors = LocalAeriColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                "Inställningar",
                color = colors.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 1. Utseende & Aeri-teman
        item {
            SettingsCard(title = "UTSEENDE & AERI-TEMAN") {
                Text(
                    "Välj temaförinställning",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ThemePresetId.entries) { preset ->
                        val selected = settings.preset == preset
                        val shape = RoundedCornerShape(10.dp)
                        Column(
                            modifier = Modifier
                                .width(136.dp)
                                .clip(shape)
                                .background(Color(preset.bgHex))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) Color(preset.accentHex) else Color.White.copy(alpha = 0.14f),
                                    shape = shape
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(preset = preset) }
                                }
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.accentHex))
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    preset.displayName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                preset.blurb,
                                color = Color(preset.textDimHex),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 2
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                SettingToggleRow(
                    title = "Genomskinlig glaseffekt",
                    subtitle = "Visar Aeri-inspirerat halvgenomskinligt glas på kort och minispelare",
                    checked = settings.glassEffect,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(glassEffect = v) } }
                )
                SettingToggleRow(
                    title = "Dynamisk accent från omslag",
                    subtitle = "Anpassar accentfärgen efter låtens omslagsbild",
                    checked = settings.dynamicAccentFromCover,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicAccentFromCover = v) } }
                )
            }
        }

        // 2. Uppspelning & Ljud
        item {
            SettingsCard(title = "UPPSPELNING & LJUD") {
                Text(
                    "Ljudkvalitet vid strömning och nedladdning",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (q in AudioQuality.entries) {
                        FilterChip(
                            selected = settings.audioQuality == q,
                            onClick = { onUpdateSettings { it.copy(audioQuality = q) } },
                            label = { Text(q.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accent,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Spara spelade låtar automatiskt",
                    subtitle = "Cachar strömmade låtar i bakgrunden för snabb offline-uppspelning",
                    checked = settings.autoCachePlayed,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoCachePlayed = v) } }
                )
            }
        }

        // 3. Offline & Nedladdningar
        item {
            SettingsCard(title = "OFFLINE & NEDLADDNINGAR") {
                SettingToggleRow(
                    title = "Ladda bara ner över Wi-Fi",
                    subtitle = "Pausar offline-nedladdningar när du kör på mobildata",
                    checked = settings.wifiOnlyDownloads,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(wifiOnlyDownloads = v) } }
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "$downloadedCount låtar nedladdade",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Text(
                            String.format(Locale.US, "%.1f MB lagrat lokalt", downloadsSizeMb),
                            color = colors.textDim,
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onClearDownloads,
                        enabled = downloadedCount > 0
                    ) {
                        Text("Rensa alla")
                    }
                }
            }
        }

        item {
            Text(
                "Aeri Mobile v0.5.0 · Native Android (Kotlin + Compose + Media3 + NewPipeExtractor)",
                color = colors.textDim,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = LocalAeriColors.current
    val shape = RoundedCornerShape(colors.cardRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(0.75.dp, colors.borderSubtle, shape)
            .padding(14.dp)
    ) {
        Text(
            title,
            color = colors.accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalAeriColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = colors.textDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.accent
            )
        )
    }
}
