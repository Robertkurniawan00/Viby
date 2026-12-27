package com.viby.music.ui.screens

import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.core.app.NotificationManagerCompat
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Timer
import coil.compose.AsyncImage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.AccentPreset
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.SleepTimerOption
import com.viby.music.data.model.UserSettings
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.util.formatFileSize
import com.viby.music.ui.util.formatRemainingSeconds

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    sleepTimerOption: SleepTimerOption,
    sleepTimerRemainingSec: Int?,
    offlineTrackCount: Int,
    offlineBytesTotal: Long,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenStats: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectAccent: (AccentPreset) -> Unit,
    onToggleAutoPlayRadio: (Boolean) -> Unit,
    onToggleAutoSkipOnError: (Boolean) -> Unit,
    onToggleKeepPlayingInBackground: (Boolean) -> Unit,
    onToggleHideExplicit: (Boolean) -> Unit,
    onTogglePureAmoled: (Boolean) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleWifiOnlyDownloads: (Boolean) -> Unit,
    onToggleAutoDownloadLiked: (Boolean) -> Unit,
    onToggleSleepFadeOut: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onOpenAudioEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onVerifyRepairOffline: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearStreamCache: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onClearListeningHistory: () -> Unit,
    onRemoveAllDownloads: () -> Unit,
    onResetSettings: () -> Unit
) {
    val accent = vibyAccent()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showConfirmDeleteDownloads by remember { mutableStateOf(false) }
    var showConfirmResetSettings by remember { mutableStateOf(false) }

    fun checkNotifications() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    fun checkBatteryUnrestricted(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }

    var notificationsEnabled by remember { mutableStateOf(checkNotifications()) }
    var batteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = checkNotifications()
                batteryUnrestricted = checkBatteryUnrestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                    .padding(horizontal = 8.dp, vertical = 12.dp),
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
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Settings",
                    color = VibyColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Profile Section
        item {
            SectionHeader("Profile", accent)
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenProfile)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(VibyColors.ElevatedSurface)
                            .border(1.dp, accent.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!settings.profilePhotoPath.isNullOrBlank()) {
                            AsyncImage(
                                model = settings.profilePhotoPath,
                                contentDescription = "Profile photo",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = VibyColors.TextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = settings.profileName.ifBlank { "Add profile name" },
                            color = VibyColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (settings.profilePhotoPath.isNullOrBlank()) {
                                "Tap to add a profile photo from your device"
                            } else {
                                "Tap to edit name or change profile photo"
                            },
                            color = VibyColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Theme Accent Section
        item {
            SectionHeader("Theme Accent", accent)
            SettingsCard {
                FlowRow(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = preset == settings.accentPreset
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (selected) Color(preset.argb).copy(alpha = 0.18f)
                                    else VibyColors.ElevatedSurface
                                )
                                .border(
                                    1.dp,
                                    if (selected) Color(preset.argb) else VibyColors.Hairline,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { onSelectAccent(preset) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.argb))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = preset.label,
                                color = if (selected) Color(preset.argb) else VibyColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Audio Quality Section
        item {
            SectionHeader("Audio Quality", accent)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioQuality.entries.forEach { quality ->
                    val selected = settings.audioQuality == quality
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) accent.copy(alpha = 0.14f) else VibyColors.CardSurface)
                            .border(
                                0.8.dp,
                                if (selected) accent else VibyColors.Hairline,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectQuality(quality) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = quality.label,
                                color = if (selected) accent else VibyColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = quality.description,
                                color = VibyColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        // Playback Engine Section
        item {
            SectionHeader("Playback & Background", accent)
            SettingsCard {
                ActionRow(
                    icon = Icons.Rounded.Equalizer,
                    title = "Sound, Equalizer & Speed",
                    subtitle = buildString {
                        append("${settings.soundPreset.label} • ${settings.playbackSpeed}x")
                        if (kotlin.math.abs(settings.playbackPitch - 1.0f) >= 0.01f) {
                            append(" • Pitch ${settings.playbackPitch}x")
                        }
                        append(" • Bass ${if (settings.bassBoostLevel == 0) "Off" else "${settings.bassBoostLevel * 10}%"}")
                        if (settings.virtualizerLevel > 0) {
                            append(" • 3D ${settings.virtualizerLevel * 10}%")
                        }
                        if (settings.crossfeedEnabled) {
                            append(" • BS2B")
                        }
                    },
                    onClick = onOpenAudioEffects
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Auto-Play Studio Radio",
                    subtitle = "Queue similar official tracks after a single song",
                    checked = settings.autoPlayRadio,
                    accent = accent,
                    onCheckedChange = onToggleAutoPlayRadio
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Keep Playing in Background",
                    subtitle = "Continue audio even if app is swiped from Recents",
                    checked = settings.keepPlayingInBackground,
                    accent = accent,
                    onCheckedChange = onToggleKeepPlayingInBackground
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Auto-Skip Unplayable Track",
                    subtitle = "Jump to next song if a stream fails to load",
                    checked = settings.autoSkipOnError,
                    accent = accent,
                    onCheckedChange = onToggleAutoSkipOnError
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Media Notification Permission",
                    subtitle = if (notificationsEnabled) "Allowed — lock-screen controls active" else "Blocked — tap to allow in system settings",
                    onClick = {
                        val intent = Intent().apply {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            } else {
                                action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                                data = android.net.Uri.parse("package:${context.packageName}")
                            }
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Battery Optimization",
                    subtitle = if (batteryUnrestricted) "Unrestricted — safe for long screen-off play" else "Optimized — tap to prevent OEM sleep killing",
                    onClick = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(intent) }
                    }
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Sleep Timer Fade-Out",
                    subtitle = "Gently lower volume over the last 10s before pausing",
                    checked = settings.sleepTimerFadeOut,
                    accent = accent,
                    onCheckedChange = onToggleSleepFadeOut
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.Timer,
                    title = "Sleep Timer",
                    subtitle = when {
                        sleepTimerRemainingSec != null && sleepTimerRemainingSec > 0 ->
                            "Active • ${formatRemainingSeconds(sleepTimerRemainingSec)} left"
                        sleepTimerOption == SleepTimerOption.END_OF_TRACK ->
                            "Active • End of current track"
                        else -> "Off — tap to set preset or custom minutes"
                    },
                    onClick = onOpenSleepTimer
                )
            }
        }

        // Content & Display Section
        item {
            SectionHeader("Content & Display", accent)
            SettingsCard {
                ToggleRow(
                    title = "Hide Explicit Tracks",
                    subtitle = "Filter explicit songs from Home, Search & Radio",
                    checked = settings.hideExplicit,
                    accent = accent,
                    onCheckedChange = onToggleHideExplicit
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Pure AMOLED Now Playing",
                    subtitle = "Disable cover-art ambient tint (pure #000000)",
                    checked = settings.pureAmoledNoTint,
                    accent = accent,
                    onCheckedChange = onTogglePureAmoled
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Haptic Feedback",
                    subtitle = "Subtle vibration on transport and like taps",
                    checked = settings.hapticsEnabled,
                    accent = accent,
                    onCheckedChange = onToggleHaptics
                )
            }
        }

        // Offline, Data & Backup Section
        item {
            SectionHeader("Offline, Data & Backup", accent)
            SettingsCard {
                ToggleRow(
                    title = "Offline Mode Only",
                    subtitle = "Play strictly downloaded songs without internet",
                    checked = settings.offlineModeOnly,
                    accent = accent,
                    onCheckedChange = onToggleOfflineMode
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Wi-Fi Only Downloads",
                    subtitle = "Prevent offline audio downloads on metered data",
                    checked = settings.wifiOnlyDownloads,
                    accent = accent,
                    onCheckedChange = onToggleWifiOnlyDownloads
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ToggleRow(
                    title = "Auto-Download Liked Songs",
                    subtitle = "Save newly liked tracks for offline listening",
                    checked = settings.autoDownloadLiked,
                    accent = accent,
                    onCheckedChange = onToggleAutoDownloadLiked
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.BarChart,
                    title = "Your Sound (Listening Stats)",
                    subtitle = "Top tracks, artists & estimated listening time",
                    onClick = onOpenStats
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.Download,
                    title = "Export Library Backup (JSON)",
                    subtitle = "Save Liked Songs & Playlists to a local file",
                    onClick = onExportBackup
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.FileUpload,
                    title = "Import Library Backup (JSON)",
                    subtitle = "Restore Liked Songs & Playlists from backup",
                    onClick = onImportBackup
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.Build,
                    title = "Verify & Repair Offline Storage",
                    subtitle = "Clean orphan files and stale database refs",
                    onClick = onVerifyRepairOffline
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Clear Stream URL Cache",
                    subtitle = "Force fresh InnerTube stream resolution",
                    onClick = onClearStreamCache
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.History,
                    title = "Clear Search History",
                    subtitle = "Remove saved search queries",
                    onClick = onClearSearchHistory
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.History,
                    title = "Clear Listening History",
                    subtitle = "Reset Recently Played shelf",
                    onClick = onClearListeningHistory
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "Remove All Offline Downloads",
                    subtitle = "$offlineTrackCount tracks • ${formatFileSize(offlineBytesTotal)}",
                    isDanger = offlineTrackCount > 0,
                    onClick = {
                        if (offlineTrackCount > 0) showConfirmDeleteDownloads = true
                    }
                )
                HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                ActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    title = "Reset Settings to Default",
                    subtitle = "Restores theme, audio & playback toggles (keeps library)",
                    onClick = { showConfirmResetSettings = true }
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Viby v2.2.2",
                    color = VibyColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (showConfirmResetSettings) {
        AlertDialog(
            onDismissRequest = { showConfirmResetSettings = false },
            containerColor = VibyColors.CardSurface,
            title = {
                Text("Reset all settings?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Resets theme, audio quality, equalizer, playback, and download toggles to default. Your liked songs, playlists, and offline files stay intact.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmResetSettings = false
                    onResetSettings()
                }) {
                    Text("Reset", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmResetSettings = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }

    if (showConfirmDeleteDownloads) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteDownloads = false },
            containerColor = VibyColors.CardSurface,
            title = {
                Text("Remove all downloads?", color = VibyColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Deletes $offlineTrackCount offline audio files (${formatFileSize(offlineBytesTotal)}) from device storage.",
                    color = VibyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDeleteDownloads = false
                    onRemoveAllDownloads()
                }) {
                    Text("Remove All", color = VibyColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteDownloads = false }) {
                    Text("Cancel", color = VibyColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, accent: Color) {
    Text(
        text = title.uppercase(),
        color = accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.0.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(VibyColors.CardSurface)
            .border(0.6.dp, VibyColors.Hairline, RoundedCornerShape(12.dp))
    ) {
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = VibyColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = VibyColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VibyColors.PitchBlack,
                checkedTrackColor = accent,
                uncheckedThumbColor = VibyColors.TextSecondary,
                uncheckedTrackColor = VibyColors.ElevatedSurface
            )
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isDanger) VibyColors.Danger else VibyColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isDanger) VibyColors.Danger else VibyColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = VibyColors.TextSecondary,
                fontSize = 12.sp
            )
        }
    }
}
