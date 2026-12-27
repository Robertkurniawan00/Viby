package com.viby.music.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.SleepTimerOption
import com.viby.music.data.model.SoundPreset
import com.viby.music.data.model.Track
import com.viby.music.data.model.UserSettings
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatFileSize
import com.viby.music.ui.util.formatRemainingSeconds
import com.viby.music.ui.viewmodel.TrackDetailsInfo
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults

@Composable
fun CreatePlaylistDialog(
    title: String = "New Playlist",
    confirmLabel: String = "Create",
    initialName: String = "",
    initialDescription: String = "",
    initialCoverUrl: String? = null,
    hasCustomCover: Boolean = false,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, newCoverUri: Uri?, removeCover: Boolean) -> Unit
) {
    val accent = vibyAccent()
    var name by remember(initialName) { mutableStateOf(initialName) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var selectedCoverUri by remember(initialCoverUrl) { mutableStateOf<Uri?>(null) }
    var removeCover by remember(initialCoverUrl) { mutableStateOf(false) }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedCoverUri = uri
            removeCover = false
        }
    }

    val previewModel: Any? = when {
        selectedCoverUri != null -> selectedCoverUri
        removeCover -> null
        else -> initialCoverUrl?.takeIf { it.isNotBlank() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.CardSurface,
        title = {
            Text(
                text = title,
                color = VibyColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(VibyColors.ElevatedSurface)
                            .border(0.8.dp, VibyColors.Hairline, RoundedCornerShape(10.dp))
                            .clickable { coverPicker.launch(arrayOf("image/*")) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Playlist cover art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = "Pick cover photo",
                                tint = accent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        TextButton(
                            onClick = { coverPicker.launch(arrayOf("image/*")) },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = if (previewModel != null) "Change cover photo" else "Add cover photo",
                                color = accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (selectedCoverUri != null || (hasCustomCover && !removeCover)) {
                            TextButton(
                                onClick = {
                                    selectedCoverUri = null
                                    removeCover = true
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Remove custom cover",
                                    color = VibyColors.Danger,
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            Text(
                                text = "Optional photo from device",
                                color = VibyColors.TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 120) name = it },
                    placeholder = { Text("Playlist name", color = VibyColors.TextMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VibyColors.Hairline,
                        focusedTextColor = VibyColors.TextPrimary,
                        unfocusedTextColor = VibyColors.TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 500) description = it },
                    placeholder = { Text("Description (optional)", color = VibyColors.TextMuted) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VibyColors.Hairline,
                        focusedTextColor = VibyColors.TextPrimary,
                        unfocusedTextColor = VibyColors.TextPrimary
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onCreate(name, description, selectedCoverUri, removeCover)
                        onDismiss()
                    }
                }
            ) {
                Text(confirmLabel, color = accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VibyColors.TextSecondary)
            }
        }
    )
}

@Composable
fun ProfileEditDialog(
    currentName: String,
    currentPhotoPath: String?,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit
) {
    val accent = vibyAccent()
    var name by remember(currentName) { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.CardSurface,
        title = {
            Text(
                text = "Your Profile",
                color = VibyColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(VibyColors.ElevatedSurface)
                        .border(1.2.dp, accent.copy(alpha = 0.6f), CircleShape)
                        .clickable(onClick = onPickPhoto),
                    contentAlignment = Alignment.Center
                ) {
                    if (!currentPhotoPath.isNullOrBlank()) {
                        AsyncImage(
                            model = currentPhotoPath,
                            contentDescription = "Profile photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = "Add profile photo",
                            tint = VibyColors.TextSecondary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                ) {
                    TextButton(onClick = onPickPhoto) {
                        Text(
                            text = if (currentPhotoPath.isNullOrBlank()) "Add photo" else "Change photo",
                            color = accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (!currentPhotoPath.isNullOrBlank()) {
                        TextButton(onClick = onRemovePhoto) {
                            Text(
                                text = "Remove",
                                color = VibyColors.Danger,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Display name", color = VibyColors.TextSecondary, fontSize = 12.sp) },
                    placeholder = { Text("Your name (optional)", color = VibyColors.TextMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VibyColors.Hairline,
                        focusedTextColor = VibyColors.TextPrimary,
                        unfocusedTextColor = VibyColors.TextPrimary
                    )
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSaveName(name)
                onDismiss()
            }) {
                Text("Save", color = accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = VibyColors.TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<LocalPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (LocalPlaylist) -> Unit,
    onCreateNewPlaylist: () -> Unit
) {
    val accent = vibyAccent()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.ElevatedSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Add to playlist",
                color = VibyColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${track.title} — ${track.artist}",
                color = VibyColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(VibyColors.CardSurface)
                    .clickable(onClick = onCreateNewPlaylist)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "New Playlist",
                    tint = accent
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Create new playlist",
                    color = VibyColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one above to save this track.",
                    color = VibyColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn {
                    items(playlists, key = { it.id }) { playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectPlaylist(playlist)
                                    onDismiss()
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = playlist.name,
                                    color = VibyColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${playlist.trackCount} songs",
                                    color = VibyColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    currentOption: SleepTimerOption,
    remainingSec: Int?,
    fadeOutEnabled: Boolean,
    onDismiss: () -> Unit,
    onSelect: (SleepTimerOption) -> Unit,
    onSelectCustomMinutes: (Int) -> Unit,
    onExtend5Min: () -> Unit,
    onToggleFadeOut: (Boolean) -> Unit
) {
    val accent = vibyAccent()
    var customInput by remember { mutableStateOf("25") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.ElevatedSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Sleep Timer",
                        color = VibyColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    when {
                        remainingSec != null && remainingSec > 0 -> {
                            Text(
                                text = "Stops automatically in ${formatRemainingSeconds(remainingSec)}",
                                color = accent,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        currentOption == SleepTimerOption.END_OF_TRACK -> {
                            Text(
                                text = "Stops at the end of the current track",
                                color = accent,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }

                if (remainingSec != null && remainingSec > 0) {
                    TextButton(onClick = onExtend5Min) {
                        Text("+5 min", color = accent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val presetOptions = SleepTimerOption.entries.filter { it != SleepTimerOption.CUSTOM }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presetOptions.forEach { option ->
                    val selected = option == currentOption
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (selected) accent else VibyColors.Hairline,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable {
                                onSelect(option)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = option.label,
                            color = if (selected) VibyColors.PitchBlack else VibyColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Custom minutes row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { input ->
                        if (input.length <= 3 && input.all { it.isDigit() }) {
                            customInput = input
                        }
                    },
                    label = { Text("Custom minutes (1–240)", color = VibyColors.TextSecondary, fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VibyColors.Hairline,
                        focusedTextColor = VibyColors.TextPrimary,
                        unfocusedTextColor = VibyColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                TextButton(
                    onClick = {
                        val minutes = customInput.toIntOrNull()
                        if (minutes != null && minutes in 1..240) {
                            onSelectCustomMinutes(minutes)
                            onDismiss()
                        }
                    }
                ) {
                    Text("Set", color = accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleFadeOut(!fadeOutEnabled) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smooth Fade-Out",
                        color = VibyColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Gently lower volume over the last 10 seconds",
                        color = VibyColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = fadeOutEnabled,
                    onCheckedChange = onToggleFadeOut,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VibyColors.PitchBlack,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = VibyColors.TextSecondary,
                        uncheckedTrackColor = VibyColors.CardSurface
                    )
                )
            }
        }
    }
}

@Composable
fun TrackDetailsDialog(
    details: TrackDetailsInfo,
    onDismiss: () -> Unit
) {
    val accent = vibyAccent()
    val track = details.track
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.CardSurface,
        title = {
            Text(
                text = "Track Info",
                color = VibyColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Title", track.title)
                DetailRow("Artist", track.artist)
                if (track.album.isNotBlank()) DetailRow("Album", track.album)
                DetailRow("Duration", track.durationText)
                DetailRow("Explicit", if (track.isExplicit) "Yes" else "No")
                DetailRow("Plays", "${details.playCount}")
                DetailRow("Source", if (details.isOffline) "Offline Storage" else "Streaming")
                if (details.codecLabel.isNotBlank()) DetailRow("Audio Format", details.codecLabel)
                details.fileSizeBytes?.let { bytes ->
                    DetailRow("File Size", formatFileSize(bytes))
                }
                DetailRow(
                    if (LocalAudioImporter.isLocalTrackId(track.videoId)) "Track ID" else "Video ID",
                    track.videoId
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = accent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = VibyColors.TextSecondary,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = VibyColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioEffectsSheet(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onSelectSoundPreset: (SoundPreset) -> Unit,
    onChangeBassBoost: (Int) -> Unit,
    onChangeVirtualizer: (Int) -> Unit,
    onChangeLoudnessBoost: (Int) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectPitch: (Float) -> Unit,
    onToggleSkipSilence: (Boolean) -> Unit,
    onToggleCrossfeed: (Boolean) -> Unit,
    onToggleSoftLimiter: (Boolean) -> Unit
) {
    val accent = vibyAccent()
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val pitches = listOf(0.8f, 0.9f, 1.0f, 1.1f, 1.2f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibyColors.ElevatedSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Sound & Playback",
                color = VibyColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Live audio effects applied in background playback",
                color = VibyColors.TextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "EQUALIZER PRESET",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SoundPreset.entries.forEach { preset ->
                    val selected = preset == settings.soundPreset
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (selected) accent else VibyColors.Hairline,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { onSelectSoundPreset(preset) }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.label,
                            color = if (selected) VibyColors.PitchBlack else VibyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Text(
                text = settings.soundPreset.description,
                color = VibyColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Bass Boost", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (settings.bassBoostLevel == 0) "Off" else "${settings.bassBoostLevel * 10}%",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = settings.bassBoostLevel.toFloat(),
                onValueChange = { onChangeBassBoost(it.toInt()) },
                valueRange = 0f..10f,
                steps = 9,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = VibyColors.Hairline
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("3D Soundstage (Virtualizer)", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (settings.virtualizerLevel == 0) "Off" else "${settings.virtualizerLevel * 10}%",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = settings.virtualizerLevel.toFloat(),
                onValueChange = { onChangeVirtualizer(it.toInt()) },
                valueRange = 0f..10f,
                steps = 9,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = VibyColors.Hairline
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Volume Boost", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (settings.loudnessBoostDb == 0) "Off" else "+${settings.loudnessBoostDb} dB",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = settings.loudnessBoostDb.toFloat(),
                onValueChange = { onChangeLoudnessBoost(it.toInt()) },
                valueRange = 0f..6f,
                steps = 5,
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = VibyColors.Hairline
                )
            )

            Text(
                text = "SPEED",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                speeds.forEach { spd ->
                    val active = kotlin.math.abs(settings.playbackSpeed - spd) < 0.01f
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (active) accent else VibyColors.Hairline,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { onSelectSpeed(spd) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${spd}x",
                            color = if (active) VibyColors.PitchBlack else VibyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "PITCH",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pitches.forEach { pt ->
                    val active = kotlin.math.abs(settings.playbackPitch - pt) < 0.01f
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (active) accent else VibyColors.Hairline,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { onSelectPitch(pt) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${pt}x",
                            color = if (active) VibyColors.PitchBlack else VibyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleSkipSilence(!settings.skipSilence) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Skip Silence", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Trim quiet pauses between audio", color = VibyColors.TextSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = settings.skipSilence,
                    onCheckedChange = onToggleSkipSilence,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VibyColors.PitchBlack,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = VibyColors.TextSecondary,
                        uncheckedTrackColor = VibyColors.CardSurface
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleCrossfeed(!settings.crossfeedEnabled) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Headphone Crossfeed (BS2B)", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("700 Hz RC low-pass acoustic shadow filter to reduce fatigue", color = VibyColors.TextSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = settings.crossfeedEnabled,
                    onCheckedChange = onToggleCrossfeed,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VibyColors.PitchBlack,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = VibyColors.TextSecondary,
                        uncheckedTrackColor = VibyColors.CardSurface
                    )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleSoftLimiter(!settings.softLimiterEnabled) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Soft-Knee Peak Limiter", color = VibyColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Linear below 0.85; smooth tanh ceiling prevents clipping", color = VibyColors.TextSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = settings.softLimiterEnabled,
                    onCheckedChange = onToggleSoftLimiter,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VibyColors.PitchBlack,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = VibyColors.TextSecondary,
                        uncheckedTrackColor = VibyColors.CardSurface
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "DSP chain: 20 Hz Butterworth HPF (DC/rumble removal) → optional 700 Hz BS2B crossfeed → C¹ tanh soft limiter → live 512-pt Hann Radix-2 FFT & RMS/Peak/DR metering.",
                color = VibyColors.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
