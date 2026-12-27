package com.viby.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.OfflineTrackInfo
import com.viby.music.data.model.Track
import com.viby.music.ui.components.TrackRow
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatFileSize

@Composable
fun DownloadsScreen(
    offlineTracks: List<OfflineTrackInfo>,
    activeDownloads: Map<String, DownloadProgress>,
    likedVideoIds: Set<String>,
    activeVideoId: String?,
    pureAmoledNoTint: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onShufflePlay: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveOfflineTrack: (String) -> Unit,
    onRemoveAllOfflineTracks: () -> Unit,
    onImportLocalAudio: () -> Unit,
    onSearchArtist: (String) -> Unit,
    onShowDetails: (Track) -> Unit
) {
    val accent = vibyAccent()
    var confirmRemoveAll by remember { mutableStateOf(false) }
    val totalBytes = offlineTracks.sumOf { it.fileSizeBytes }
    val tracksOnly = offlineTracks.map { it.track }

    val headerBrush = if (pureAmoledNoTint) {
        Brush.verticalGradient(listOf(VibyColors.PitchBlack, VibyColors.PitchBlack))
    } else {
        Brush.verticalGradient(
            listOf(accent.copy(alpha = 0.22f), VibyColors.PitchBlack)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBrush)
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "Back",
                            tint = VibyColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onImportLocalAudio) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = "Import Local Audio",
                                tint = accent
                            )
                        }
                        if (offlineTracks.isNotEmpty() || activeDownloads.isNotEmpty()) {
                            IconButton(onClick = { confirmRemoveAll = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Remove All Downloads",
                                    tint = VibyColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Downloads",
                            color = VibyColors.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${offlineTracks.size} tracks • ${formatFileSize(totalBytes)} on device",
                            color = VibyColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    if (tracksOnly.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onShufflePlay) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = "Shuffle Play",
                                    tint = VibyColors.TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            FilledIconButton(
                                onClick = { onPlayTrack(tracksOnly.first(), tracksOnly) },
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = accent,
                                    contentColor = VibyColors.PitchBlack
                                ),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play All",
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (activeDownloads.isNotEmpty()) {
            item {
                Text(
                    text = "DOWNLOADING (${activeDownloads.size})",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            items(activeDownloads.values.toList(), key = { "dl_${it.videoId}" }) { progress ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VibyColors.CardSurface)
                        .border(0.6.dp, VibyColors.Hairline, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = progress.title.ifBlank { progress.videoId },
                                color = VibyColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = if (progress.totalBytes > 0L) {
                                    "${formatFileSize(progress.bytesDownloaded)} / ${formatFileSize(progress.totalBytes)}"
                                } else {
                                    formatFileSize(progress.bytesDownloaded)
                                },
                                color = VibyColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = { onCancelDownload(progress.videoId) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val frac = progress.fraction
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac },
                            color = accent,
                            trackColor = VibyColors.Hairline,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            color = accent,
                            trackColor = VibyColors.Hairline,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(10.dp)) }
        }

        if (offlineTracks.isEmpty() && activeDownloads.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No offline tracks yet. Download from any track menu (⋮) or import your own local FLAC, WAV, M4A, OPUS, or MP3 files for HQ playback.",
                        color = VibyColors.TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(onClick = onImportLocalAudio) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Import Local HQ Audio",
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            items(offlineTracks, key = { it.track.videoId }) { info ->
                TrackRow(
                    track = info.track,
                    isActive = info.track.videoId == activeVideoId,
                    isLiked = likedVideoIds.contains(info.track.videoId),
                    isOffline = true,
                    onClick = { onPlayTrack(info.track, tracksOnly) },
                    onToggleLike = { onToggleLike(info.track) },
                    onPlayNext = { onPlayNext(info.track) },
                    onAddToQueue = { onAddToQueue(info.track) },
                    onAddToPlaylist = { onAddToPlaylist(info.track) },
                    onRemoveDownload = { onRemoveOfflineTrack(info.track.videoId) },
                    onSearchArtist = { onSearchArtist(info.track.artist) },
                    onShowDetails = { onShowDetails(info.track) }
                )
            }
        }
    }

    if (confirmRemoveAll) {
        AlertDialog(
            onDismissRequest = { confirmRemoveAll = false },
            containerColor = VibyColors.CardSurface,
            title = { Text("Remove all downloads?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Deletes all saved offline audio files (${formatFileSize(totalBytes)}) from this device.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoveAll = false
                    onRemoveAllOfflineTracks()
                }) {
                    Text("Remove All", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveAll = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }
}
