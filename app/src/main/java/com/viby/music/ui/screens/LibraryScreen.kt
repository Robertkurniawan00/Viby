package com.viby.music.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viby.music.data.model.CollectionSort
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.PlaylistSort
import com.viby.music.data.model.Track
import com.viby.music.ui.components.TrackRow
import com.viby.music.ui.components.sharePlaylistText
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent

@Composable
fun LibraryScreen(
    profilePhotoPath: String?,
    likedTracksCount: Int,
    offlineTracksCount: Int,
    recentTracksCount: Int,
    mostPlayedCount: Int,
    totalPlays: Int,
    playlists: List<LocalPlaylist>,
    bottomPadding: Dp,
    onOpenProfile: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onEditPlaylist: (LocalPlaylist) -> Unit,
    onTogglePinPlaylist: (LocalPlaylist) -> Unit,
    onDuplicatePlaylist: (LocalPlaylist) -> Unit,
    onDeletePlaylist: (Long) -> Unit
) {
    val accent = vibyAccent()
    var playlistPendingDelete by remember { mutableStateOf<LocalPlaylist?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var playlistSort by remember { mutableStateOf(PlaylistSort.PINNED_RECENT) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val visiblePlaylists = remember(playlists, searchQuery, playlistSort) {
        val filtered = if (searchQuery.isBlank()) {
            playlists
        } else {
            val q = searchQuery.trim().lowercase()
            playlists.filter {
                it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
            }
        }
        when (playlistSort) {
            PlaylistSort.PINNED_RECENT -> filtered.sortedWith(
                compareByDescending<LocalPlaylist> { it.isPinned }.thenByDescending { it.createdAt }
            )
            PlaylistSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            PlaylistSort.MOST_TRACKS -> filtered.sortedByDescending { it.trackCount }
        }
    }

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
                    .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(VibyColors.CardSurface)
                            .border(0.8.dp, VibyColors.Hairline, CircleShape)
                            .clickable(onClick = onOpenProfile),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!profilePhotoPath.isNullOrBlank()) {
                            AsyncImage(
                                model = profilePhotoPath,
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Edit profile",
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Your Library",
                        color = VibyColors.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (playlists.isNotEmpty()) {
                        IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search Playlists",
                                tint = if (showSearch) accent else VibyColors.TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onCreatePlaylistClick) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Create Playlist",
                            tint = VibyColors.TextPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = VibyColors.TextSecondary
                        )
                    }
                }
            }

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    placeholder = { Text("Filter playlists", color = VibyColors.TextMuted, fontSize = 13.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = VibyColors.TextSecondary)
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = VibyColors.CardSurface,
                        unfocusedContainerColor = VibyColors.CardSurface,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = VibyColors.Hairline,
                        focusedTextColor = VibyColors.TextPrimary,
                        unfocusedTextColor = VibyColors.TextPrimary
                    )
                )
            }
        }

        // Smart Collections
        item {
            LibraryShortcutRow(
                title = "Liked Songs",
                subtitle = "Local Collection • $likedTracksCount songs",
                icon = Icons.Rounded.Favorite,
                accent = true,
                onClick = onOpenLikedSongs
            )
            LibraryShortcutRow(
                title = "Offline Downloads",
                subtitle = "Saved on device • $offlineTracksCount songs",
                icon = Icons.Rounded.DownloadDone,
                accent = offlineTracksCount > 0,
                onClick = onOpenDownloads
            )
            LibraryShortcutRow(
                title = "Most Played",
                subtitle = "Top listens • $mostPlayedCount songs",
                icon = Icons.Rounded.Whatshot,
                accent = false,
                onClick = onOpenMostPlayed
            )
            LibraryShortcutRow(
                title = "Recently Played",
                subtitle = "Listening history • $recentTracksCount songs",
                icon = Icons.Rounded.History,
                accent = false,
                onClick = onOpenRecentlyPlayed
            )
            LibraryShortcutRow(
                title = "Your Sound",
                subtitle = "Local stats • $totalPlays total plays",
                icon = Icons.Rounded.BarChart,
                accent = false,
                onClick = onOpenStats
            )
        }

        if (playlists.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "YOUR PLAYLISTS (${visiblePlaylists.size})",
                        color = VibyColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Box {
                        TextButton(onClick = { sortMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(playlistSort.label, color = VibyColors.TextSecondary, fontSize = 11.sp)
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false },
                            containerColor = VibyColors.CardSurface
                        ) {
                            PlaylistSort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            color = if (option == playlistSort) accent else VibyColors.TextPrimary
                                        )
                                    },
                                    onClick = {
                                        playlistSort = option
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // User Local Playlists
        items(visiblePlaylists, key = { it.id }) { playlist ->
            var menuExpanded by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenPlaylist(playlist.id) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VibyColors.CardSurface),
                    contentAlignment = Alignment.Center
                ) {
                    if (!playlist.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = playlist.coverUrl,
                            contentDescription = playlist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = VibyColors.TextSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (playlist.isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = accent,
                                modifier = Modifier
                                    .padding(end = 5.dp)
                                    .size(13.dp)
                            )
                        }
                        Text(
                            text = playlist.name,
                            color = VibyColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Playlist • ${playlist.trackCount} songs",
                        color = VibyColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Playlist Options",
                            tint = VibyColors.TextMuted,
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
                                    if (playlist.isPinned) "Unpin Playlist" else "Pin Playlist",
                                    color = VibyColors.TextPrimary
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onTogglePinPlaylist(playlist)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Playlist", color = VibyColors.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onEditPlaylist(playlist)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate Playlist", color = VibyColors.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onDuplicatePlaylist(playlist)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Playlist", color = VibyColors.Danger) },
                            onClick = {
                                menuExpanded = false
                                playlistPendingDelete = playlist
                            }
                        )
                    }
                }
            }
        }
    }

    playlistPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { playlistPendingDelete = null },
            containerColor = VibyColors.CardSurface,
            title = {
                Text(
                    text = "Delete playlist?",
                    color = VibyColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "\"${target.name}\" and its track list will be removed permanently.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePlaylist(target.id)
                        playlistPendingDelete = null
                    }
                ) {
                    Text("Delete", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistPendingDelete = null }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun LibraryShortcutRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Boolean,
    onClick: () -> Unit
) {
    val accentColor = vibyAccent()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (accent) accentColor.copy(alpha = 0.16f)
                    else VibyColors.CardSurface
                )
                .border(
                    0.7.dp,
                    if (accent) accentColor.copy(alpha = 0.35f)
                    else VibyColors.Hairline,
                    RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) accentColor else VibyColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = title,
                color = VibyColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = VibyColors.TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun CollectionDetailScreen(
    title: String,
    subtitle: String,
    description: String,
    coverUrl: String? = null,
    customCoverContent: (@Composable () -> Unit)? = null,
    isRefreshingMix: Boolean = false,
    tracks: List<Track>,
    likedVideoIds: Set<String>,
    offlineVideoIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    activeVideoId: String?,
    isPlayingNow: Boolean,
    pureAmoledNoTint: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleActivePlayPause: () -> Unit,
    onShufflePlay: (List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveOfflineTrack: (String) -> Unit,
    onDownloadAll: (List<Track>) -> Unit,
    onSearchArtist: (String) -> Unit,
    onShowDetails: (Track) -> Unit,
    onEditPlaylist: (() -> Unit)? = null,
    onChangeCover: (() -> Unit)? = null,
    onRefreshMix: (() -> Unit)? = null,
    onSaveMixAsPlaylist: (() -> Unit)? = null,
    onDuplicatePlaylist: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveFromHistory: ((Track) -> Unit)? = null,
    onClearCollection: (() -> Unit)? = null,
    onRemoveFromPlaylist: ((Track) -> Unit)? = null
) {
    val accent = vibyAccent()
    val context = LocalContext.current
    var filterQuery by remember { mutableStateOf("") }
    var showFilterBar by remember { mutableStateOf(false) }
    var offlineOnly by remember { mutableStateOf(false) }
    var sortOption by remember { mutableStateOf(CollectionSort.RECENT) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeletePlaylist by remember { mutableStateOf(false) }

    val visibleTracks = remember(tracks, filterQuery, sortOption, offlineOnly, offlineVideoIds) {
        val offlineFiltered = if (offlineOnly) {
            tracks.filter { offlineVideoIds.contains(it.videoId) }
        } else tracks

        val filtered = if (filterQuery.isBlank()) {
            offlineFiltered
        } else {
            val q = filterQuery.trim().lowercase()
            offlineFiltered.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        }
        when (sortOption) {
            CollectionSort.RECENT -> filtered
            CollectionSort.TITLE -> filtered.sortedBy { it.title.lowercase() }
            CollectionSort.ARTIST -> filtered.sortedBy { it.artist.lowercase() }
            CollectionSort.DURATION -> filtered.sortedByDescending { it.durationMs }
        }
    }

    val totalDurationMin = remember(visibleTracks) {
        (visibleTracks.sumOf { it.durationMs } / 60_000L).coerceAtLeast(0L)
    }
    val uniqueArtistCount = remember(visibleTracks) {
        visibleTracks.map { it.artist.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().size
    }

    val playingFromCollection = activeVideoId != null && visibleTracks.any { it.videoId == activeVideoId } && isPlayingNow

    val headerBrush = if (pureAmoledNoTint) {
        Brush.verticalGradient(listOf(VibyColors.PitchBlack, VibyColors.PitchBlack))
    } else {
        Brush.verticalGradient(listOf(accent.copy(alpha = 0.22f), VibyColors.PitchBlack))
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
                        .padding(horizontal = 8.dp, vertical = 10.dp),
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
                        if (tracks.isNotEmpty()) {
                            IconButton(onClick = { showFilterBar = !showFilterBar; if (!showFilterBar) filterQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Filter Tracks",
                                    tint = if (showFilterBar) accent else VibyColors.TextSecondary
                                )
                            }
                            Box {
                                IconButton(onClick = { sortMenuExpanded = true }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Sort Tracks",
                                        tint = if (sortOption != CollectionSort.RECENT) accent else VibyColors.TextSecondary
                                    )
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false },
                                    containerColor = VibyColors.CardSurface
                                ) {
                                    CollectionSort.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = option.label,
                                                    color = if (option == sortOption) accent else VibyColors.TextPrimary
                                                )
                                            },
                                            onClick = {
                                                sortOption = option
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                    if (onChangeCover != null) {
                                        DropdownMenuItem(
                                            text = { Text("Change Cover Photo", color = VibyColors.TextPrimary) },
                                            onClick = {
                                                sortMenuExpanded = false
                                                onChangeCover()
                                            }
                                        )
                                    }
                                    if (onSaveMixAsPlaylist != null) {
                                        DropdownMenuItem(
                                            text = { Text("Save as Playlist", color = VibyColors.TextPrimary) },
                                            onClick = {
                                                sortMenuExpanded = false
                                                onSaveMixAsPlaylist()
                                            }
                                        )
                                    }
                                    if (onDuplicatePlaylist != null) {
                                        DropdownMenuItem(
                                            text = { Text("Duplicate Playlist", color = VibyColors.TextPrimary) },
                                            onClick = {
                                                sortMenuExpanded = false
                                                onDuplicatePlaylist()
                                            }
                                        )
                                    }
                                    if (onDeletePlaylist != null) {
                                        DropdownMenuItem(
                                            text = { Text("Delete Playlist", color = VibyColors.Danger) },
                                            onClick = {
                                                sortMenuExpanded = false
                                                confirmDeletePlaylist = true
                                            }
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { onDownloadAll(visibleTracks) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DownloadForOffline,
                                    contentDescription = "Download All",
                                    tint = VibyColors.TextSecondary
                                )
                            }
                            IconButton(onClick = { sharePlaylistText(context, title, tracks) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share Collection",
                                    tint = VibyColors.TextSecondary
                                )
                            }
                        }
                        if (onRefreshMix != null) {
                            if (isRefreshingMix) {
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                IconButton(onClick = onRefreshMix) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh Mix",
                                        tint = accent
                                    )
                                }
                            }
                        }
                        if (onEditPlaylist != null) {
                            IconButton(onClick = onEditPlaylist) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit Playlist",
                                    tint = VibyColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                // Balanced vertical editorial hero header (fixes crushed columns on phones!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    if (customCoverContent != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(200.dp)
                        ) {
                            customCoverContent()
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    } else if (!coverUrl.isNullOrBlank() || onChangeCover != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(VibyColors.CardSurface)
                                .border(0.7.dp, VibyColors.Hairline, RoundedCornerShape(12.dp))
                                .then(
                                    if (onChangeCover != null) Modifier.clickable(onClick = onChangeCover)
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = "Add cover photo",
                                    tint = accent,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    Text(
                        text = title,
                        color = VibyColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = description,
                            color = VibyColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            append(subtitle)
                            if (uniqueArtistCount > 0) {
                                append(" · $uniqueArtistCount artist${if (uniqueArtistCount == 1) "" else "s"}")
                            }
                            if (totalDurationMin > 0L) {
                                append(" · $totalDurationMin min")
                            }
                        },
                        color = VibyColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (tracks.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (offlineOnly) accent else VibyColors.CardSurface)
                                        .border(
                                            0.7.dp,
                                            if (offlineOnly) accent else VibyColors.Hairline,
                                            RoundedCornerShape(16.dp)
                                        )
                                        .clickable { offlineOnly = !offlineOnly }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = null,
                                        tint = if (offlineOnly) VibyColors.PitchBlack else VibyColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Downloaded Only",
                                        color = if (offlineOnly) VibyColors.PitchBlack else VibyColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (onClearCollection != null && tracks.isNotEmpty()) {
                                TextButton(
                                    onClick = { confirmClear = true },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Clear history", color = VibyColors.Danger, fontSize = 12.sp)
                                }
                            }
                        }

                        if (visibleTracks.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onShufflePlay(visibleTracks) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = "Shuffle Play",
                                        tint = VibyColors.TextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                FilledIconButton(
                                    onClick = {
                                        if (playingFromCollection) {
                                            onToggleActivePlayPause()
                                        } else {
                                            onPlayTrack(visibleTracks.first(), visibleTracks)
                                        }
                                    },
                                    shape = CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = accent,
                                        contentColor = VibyColors.PitchBlack
                                    ),
                                    modifier = Modifier.size(50.dp)
                                ) {
                                    Icon(
                                        imageVector = if (playingFromCollection) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playingFromCollection) "Pause" else "Play All",
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (showFilterBar) {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        placeholder = { Text("Filter tracks in $title", color = VibyColors.TextMuted, fontSize = 13.sp) },
                        singleLine = true,
                        trailingIcon = {
                            if (filterQuery.isNotEmpty()) {
                                IconButton(onClick = { filterQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = VibyColors.TextSecondary)
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = VibyColors.CardSurface,
                            unfocusedContainerColor = VibyColors.CardSurface,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = VibyColors.Hairline,
                            focusedTextColor = VibyColors.TextPrimary,
                            unfocusedTextColor = VibyColors.TextPrimary
                        )
                    )
                }
            }
        }

        if (visibleTracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            offlineOnly -> "No downloaded tracks in this collection."
                            filterQuery.isNotBlank() -> "No matching tracks."
                            else -> "No songs saved here yet."
                        },
                        color = VibyColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            items(visibleTracks, key = { it.videoId }) { track ->
                TrackRow(
                    track = track,
                    isActive = track.videoId == activeVideoId,
                    isLiked = likedVideoIds.contains(track.videoId),
                    isOffline = offlineVideoIds.contains(track.videoId),
                    downloadProgress = downloadProgress[track.videoId],
                    extraMetaSuffix = if (track.playCount > 0 && title == "Most Played") "${track.playCount}×" else null,
                    onClick = { onPlayTrack(track, visibleTracks) },
                    onToggleLike = { onToggleLike(track) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onDownloadClick = { onDownloadTrack(track) },
                    onCancelDownload = { onCancelDownload(track.videoId) },
                    onRemoveDownload = { onRemoveOfflineTrack(track.videoId) },
                    onSearchArtist = { onSearchArtist(track.artist) },
                    onShowDetails = { onShowDetails(track) },
                    onRemoveFromHistory = onRemoveFromHistory?.let { callback -> { callback(track) } },
                    onRemoveFromPlaylist = onRemoveFromPlaylist?.let { callback -> { callback(track) } }
                )
            }
        }
    }

    if (confirmClear && onClearCollection != null) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = VibyColors.CardSurface,
            title = { Text("Clear history?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("This clears all entries from Recently Played.", color = VibyColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearCollection()
                }) {
                    Text("Clear", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }

    if (confirmDeletePlaylist && onDeletePlaylist != null) {
        AlertDialog(
            onDismissRequest = { confirmDeletePlaylist = false },
            containerColor = VibyColors.CardSurface,
            title = { Text("Delete playlist?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"$title\" and its track list will be removed permanently.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeletePlaylist = false
                    onDeletePlaylist()
                }) {
                    Text("Delete", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletePlaylist = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }
}
