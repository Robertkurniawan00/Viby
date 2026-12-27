package com.viby.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.GeneratedMix
import com.viby.music.data.model.HomeFilter
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.OfflineTrackInfo
import com.viby.music.data.model.Track
import com.viby.music.data.repository.MixGenerator
import com.viby.music.ui.components.MixCoverArt
import com.viby.music.ui.components.TrackRow
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.theme.vibyLayout
import com.viby.music.ui.viewmodel.HomeUiState
import java.util.Calendar

private sealed class QuickTile {
    data class Liked(val count: Int) : QuickTile()
    data class Downloads(val count: Int) : QuickTile()
    data class MostPlayed(val count: Int) : QuickTile()
    data class Recent(val count: Int) : QuickTile()
    data class Playlist(val playlist: LocalPlaylist) : QuickTile()
}

@Composable
fun HomeScreen(
    homeState: HomeUiState,
    homeFilter: HomeFilter,
    offlineModeOnly: Boolean,
    profileName: String,
    profilePhotoPath: String?,
    recentlyPlayed: List<Track>,
    likedTracks: List<Track>,
    offlineTracks: List<OfflineTrackInfo>,
    mostPlayedCount: Int,
    playlists: List<LocalPlaylist>,
    generatedMixes: List<GeneratedMix>,
    isRefreshingMixes: Boolean,
    likedVideoIds: Set<String>,
    offlineVideoIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    activeVideoId: String?,
    bottomPadding: Dp,
    onSelectHomeFilter: (HomeFilter) -> Unit,
    onPlayTrack: (Track, List<Track>?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveOfflineTrack: (String) -> Unit,
    onSearchArtist: (String) -> Unit,
    onShowDetails: (Track) -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenMix: (String) -> Unit,
    onRefreshMixes: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onDisableOfflineMode: () -> Unit,
    onRefresh: () -> Unit
) {
    val accent = vibyAccent()
    val layout = vibyLayout()
    val baseGreeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    val formattedName = profileName.trim().replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
    val greeting = if (formattedName.isNotBlank()) "$baseGreeting, $formattedName" else baseGreeting

    val quickTiles = buildList<QuickTile> {
        add(QuickTile.Liked(likedTracks.size))
        add(QuickTile.Downloads(offlineTracks.size))
        val pinnedFirst = playlists.sortedByDescending { it.isPinned }
        pinnedFirst.take(2).forEach { add(QuickTile.Playlist(it)) }
        if (size < 4 && mostPlayedCount > 0) {
            add(QuickTile.MostPlayed(mostPlayedCount))
        }
        if (size < 4 && recentlyPlayed.isNotEmpty()) {
            add(QuickTile.Recent(recentlyPlayed.size))
        }
        // Keep compact 2-column grid strictly symmetric (never leave 1 orphan tile!)
        if (layout.quickAccessColumns == 2 && size == 3) {
            removeAt(lastIndex)
        }
    }

    val feedTitle = when (homeFilter) {
        HomeFilter.ALL -> if (offlineModeOnly) "Offline Library" else "Quick Picks"
        HomeFilter.OFFLINE -> "Offline Downloads"
        HomeFilter.LIKED -> "Liked Songs"
        HomeFilter.RECENT -> "Listening History"
    }

    val feedTracks = when (homeFilter) {
        HomeFilter.ALL -> if (offlineModeOnly) offlineTracks.map { it.track } else homeState.quickPicks
        HomeFilter.OFFLINE -> offlineTracks.map { it.track }
        HomeFilter.LIKED -> likedTracks
        HomeFilter.RECENT -> recentlyPlayed
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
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
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greeting,
                            color = VibyColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (offlineModeOnly) {
                            Text(
                                text = "Offline mode",
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.3.sp
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                            tint = VibyColors.TextSecondary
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
        }

        // Spotify-style Quick Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HomeFilter.entries.forEach { filter ->
                    val selected = homeFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (selected) accent else VibyColors.Hairline,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { onSelectHomeFilter(filter) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = filter.label,
                            color = if (selected) VibyColors.PitchBlack else VibyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (offlineModeOnly) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .border(0.7.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.OfflineBolt,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Offline Mode active (${offlineTracks.size} ready)",
                            color = VibyColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    TextButton(onClick = onDisableOfflineMode, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Go Online", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        // Adaptive Quick Access Grid (2 cols phone, 3 medium, 4 tablet/desktop)
        item {
            val cols = layout.quickAccessColumns
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickTiles.chunked(cols).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            when (tile) {
                                is QuickTile.Liked -> QuickAccessTile(
                                    title = "Liked Songs",
                                    subtitle = "${tile.count} tracks",
                                    icon = Icons.Rounded.Favorite,
                                    accentBg = true,
                                    coverUrl = null,
                                    onClick = onOpenLikedSongs,
                                    modifier = Modifier.weight(1f)
                                )
                                is QuickTile.Downloads -> QuickAccessTile(
                                    title = "Downloads",
                                    subtitle = "${tile.count} offline",
                                    icon = Icons.Rounded.DownloadDone,
                                    accentBg = tile.count > 0,
                                    coverUrl = null,
                                    onClick = onOpenDownloads,
                                    modifier = Modifier.weight(1f)
                                )
                                is QuickTile.MostPlayed -> QuickAccessTile(
                                    title = "Most Played",
                                    subtitle = "${tile.count} tracks",
                                    icon = Icons.Rounded.Whatshot,
                                    accentBg = false,
                                    coverUrl = null,
                                    onClick = onOpenMostPlayed,
                                    modifier = Modifier.weight(1f)
                                )
                                is QuickTile.Recent -> QuickAccessTile(
                                    title = "Recent",
                                    subtitle = "${tile.count} played",
                                    icon = Icons.Rounded.History,
                                    accentBg = false,
                                    coverUrl = null,
                                    onClick = onOpenRecentlyPlayed,
                                    modifier = Modifier.weight(1f)
                                )
                                is QuickTile.Playlist -> QuickAccessTile(
                                    title = tile.playlist.name,
                                    subtitle = "${tile.playlist.trackCount} tracks",
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    accentBg = false,
                                    coverUrl = tile.playlist.coverUrl,
                                    onClick = { onOpenPlaylist(tile.playlist.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        repeat((cols - rowTiles.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Made For You Shelf (Release Radar, Discover Weekly, Daily Mixes, Genre Mix)
        if (homeFilter == HomeFilter.ALL && (generatedMixes.isNotEmpty() || isRefreshingMixes)) {
            item {
                val lastUpdated = generatedMixes.maxOfOrNull { it.updatedAtMs }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Made For You",
                            color = VibyColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (lastUpdated != null) {
                                "Updated ${MixGenerator.formatCycleDateShort(lastUpdated)} • Auto-updates every Friday"
                            } else {
                                "Building your weekly official audio mixes…"
                            },
                            color = VibyColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (isRefreshingMixes) {
                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else if (!offlineModeOnly) {
                        IconButton(onClick = onRefreshMixes) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh weekly mixes",
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (generatedMixes.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(generatedMixes, key = { it.id }) { mix ->
                            Column(
                                modifier = Modifier
                                    .width(152.dp)
                                    .clickable { onOpenMix(mix.id) }
                            ) {
                                MixCoverArt(
                                    mix = mix,
                                    modifier = Modifier.size(152.dp)
                                )
                                Spacer(modifier = Modifier.height(7.dp))
                                Text(
                                    text = mix.title,
                                    color = VibyColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = mix.subtitle,
                                    color = VibyColors.TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Curating Release Radar & Discover Weekly (50+ tracks)…",
                            color = VibyColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // Your Top Artists Shelf (circular artist avatars from listening history & mixes)
        if (homeFilter == HomeFilter.ALL) {
            val artistCards = (
                recentlyPlayed +
                    likedTracks +
                    generatedMixes.flatMap { it.tracks.take(10) } +
                    homeState.quickPicks
                )
                .filter {
                    val a = it.artist.trim()
                    a.isNotBlank() &&
                        !a.equals("Unknown Artist", ignoreCase = true) &&
                        !a.equals("Local File", ignoreCase = true) &&
                        it.thumbnailUrl.isNotBlank()
                }
                .map { track ->
                    val primaryArtist = track.artist
                        .split(Regex("""\s*(?:&|,|feat\.?|ft\.?|×)\s*""", RegexOption.IGNORE_CASE))
                        .firstOrNull()?.trim().orEmpty().ifBlank { track.artist }
                    primaryArtist to track.thumbnailUrl
                }
                .distinctBy { it.first.lowercase() }
                .take(12)

            if (artistCards.isNotEmpty()) {
                item {
                    Text(
                        text = "Your Top Artists",
                        color = VibyColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(artistCards, key = { "artist_${it.first.lowercase()}" }) { (artistName, thumbUrl) ->
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .clickable { onSearchArtist(artistName) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = artistName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(92.dp)
                                        .clip(CircleShape)
                                        .background(VibyColors.CardSurface)
                                )
                                Spacer(modifier = Modifier.height(7.dp))
                                Text(
                                    text = artistName,
                                    color = VibyColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                }
            }
        }

        // Recently Played Shelf (shown on All filter)
        if (homeFilter == HomeFilter.ALL && recentlyPlayed.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recently Played",
                        color = VibyColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onOpenRecentlyPlayed) {
                        Text(
                            text = "See all",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(recentlyPlayed.take(12), key = { it.videoId }) { track ->
                        RecentTrackCard(
                            track = track,
                            isActive = track.videoId == activeVideoId,
                            onClick = { onPlayTrack(track, recentlyPlayed) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // Active Feed Header + Shuffle All
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = feedTitle,
                    color = VibyColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                if (feedTracks.size > 1) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(VibyColors.CardSurface)
                            .border(0.7.dp, VibyColors.Hairline, RoundedCornerShape(16.dp))
                            .clickable {
                                val shuffled = feedTracks.shuffled()
                                onPlayTrack(shuffled.first(), shuffled)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle $feedTitle",
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Shuffle",
                            color = VibyColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        val showRemoteLoading = homeFilter == HomeFilter.ALL && !offlineModeOnly && homeState.isLoading
        val showRemoteError = homeFilter == HomeFilter.ALL && !offlineModeOnly && homeState.error != null

        when {
            showRemoteLoading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            }
            showRemoteError -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = homeState.error.orEmpty(),
                            color = VibyColors.TextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = VibyColors.PitchBlack
                            )
                        ) {
                            Text("Retry", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            feedTracks.isEmpty() -> {
                item {
                    Text(
                        text = when (homeFilter) {
                            HomeFilter.OFFLINE -> "No offline tracks downloaded yet."
                            HomeFilter.LIKED -> "No liked tracks yet."
                            HomeFilter.RECENT -> "Play a song to build your history."
                            HomeFilter.ALL -> if (offlineModeOnly) "No offline tracks available." else "No tracks available right now."
                        },
                        color = VibyColors.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                    )
                }
            }
            else -> {
                items(feedTracks, key = { "${homeFilter.name}_${it.videoId}" }) { track ->
                    TrackRow(
                        track = track,
                        isActive = track.videoId == activeVideoId,
                        isLiked = likedVideoIds.contains(track.videoId),
                        isOffline = offlineVideoIds.contains(track.videoId),
                        downloadProgress = downloadProgress[track.videoId],
                        onClick = { onPlayTrack(track, feedTracks) },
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
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentBg: Boolean,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = vibyAccent()
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(VibyColors.CardSurface)
            .border(0.6.dp, VibyColors.Hairline, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(
                    if (accentBg) accent.copy(alpha = 0.16f)
                    else VibyColors.ElevatedSurface
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accentBg) accent else VibyColors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.padding(end = 8.dp)) {
            Text(
                text = title,
                color = VibyColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = VibyColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RecentTrackCard(
    track: Track,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val accent = vibyAccent()
    Column(
        modifier = Modifier
            .width(132.dp)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = track.thumbnailUrl,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(VibyColors.CardSurface)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = track.title,
            color = if (isActive) accent else VibyColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = VibyColors.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
