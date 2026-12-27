package com.viby.music.ui.screens

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.LyricsFontSize
import com.viby.music.data.model.RepeatMode
import com.viby.music.data.model.SleepTimerOption
import com.viby.music.data.model.Track
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.player.PlaybackState
import com.viby.music.player.VibyAudioProcessor
import com.viby.music.ui.components.LiveSpectrumMeter
import com.viby.music.ui.components.sharePlaylistText
import com.viby.music.ui.components.shareTrack
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatDurationMs
import com.viby.music.ui.util.formatEstimatedHoursMinutes
import com.viby.music.ui.util.formatRemainingSeconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    playbackState: PlaybackState,
    audioProcessor: VibyAudioProcessor,
    playbackSpeed: Float,
    lyricsFontSize: LyricsFontSize,
    hapticsEnabled: Boolean,
    isLiked: Boolean,
    isOffline: Boolean,
    downloadProgress: DownloadProgress?,
    upNextTrack: Track?,
    remainingQueueMs: Long,
    hasActiveAudioFx: Boolean,
    pureAmoledNoTint: Boolean,
    lyricsText: String?,
    isLoadingLyrics: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onRetry: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveOfflineTrack: (String) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioEffects: () -> Unit,
    onSearchArtist: (String) -> Unit,
    onStartRadio: (Track) -> Unit,
    onShowDetails: (Track) -> Unit,
    onRetryLyrics: () -> Unit,
    onSelectLyricsFontSize: (LyricsFontSize) -> Unit,
    onNotify: (String) -> Unit,
    onPlayQueueTrack: (Track) -> Unit,
    onRemoveFromQueue: (String) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onShuffleUpcomingQueue: () -> Unit,
    onClearUpcomingQueue: () -> Unit,
    onSaveQueueAsPlaylist: () -> Unit
) {
    val track = playbackState.currentTrack ?: return
    val accent = vibyAccent()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val isLocalTrack = LocalAudioImporter.isLocalTrackId(track.videoId)

    // ALWAYS fully opaque (alpha == 1f) composited over solid #000000 so nothing leaks through
    var topOpaqueColor by remember { mutableStateOf(VibyColors.PitchBlack) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var topMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(track.thumbnailUrl, pureAmoledNoTint) {
        if (pureAmoledNoTint || track.thumbnailUrl.isBlank()) {
            topOpaqueColor = VibyColors.PitchBlack
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context)
            .data(track.thumbnailUrl)
            .allowHardware(false)
            .build()
        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        if (bitmap == null) {
            topOpaqueColor = VibyColors.PitchBlack
            return@LaunchedEffect
        }
        val colorInt = withContext(Dispatchers.Default) {
            val palette = Palette.from(bitmap).generate()
            palette.getDarkMutedColor(palette.getMutedColor(0xFF000000.toInt()))
        }
        // Subtle opaque tint strictly blended onto PitchBlack (alpha is always 1.0f)
        topOpaqueColor = lerp(VibyColors.PitchBlack, Color(colorInt).copy(alpha = 1f), 0.24f)
    }

    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragValue by remember { mutableFloatStateOf(0f) }
    var showRemainingTime by remember { mutableStateOf(false) }
    var seekFeedbackText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(seekFeedbackText) {
        if (seekFeedbackText != null) {
            kotlinx.coroutines.delay(650L)
            seekFeedbackText = null
        }
    }

    val artworkScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1.0f else 0.94f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "artworkScale"
    )

    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    val sliderPosition = if (isDraggingSlider) {
        sliderDragValue
    } else {
        (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    val backgroundBrush = if (pureAmoledNoTint) {
        Brush.verticalGradient(listOf(VibyColors.PitchBlack, VibyColors.PitchBlack))
    } else {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to topOpaqueColor,
                0.55f to VibyColors.PitchBlack,
                1.0f to VibyColors.PitchBlack
            )
        )
    }

    val topBarBlock: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    tint = VibyColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when {
                        playbackState.errorMessage != null -> "UNAVAILABLE"
                        isLocalTrack -> "LOCAL AUDIO"
                        playbackState.isPlayingOffline -> "OFFLINE"
                        else -> "NOW PLAYING"
                    },
                    color = if (playbackState.errorMessage != null) VibyColors.Danger else VibyColors.TextSecondary,
                    fontSize = 10.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (playbackState.codecLabel.isNotBlank()) {
                    Text(
                        text = playbackState.codecLabel,
                        color = VibyColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp
                    )
                }
            }

            Box {
                IconButton(onClick = { topMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More Options",
                        tint = VibyColors.TextPrimary
                    )
                }
                DropdownMenu(
                    expanded = topMenuExpanded,
                    onDismissRequest = { topMenuExpanded = false },
                    containerColor = VibyColors.CardSurface
                ) {
                    DropdownMenuItem(
                        text = { Text("Add to Playlist", color = VibyColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = VibyColors.TextSecondary) },
                        onClick = { topMenuExpanded = false; onAddToPlaylist(track) }
                    )
                    if (!isLocalTrack && !isOffline && downloadProgress == null) {
                        DropdownMenuItem(
                            text = { Text("Download for Offline", color = VibyColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.DownloadForOffline, null, tint = accent) },
                            onClick = { topMenuExpanded = false; onDownloadTrack(track) }
                        )
                    } else if (isOffline) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (isLocalTrack) "Remove Local Track" else "Remove Download",
                                    color = VibyColors.Danger
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.DownloadDone, null, tint = VibyColors.Danger) },
                            onClick = { topMenuExpanded = false; onRemoveOfflineTrack(track.videoId) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Speed (${playbackSpeed}x)", color = VibyColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.Tune, null, tint = VibyColors.TextSecondary) },
                        onClick = { topMenuExpanded = false; onCycleSpeed() }
                    )
                    if (!isLocalTrack) {
                        DropdownMenuItem(
                            text = { Text("Start Song Radio", color = VibyColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = VibyColors.TextSecondary) },
                            onClick = { topMenuExpanded = false; onStartRadio(track) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("More by ${track.artist}", color = VibyColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.PersonSearch, null, tint = VibyColors.TextSecondary) },
                        onClick = { topMenuExpanded = false; onSearchArtist(track.artist) }
                    )
                    DropdownMenuItem(
                        text = { Text("Share Track", color = VibyColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.Share, null, tint = VibyColors.TextSecondary) },
                        onClick = { topMenuExpanded = false; shareTrack(context, track) }
                    )
                    DropdownMenuItem(
                        text = { Text("Track Info", color = VibyColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.Info, null, tint = VibyColors.TextSecondary) },
                        onClick = { topMenuExpanded = false; onShowDetails(track) }
                    )
                }
            }
        }
    }

    val controlsColumnBlock: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Title, Artist & single clean Heart action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = track.title,
                        color = VibyColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append(track.artist)
                            if (track.album.isNotBlank()) {
                                append(" · ")
                                append(track.album)
                            }
                        },
                        color = VibyColors.TextSecondary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (downloadProgress != null) {
                    IconButton(onClick = { onCancelDownload(track.videoId) }) {
                        val frac = downloadProgress.fraction
                        if (frac != null) {
                            CircularProgressIndicator(
                                progress = { frac },
                                color = accent,
                                trackColor = VibyColors.Hairline,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            CircularProgressIndicator(
                                color = accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = {
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleLike()
                }) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) accent else VibyColors.TextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            if (playbackState.errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VibyColors.CardSurface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = playbackState.errorMessage,
                        color = VibyColors.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Slim custom audiophile seekbar (3dp track + 10dp circular thumb)
            SlimSeekBar(
                progress = sliderPosition,
                activeColor = VibyColors.TextPrimary,
                inactiveColor = Color.White.copy(alpha = 0.16f),
                onValueChange = {
                    isDraggingSlider = true
                    sliderDragValue = it
                },
                onValueChangeFinished = {
                    val targetMs = (sliderDragValue * durationMs).toLong()
                    isDraggingSlider = false
                    onSeekTo(targetMs)
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val elapsedMs = (sliderPosition * durationMs).toLong()
                Text(
                    text = formatDurationMs(elapsedMs),
                    color = VibyColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (showRemainingTime && playbackState.durationMs > 0L) {
                        "-${formatDurationMs((playbackState.durationMs - elapsedMs).coerceAtLeast(0L))}"
                    } else {
                        formatDurationMs(playbackState.durationMs)
                    },
                    color = VibyColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { showRemainingTime = !showRemainingTime }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Spacious symmetrical transport row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playbackState.shuffleEnabled) accent else VibyColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(52.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = VibyColors.TextPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
                FilledIconButton(
                    onClick = {
                        if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = VibyColors.TextPrimary,
                        contentColor = VibyColors.PitchBlack
                    ),
                    modifier = Modifier.size(68.dp)
                ) {
                    if (playbackState.isBuffering) {
                        CircularProgressIndicator(
                            color = VibyColors.PitchBlack,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        AnimatedContent(targetState = playbackState.isPlaying, label = "npPlayPause") { playing ->
                            Icon(
                                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play or Pause",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onSkipNext, modifier = Modifier.size(52.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = VibyColors.TextPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = if (playbackState.repeatMode != RepeatMode.OFF) accent else VibyColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Minimal borderless live FFT spectrum driven strictly by PCM samples
            LiveSpectrumMeter(
                audioProcessor = audioProcessor,
                isPlaying = playbackState.isPlaying
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Clean 4-item bottom utility bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerUtilButton(
                    icon = Icons.Rounded.MusicNote,
                    label = "Lyrics",
                    active = false,
                    onClick = { showLyricsSheet = true }
                )
                PlayerUtilButton(
                    icon = Icons.Rounded.Tune,
                    label = "Sound",
                    active = hasActiveAudioFx,
                    onClick = onOpenAudioEffects
                )
                val timerActive = playbackState.sleepTimerOption != SleepTimerOption.OFF
                val timerLabel = when {
                    playbackState.sleepTimerRemainingSec != null && playbackState.sleepTimerRemainingSec > 0 ->
                        formatRemainingSeconds(playbackState.sleepTimerRemainingSec)
                    playbackState.sleepTimerOption == SleepTimerOption.END_OF_TRACK -> "End"
                    else -> "Timer"
                }
                PlayerUtilButton(
                    icon = Icons.Rounded.Timer,
                    label = timerLabel,
                    active = timerActive,
                    onClick = onOpenSleepTimer
                )
                PlayerUtilButton(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Queue",
                    active = false,
                    onClick = { showQueueSheet = true }
                )
            }

            if (upNextTrack != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSkipNext() }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "UP NEXT  ",
                        color = VibyColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "${upNextTrack.title} · ${upNextTrack.artist}",
                        color = VibyColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // Outer solid black layer GUARANTEES zero transparency and consumes stray clicks
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack)
            .background(backgroundBrush)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
    ) {
        val useTwoPane = (maxWidth >= 600.dp && maxWidth > maxHeight) || maxHeight < 540.dp

        if (useTwoPane) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 1040.dp)) {
                    topBarBlock()
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = minOf(maxWidth, maxHeight)
                        Box(
                            modifier = Modifier
                                .size(artSize)
                                .graphicsLayer {
                                    scaleX = artworkScale
                                    scaleY = artworkScale
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .background(VibyColors.CardSurface)
                                .pointerInput(track.videoId) {
                                    detectTapGestures(
                                        onDoubleTap = { offset ->
                                            if (offset.x < size.width / 2f) {
                                                onSeekRelative(-10_000L)
                                                seekFeedbackText = "-10s"
                                            } else {
                                                onSeekRelative(10_000L)
                                                seekFeedbackText = "+10s"
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = track.thumbnailUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            seekFeedbackText?.let { label ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(VibyColors.PitchBlack.copy(alpha = 0.78f))
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = VibyColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        controlsColumnBlock()
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 520.dp)
                        .padding(horizontal = 26.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    topBarBlock()
                    Spacer(modifier = Modifier.height(18.dp))
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = minOf(maxWidth, maxHeight)
                        Box(
                            modifier = Modifier
                                .size(artSize)
                                .graphicsLayer {
                                    scaleX = artworkScale
                                    scaleY = artworkScale
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .background(VibyColors.CardSurface)
                                .pointerInput(track.videoId) {
                                    detectTapGestures(
                                        onDoubleTap = { offset ->
                                            if (offset.x < size.width / 2f) {
                                                onSeekRelative(-10_000L)
                                                seekFeedbackText = "-10s"
                                            } else {
                                                onSeekRelative(10_000L)
                                                seekFeedbackText = "+10s"
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = track.thumbnailUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            seekFeedbackText?.let { label ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(VibyColors.PitchBlack.copy(alpha = 0.78f))
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = VibyColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    controlsColumnBlock()
                }
            }
        }
    }

    if (showQueueSheet) {
        val listState = rememberLazyListState()
        LaunchedEffect(showQueueSheet) {
            val activeIdx = playbackState.queue.indexOfFirst { it.videoId == track.videoId }
            if (activeIdx >= 0) {
                listState.scrollToItem(activeIdx)
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = VibyColors.ElevatedSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Up Next (${playbackState.queue.size})",
                            color = VibyColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (remainingQueueMs > 0L) {
                            Text(
                                text = "${formatEstimatedHoursMinutes(remainingQueueMs)} left",
                                color = VibyColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onShuffleUpcomingQueue,
                            enabled = playbackState.queue.size > 2
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "Shuffle Queue",
                                tint = if (playbackState.queue.size > 2) accent else VibyColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                showQueueSheet = false
                                onSaveQueueAsPlaylist()
                            },
                            enabled = playbackState.queue.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "Save Queue as Playlist",
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = { sharePlaylistText(context, "Up Next Queue", playbackState.queue) },
                            enabled = playbackState.queue.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share Queue",
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onClearUpcomingQueue,
                            enabled = playbackState.queue.size > 1
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear Upcoming",
                                tint = if (playbackState.queue.size > 1) VibyColors.Danger else VibyColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                LazyColumn(state = listState) {
                    itemsIndexed(
                        items = playbackState.queue,
                        key = { _, item -> item.videoId }
                    ) { index, item ->
                        val isCurrent = item.videoId == track.videoId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPlayQueueTrack(item)
                                    showQueueSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = if (isCurrent) accent else VibyColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.artist,
                                    color = VibyColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index > 0) {
                                IconButton(
                                    onClick = { onMoveQueueItem(index, index - 1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Move Up",
                                        tint = VibyColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (index < playbackState.queue.lastIndex) {
                                IconButton(
                                    onClick = { onMoveQueueItem(index, index + 1) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = "Move Down",
                                        tint = VibyColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (!isCurrent) {
                                IconButton(
                                    onClick = { onRemoveFromQueue(item.videoId) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove from queue",
                                        tint = VibyColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLyricsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLyricsSheet = false },
            containerColor = VibyColors.ElevatedSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.78f)
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lyrics",
                        color = VibyColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LyricsFontSize.entries.forEach { sz ->
                            val selected = sz == lyricsFontSize
                            Box(
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) accent.copy(alpha = 0.2f) else VibyColors.CardSurface)
                                    .clickable { onSelectLyricsFontSize(sz) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = sz.label.first().toString(),
                                    color = if (selected) accent else VibyColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (!lyricsText.isNullOrBlank()) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(lyricsText))
                                    onNotify("Lyrics copied to clipboard")
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Lyrics",
                                    tint = VibyColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(onClick = onRetryLyrics, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reload Lyrics",
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                when {
                    isLoadingLyrics -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = accent)
                        }
                    }
                    lyricsText.isNullOrBlank() -> {
                        Text(
                            text = "Lyrics are not available for this track.",
                            color = VibyColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    else -> {
                        Text(
                            text = lyricsText,
                            color = VibyColors.TextPrimary,
                            fontSize = lyricsFontSize.sizeSp.sp,
                            lineHeight = lyricsFontSize.lineHeightSp.sp,
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlimSeekBar(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onValueChange(frac)
                    onValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onValueChange(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onValueChange(frac)
                    },
                    onDragEnd = { onValueChangeFinished() },
                    onDragCancel = { onValueChangeFinished() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val trackH = 3.dp.toPx()
            val cy = size.height / 2f
            val thumbR = 5.dp.toPx()
            val activeW = (size.width * clamped).coerceIn(0f, size.width)
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
            if (activeW > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(activeW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                )
            }
            drawCircle(
                color = activeColor,
                radius = thumbR,
                center = Offset(activeW.coerceIn(thumbR, (size.width - thumbR).coerceAtLeast(thumbR)), cy)
            )
        }
    }
}

@Composable
private fun PlayerUtilButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val accent = vibyAccent()
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else VibyColors.TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (active) accent else VibyColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
