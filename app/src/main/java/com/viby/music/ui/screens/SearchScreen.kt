package com.viby.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.SearchSort
import com.viby.music.data.model.Track
import com.viby.music.ui.components.TrackRow
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.viewmodel.SearchUiState

private val CURATED_MOODS = listOf(
    "Lo-Fi Beats",
    "K-Ballad",
    "Indie Pop",
    "Jazz Piano",
    "R&B Soul",
    "Synthwave",
    "Acoustic Chill",
    "City Pop"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    searchState: SearchUiState,
    results: List<Track>,
    suggestions: List<String>,
    searchHistory: List<String>,
    hideExplicit: Boolean,
    globalOfflineMode: Boolean,
    likedVideoIds: Set<String>,
    offlineVideoIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    activeVideoId: String?,
    bottomPadding: Dp,
    onQueryChanged: (String) -> Unit,
    onFillSuggestion: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectSort: (SearchSort) -> Unit,
    onToggleOfflineOnly: (Boolean) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRetry: () -> Unit,
    onPlayTrack: (Track, List<Track>?) -> Unit,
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
    val focusManager = LocalFocusManager.current
    val searchingOffline = searchState.offlineOnly || globalOfflineMode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack)
            .imePadding()
    ) {
        Text(
            text = "Search",
            color = VibyColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp)
        )

        OutlinedTextField(
            value = searchState.query,
            onValueChange = onQueryChanged,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = {
                Text(
                    text = if (searchingOffline) "Search downloaded tracks" else "Songs, artists, albums",
                    color = VibyColors.TextMuted,
                    fontSize = 14.sp
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = VibyColors.TextSecondary
                )
            },
            trailingIcon = {
                if (searchState.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = VibyColors.TextSecondary
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    onSubmitSearch(searchState.query)
                }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = VibyColors.CardSurface,
                unfocusedContainerColor = VibyColors.CardSurface,
                focusedBorderColor = accent,
                unfocusedBorderColor = VibyColors.Hairline,
                focusedTextColor = VibyColors.TextPrimary,
                unfocusedTextColor = VibyColors.TextPrimary
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Offline Toggle + Sort Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (searchingOffline) accent else VibyColors.CardSurface)
                    .border(
                        0.7.dp,
                        if (searchingOffline) accent else VibyColors.Hairline,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable(enabled = !globalOfflineMode) { onToggleOfflineOnly(!searchState.offlineOnly) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.OfflinePin,
                    contentDescription = null,
                    tint = if (searchingOffline) VibyColors.PitchBlack else VibyColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Offline Only",
                    color = if (searchingOffline) VibyColors.PitchBlack else VibyColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (results.isNotEmpty() || searchState.query.isNotBlank()) {
                SearchSort.entries.forEach { sort ->
                    val selected = sort == searchState.sort
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) accent else VibyColors.CardSurface)
                            .border(
                                0.7.dp,
                                if (selected) accent else VibyColors.Hairline,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectSort(sort) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = sort.label,
                            color = if (selected) VibyColors.PitchBlack else VibyColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            if (hideExplicit) {
                Text(
                    text = "• Explicit hidden",
                    color = VibyColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (!searchingOffline && searchState.query.isNotBlank() && suggestions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(VibyColors.CardSurface)
                    .border(0.6.dp, VibyColors.Hairline, RoundedCornerShape(10.dp))
            ) {
                suggestions.take(5).forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                onSubmitSearch(suggestion)
                            }
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = VibyColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = suggestion,
                            color = VibyColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onFillSuggestion(suggestion) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NorthWest,
                                contentDescription = "Fill query",
                                tint = VibyColors.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        when {
            searchState.isSearching -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 2.5.dp
                    )
                }
            }
            !searchingOffline && searchState.query.isBlank() -> {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = bottomPadding
                    )
                ) {
                    if (searchHistory.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Searches",
                                    color = VibyColors.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(onClick = onClearHistory) {
                                    Text(
                                        text = "Clear all",
                                        color = VibyColors.TextMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        items(searchHistory, key = { it }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        focusManager.clearFocus()
                                        onSubmitSearch(item)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = VibyColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = item,
                                    color = VibyColors.TextPrimary,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteHistoryItem(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove",
                                        tint = VibyColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(18.dp)) }
                    }

                    item {
                        Text(
                            text = "Browse",
                            color = VibyColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CURATED_MOODS.forEach { mood ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(VibyColors.CardSurface)
                                        .border(0.7.dp, VibyColors.Hairline, RoundedCornerShape(20.dp))
                                        .clickable {
                                            focusManager.clearFocus()
                                            onSubmitSearch(mood)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = mood,
                                        color = VibyColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
            !searchingOffline && searchState.error != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = bottomPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(text = searchState.error.orEmpty(), color = VibyColors.TextSecondary, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = VibyColors.PitchBlack
                        )
                    ) {
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchingOffline) "No matching offline tracks found." else "No tracks found.",
                        color = VibyColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = bottomPadding)
                ) {
                    items(results, key = { it.videoId }) { track ->
                        TrackRow(
                            track = track,
                            isActive = track.videoId == activeVideoId,
                            isLiked = likedVideoIds.contains(track.videoId),
                            isOffline = offlineVideoIds.contains(track.videoId),
                            downloadProgress = downloadProgress[track.videoId],
                            onClick = { onPlayTrack(track, results) },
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
}
