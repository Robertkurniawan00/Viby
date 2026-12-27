package com.viby.music.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.Track
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent

@Composable
fun TrackRow(
    track: Track,
    isActive: Boolean,
    isLiked: Boolean,
    isOffline: Boolean = false,
    downloadProgress: DownloadProgress? = null,
    extraMetaSuffix: String? = null,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownloadClick: (() -> Unit)? = null,
    onCancelDownload: (() -> Unit)? = null,
    onRemoveDownload: (() -> Unit)? = null,
    onSearchArtist: (() -> Unit)? = null,
    onShowDetails: (() -> Unit)? = null,
    onRemoveFromHistory: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val accent = vibyAccent()
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(VibyColors.CardSurface),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(VibyColors.PitchBlack.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Playing",
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isActive) accent else VibyColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOffline) {
                    Icon(
                        imageVector = Icons.Rounded.OfflinePin,
                        contentDescription = "Available offline",
                        tint = accent,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(13.dp)
                    )
                }
                if (track.isExplicit) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(VibyColors.TextMuted.copy(alpha = 0.35f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "E",
                            color = VibyColors.TextSecondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = buildString {
                        append(track.artist)
                        if (track.durationText.isNotBlank() && track.durationText != "0:00") {
                            append(" • ")
                            append(track.durationText)
                        }
                        if (!extraMetaSuffix.isNullOrBlank()) {
                            append(" • ")
                            append(extraMetaSuffix)
                        }
                    },
                    color = VibyColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (downloadProgress != null) {
            Box(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                val fraction = downloadProgress.fraction
                if (fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        color = accent,
                        trackColor = VibyColors.Hairline,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        IconButton(
            onClick = onToggleLike,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isLiked) "Unlike" else "Like",
                tint = if (isLiked) accent else VibyColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Track Options",
                    tint = VibyColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = VibyColors.CardSurface
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (isLiked) "Remove from Liked Songs" else "Save to Liked Songs",
                            color = VibyColors.TextPrimary
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onToggleLike()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist", color = VibyColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    }
                )
                if (onPlayNext != null) {
                    DropdownMenuItem(
                        text = { Text("Play Next", color = VibyColors.TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Add to Queue", color = VibyColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onAddToQueue()
                    }
                )

                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)

                when {
                    downloadProgress != null && onCancelDownload != null -> {
                        DropdownMenuItem(
                            text = { Text("Cancel Download", color = VibyColors.Danger) },
                            onClick = {
                                menuExpanded = false
                                onCancelDownload()
                            }
                        )
                    }
                    isOffline && onRemoveDownload != null -> {
                        DropdownMenuItem(
                            text = { Text("Remove Offline Download", color = VibyColors.Danger) },
                            onClick = {
                                menuExpanded = false
                                onRemoveDownload()
                            }
                        )
                    }
                    !isOffline && onDownloadClick != null -> {
                        DropdownMenuItem(
                            text = { Text("Download for Offline", color = accent) },
                            onClick = {
                                menuExpanded = false
                                onDownloadClick()
                            }
                        )
                    }
                }

                if (onSearchArtist != null) {
                    DropdownMenuItem(
                        text = { Text("More by ${track.artist}", color = VibyColors.TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onSearchArtist()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Share Track", color = VibyColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        shareTrack(context, track)
                    }
                )
                if (onShowDetails != null) {
                    DropdownMenuItem(
                        text = { Text("Track Info & Audio Details", color = VibyColors.TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onShowDetails()
                        }
                    )
                }
                if (onRemoveFromHistory != null) {
                    HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                    DropdownMenuItem(
                        text = { Text("Remove from History", color = VibyColors.Danger) },
                        onClick = {
                            menuExpanded = false
                            onRemoveFromHistory()
                        }
                    )
                }
                if (onRemoveFromPlaylist != null) {
                    HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                    DropdownMenuItem(
                        text = { Text("Remove from Playlist", color = VibyColors.Danger) },
                        onClick = {
                            menuExpanded = false
                            onRemoveFromPlaylist()
                        }
                    )
                }
            }
        }
    }
}

fun shareTrack(context: Context, track: Track) {
    val shareText = if (LocalAudioImporter.isLocalTrackId(track.videoId)) {
        "${track.title} — ${track.artist} (Local Audio)"
    } else {
        "${track.title} — ${track.artist}\nhttps://music.youtube.com/watch?v=${track.videoId}"
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share track"))
    }
}

fun sharePlaylistText(context: Context, title: String, tracks: List<Track>) {
    val body = buildString {
        appendLine(title)
        appendLine("${tracks.size} tracks")
        appendLine()
        tracks.forEachIndexed { idx, track ->
            appendLine("${idx + 1}. ${track.title} — ${track.artist}")
            if (!LocalAudioImporter.isLocalTrackId(track.videoId)) {
                appendLine("   https://music.youtube.com/watch?v=${track.videoId}")
            }
        }
    }.trim()
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Share playlist"))
    }
}
