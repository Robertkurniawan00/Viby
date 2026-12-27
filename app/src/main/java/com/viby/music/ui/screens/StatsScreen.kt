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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.ListeningStats
import com.viby.music.data.model.Track
import com.viby.music.ui.components.TrackRow
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatEstimatedHoursMinutes
import com.viby.music.ui.util.formatFileSize

@Composable
fun StatsScreen(
    stats: ListeningStats,
    likedVideoIds: Set<String>,
    offlineVideoIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    activeVideoId: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onResetStats: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveOfflineTrack: (String) -> Unit,
    onSearchArtist: (String) -> Unit,
    onShowDetails: (Track) -> Unit
) {
    val accent = vibyAccent()
    var confirmReset by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "Back",
                            tint = VibyColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Your Sound",
                        color = VibyColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (stats.totalPlays > 0) {
                    IconButton(onClick = { confirmReset = true }) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset Stats",
                            tint = VibyColors.TextSecondary
                        )
                    }
                }
            }

            Text(
                text = "Local statistics calculated from your on-device play counts",
                color = VibyColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Summary Metric Grid (2x2)
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "Total Plays",
                        value = stats.totalPlays.toString(),
                        subtitle = "${stats.uniquePlayedTracks} unique tracks",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = "Est. Listening",
                        value = formatEstimatedHoursMinutes(stats.estimatedListeningMs),
                        subtitle = "from track durations",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "Liked Songs",
                        value = stats.likedCount.toString(),
                        subtitle = "saved locally",
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = "Offline Library",
                        value = "${stats.offlineCount}",
                        subtitle = formatFileSize(stats.offlineBytesTotal),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        if (stats.topArtists.isNotEmpty()) {
            item {
                Text(
                    text = "TOP ARTISTS",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            val maxArtistPlays = stats.topArtists.maxOf { it.totalPlays }.coerceAtLeast(1)
            itemsIndexed(stats.topArtists, key = { _, item -> item.artist }) { idx, artistStat ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}. ${artistStat.artist}",
                            color = VibyColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${artistStat.totalPlays} plays",
                            color = VibyColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    LinearProgressIndicator(
                        progress = { (artistStat.totalPlays.toFloat() / maxArtistPlays.toFloat()).coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = VibyColors.Hairline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(20.dp)) }
        }

        if (stats.topTracks.isNotEmpty()) {
            item {
                Text(
                    text = "TOP TRACKS",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            itemsIndexed(stats.topTracks, key = { _, t -> t.videoId }) { _, track ->
                TrackRow(
                    track = track,
                    isActive = track.videoId == activeVideoId,
                    isLiked = likedVideoIds.contains(track.videoId),
                    isOffline = offlineVideoIds.contains(track.videoId),
                    downloadProgress = downloadProgress[track.videoId],
                    extraMetaSuffix = "${track.playCount}×",
                    onClick = { onPlayTrack(track, stats.topTracks) },
                    onToggleLike = { onToggleLike(track) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onDownloadClick = { onDownloadTrack(track) },
                    onCancelDownload = { onCancelDownload(track.videoId) },
                    onRemoveDownload = { onRemoveOfflineTrack(track.videoId) },
                    onSearchArtist = { onSearchArtist(track.artist) },
                    onShowDetails = { onShowDetails(track) }
                )
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Play a few studio tracks to build your local listening summary.",
                        color = VibyColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = VibyColors.CardSurface,
            title = { Text("Reset play counts?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Sets play count to 0 for all tracks. Liked songs, playlists, and offline files are kept.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetStats()
                }) {
                    Text("Reset", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val accent = vibyAccent()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(VibyColors.CardSurface)
            .border(0.6.dp, VibyColors.Hairline, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Text(
            text = label.uppercase(),
            color = VibyColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = VibyColors.TextMuted,
            fontSize = 11.sp
        )
    }
}
