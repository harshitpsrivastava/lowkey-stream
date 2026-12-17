package com.lowkey.music.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.ui.LowkeyUiState
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.MainTab
import com.lowkey.music.ui.theme.LowkeyCard
import com.lowkey.music.ui.theme.LowkeyIce
import com.lowkey.music.ui.theme.LowkeyLime
import com.lowkey.music.ui.theme.LowkeyMuted
import com.lowkey.music.ui.theme.LowkeySurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LowkeyAppScreen(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onEnterPiP: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    var showFullPlayer by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    if (state.activeYouTubeVideo != null) {
        YouTubeForegroundPlayerScreen(
            video = state.activeYouTubeVideo,
            onEnterPiP = onEnterPiP,
            onClose = { viewModel.closeYouTubeForeground() }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.background(LowkeySurface)) {
                state.currentTrack?.let { current ->
                    MiniPlayerBar(
                        track = current,
                        isPlaying = state.isPlaying,
                        progressFraction = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f,
                        onOpenPlayer = { showFullPlayer = true },
                        onPlayPause = { viewModel.togglePlayPause() },
                        onNext = { viewModel.skipNext() },
                        onPrev = { viewModel.skipPrevious() }
                    )
                }
                NavigationBar(containerColor = LowkeySurface) {
                    MainTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            MainTab.HOME -> Icons.Filled.Home
                            MainTab.SEARCH -> Icons.Filled.Search
                            MainTab.OFFLINE -> Icons.Filled.LibraryMusic
                            MainTab.SETTINGS -> Icons.Filled.Settings
                        }
                        NavigationBarItem(
                            selected = state.activeTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.activeTab) {
                MainTab.HOME -> HomeTab(state = state, viewModel = viewModel)
                MainTab.SEARCH -> SearchTab(state = state, viewModel = viewModel)
                MainTab.OFFLINE -> OfflineTab(state = state, viewModel = viewModel)
                MainTab.SETTINGS -> SettingsTab(
                    state = state,
                    viewModel = viewModel,
                    onRequestNotificationPermission = onRequestNotificationPermission
                )
            }
        }
    }

    if (showFullPlayer) {
        ModalBottomSheet(
            onDismissRequest = { showFullPlayer = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LowkeySurface
        ) {
            FullPlayerSheetContent(
                state = state,
                viewModel = viewModel,
                onDismiss = { showFullPlayer = false }
            )
        }
    }

    if (state.showProfileDialog) {
        var dialogName by remember(state.profileName, state.showProfileDialog) { mutableStateOf(state.profileName) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissProfilePrompt() },
            containerColor = LowkeySurface,
            title = {
                Text(
                    text = "Welcome to Lowkey",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your name for your Home greeting. It stays saved on your phone even if you close or swipe away the app.",
                        color = LowkeyMuted,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = dialogName,
                        onValueChange = { if (it.length <= 32) dialogName = it },
                        singleLine = true,
                        label = { Text("Your name") },
                        placeholder = { Text("e.g. Alex") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.saveProfileName(dialogName) },
                    enabled = dialogName.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = Color.Black)
                ) {
                    Text("Save name", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissProfilePrompt() }) {
                    Text("Keep Jamie", color = LowkeyMuted)
                }
            }
        )
    }
}

@Composable
private fun HomeTab(state: LowkeyUiState, viewModel: LowkeyViewModel) {
    val leadMix = state.regionalMoodMixes.firstOrNull()
    val greeting = state.greetingSlot
    val profileInitial = state.displayProfileName.firstOrNull()?.uppercaseChar()?.toString() ?: "J"
    val greetingColors = if (greeting.isNightVibes) {
        listOf(Color(0xFF121829), Color(0xFF1D1732))
    } else {
        listOf(Color(0xFF1B241E), Color(0xFF1D2230))
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = LowkeyCard),
                border = if (greeting.isNightVibes) BorderStroke(1.dp, LowkeyIce.copy(alpha = 0.35f)) else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(greetingColors))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = greeting.eyebrow,
                                color = if (greeting.isNightVibes) LowkeyIce else LowkeyLime,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = CircleShape,
                                color = LowkeySurface,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clickable { viewModel.openProfilePrompt() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = profileInitial,
                                        color = LowkeyLime,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${greeting.period}, ${state.displayProfileName} ${greeting.icon}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = greeting.subtitle,
                            color = LowkeyMuted,
                            fontSize = 13.sp
                        )
                        if (greeting.formattedDateTime.isNotBlank()) {
                            Text(
                                text = "${greeting.formattedDateTime} · ${state.selectedLocation.label.uppercase()} · ${state.selectedEra.label.uppercase()}",
                                color = LowkeyMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (leadMix != null) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = LowkeyCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF1F2B3D), Color(0xFF282038))
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(leadMix.badge, color = LowkeyIce, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(leadMix.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${state.selectedLocation.label} (${state.selectedStyles.joinToString(", ")}) · ${state.selectedEra.label}",
                                color = LowkeyMuted,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { viewModel.openAndPlayMix(leadMix, autoPlay = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = Color.Black)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stream Now", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (state.recommendedMixes.isNotEmpty()) {
            item {
                Text("Recommended just for you", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.recommendedMixes) { mix ->
                        MixCard(
                            mix = mix,
                            isDeleteReady = state.deleteReadyMixId == mix.id,
                            onClick = {
                                if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                                else viewModel.openAndPlayMix(mix, autoPlay = true)
                            },
                            onLongPress = { viewModel.markPlaylistDeleteReady(mix.id) },
                            onDelete = { viewModel.deletePlaylistMix(mix) }
                        )
                    }
                }
            }
        }

        item {
            Text("${state.selectedLocation.label} · ${state.selectedEra.label}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.regionalMoodMixes) { mix ->
                    MixCard(
                        mix = mix,
                        isDeleteReady = state.deleteReadyMixId == mix.id,
                        onClick = {
                            if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                            else viewModel.openAndPlayMix(mix, autoPlay = true)
                        },
                        onLongPress = { viewModel.markPlaylistDeleteReady(mix.id) },
                        onDelete = { viewModel.deletePlaylistMix(mix) }
                    )
                }
            }
        }

        if (state.usePcServer && state.pcServerMixes.isNotEmpty()) {
            item {
                Text("From Your PC (server.py)", color = LowkeyIce, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.pcServerMixes) { mix ->
                        MixCard(
                            mix = mix,
                            isDeleteReady = state.deleteReadyMixId == mix.id,
                            onClick = {
                                if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                                else viewModel.openAndPlayMix(mix, autoPlay = true)
                            },
                            onLongPress = { viewModel.markPlaylistDeleteReady(mix.id) },
                            onDelete = { viewModel.deletePlaylistMix(mix) }
                        )
                    }
                }
            }
        }

        if (state.activePlaylistTracks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Playing: ${state.activePlaylistName}",
                        fontWeight = FontWeight.SemiBold,
                        color = LowkeyLime,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = state.shuffleEnabled,
                            onClick = { viewModel.toggleShuffle() },
                            label = { Text(if (state.shuffleEnabled) "Shuffle On" else "Shuffle", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = state.repeatEnabled,
                            onClick = { viewModel.toggleRepeat() },
                            label = { Text(if (state.repeatEnabled) "Repeat On" else "Repeat", fontSize = 11.sp) }
                        )
                    }
                }
            }
            itemsIndexed(state.activePlaylistTracks) { idx, track ->
                val saved = state.offlineTracks.any { it.id == track.id }
                TrackRowItem(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isOfflineSaved = saved,
                    onPlay = {
                        viewModel.playQueue(
                            tracks = state.activePlaylistTracks,
                            startIndex = idx,
                            playlistId = state.activePlaylistName,
                            playlistName = state.activePlaylistName
                        )
                    },
                    onQueue = { viewModel.addTrackToQueue(track) },
                    onDownload = { viewModel.downloadOffline(track) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MixCard(
    mix: PlaylistMix,
    isDeleteReady: Boolean = false,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .width(168.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        shape = RoundedCornerShape(14.dp),
        border = if (isDeleteReady) BorderStroke(1.5.dp, Color(0xFFEF4444)) else null,
        colors = CardDefaults.cardColors(containerColor = LowkeyCard)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF28374E), Color(0xFF1A2230)))),
                contentAlignment = Alignment.Center
            ) {
                Text(mix.badge, color = LowkeyLime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (isDeleteReady) {
                    Surface(
                        color = Color(0xFFE03A42),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clickable(onClick = onDelete)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Delete playlist", tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Delete", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text(mix.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(mix.subtitle, color = LowkeyMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SearchTab(state: LowkeyUiState, viewModel: LowkeyViewModel) {
    var query by remember { mutableStateOf(state.searchQuery) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search open audio & restriction-free YouTube") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { viewModel.searchAll(query) }) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.restrictionFreeOnly,
                    onClick = { viewModel.toggleRestrictionFreeOnly() },
                    label = { Text("Restriction-free") }
                )
                FilterChip(
                    selected = state.showPreviewResults,
                    onClick = { viewModel.toggleShowPreviewResults() },
                    label = { Text("30s preview") }
                )
            }
        }
        if (state.searching) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = LowkeyLime) }
        }
        if (state.spotubeSearchResults.isNotEmpty()) {
            item {
                Text("Spotube Open Audio (Plays in Background Notification)", color = LowkeyLime, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            itemsIndexed(state.spotubeSearchResults) { idx, track ->
                val saved = state.offlineTracks.any { it.id == track.id }
                TrackRowItem(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isOfflineSaved = saved,
                    onPlay = {
                        viewModel.playQueue(state.spotubeSearchResults, idx, "search-$query", "Search: $query")
                    },
                    onQueue = { viewModel.addTrackToQueue(track) },
                    onDownload = { viewModel.downloadOffline(track) }
                )
            }
        }
        if (state.youtubeSearchResults.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("YouTube (Foreground / Picture-in-Picture)", color = LowkeyIce, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            items(state.youtubeSearchResults) { video ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.openYouTubeForeground(video) },
                    colors = CardDefaults.cardColors(containerColor = LowkeyCard)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = video.title,
                            modifier = Modifier
                                .size(64.dp, 46.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(video.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${video.channelTitle} · ${video.duration}", color = LowkeyMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Watch YouTube", tint = LowkeyIce)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineTab(state: LowkeyUiState, viewModel: LowkeyViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Offline Downloads", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Stored locally and played by Media3 foreground service without internet.", color = LowkeyMuted, fontSize = 13.sp)
        }
        if (state.offlineTracks.isEmpty()) {
            item {
                Text("No offline tracks saved yet. Tap ↓ on any Spotube track.", color = LowkeyMuted, modifier = Modifier.padding(top = 18.dp))
            }
        } else {
            itemsIndexed(state.offlineTracks) { idx, track ->
                TrackRowItem(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isOfflineSaved = true,
                    onPlay = { viewModel.playQueue(state.offlineTracks, idx, "offline", "Offline Downloads") },
                    onQueue = { viewModel.addTrackToQueue(track) },
                    onDownload = {}
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onRequestNotificationPermission: () -> Unit
) {
    var serverText by remember(state.serverBaseUrl) { mutableStateOf(state.serverBaseUrl) }
    var profileInput by remember(state.profileName) { mutableStateOf(state.profileName) }
    val profileInitial = state.displayProfileName.firstOrNull()?.uppercaseChar()?.toString() ?: "J"
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = LowkeyCard) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(shape = CircleShape, color = LowkeyLime, modifier = Modifier.size(40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(profileInitial, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Your Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Signed in as ${state.displayProfileName} · Saved permanently on device",
                                color = LowkeyMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                    OutlinedTextField(
                        value = profileInput,
                        onValueChange = { if (it.length <= 32) profileInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Display name") },
                        placeholder = { Text("Enter your name (e.g. Alex)") },
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.saveProfileName(profileInput) },
                        enabled = profileInput.trim().isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = Color.Black)
                    ) {
                        Text("Save name", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "Phone clock greetings: 4:00 AM–11:59 AM Good Morning · 12:00 PM–4:00 PM Good Afternoon · 4:00 PM–9:59 PM Good Evening · 10:00 PM–4:00 AM Night Vibes.",
                        color = LowkeyMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
        item {
            Text("Region & Audio Preferences", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Locked to selected region across Home & Spotube results.", color = LowkeyMuted, fontSize = 13.sp)
        }
        item {
            Text("Location", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RegionCatalog.presets.forEach { preset ->
                    FilterChip(
                        selected = preset.id == state.selectedLocation.id,
                        onClick = { viewModel.updateRegion(preset.id) },
                        label = { Text(preset.label) }
                    )
                }
            }
        }
        if (state.selectedLocation.styles.isNotEmpty()) {
            item {
                Text("Regional Styles", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.selectedLocation.styles.forEach { style ->
                        FilterChip(
                            selected = state.selectedStyles.contains(style),
                            onClick = { viewModel.toggleRegionalStyle(style) },
                            label = { Text(style) }
                        )
                    }
                }
            }
        }
        item {
            Text("Music Era", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EraStyle.entries.forEach { era ->
                    FilterChip(
                        selected = era == state.selectedEra,
                        onClick = { viewModel.updateEra(era) },
                        label = { Text(era.label) }
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Open-Source Search Platforms", fontWeight = FontWeight.SemiBold)
                    Text("${state.enabledPlatformIds.size} / ${SearchPlatformId.entries.size} active", color = LowkeyMuted, fontSize = 12.sp)
                }
                if (state.enabledPlatformIds.size < SearchPlatformId.entries.size) {
                    TextButton(onClick = { viewModel.enableAllPlatforms() }) {
                        Text("Enable all", color = LowkeyLime)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchPlatformId.entries.forEach { platform ->
                    val enabled = platform.id in state.enabledPlatformIds
                    Surface(shape = RoundedCornerShape(12.dp), color = LowkeyCard) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(platform.label, fontWeight = FontWeight.SemiBold)
                                Text(platform.description, color = LowkeyMuted, fontSize = 11.sp)
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { viewModel.togglePlatformEnabled(platform.id) }
                            )
                        }
                    }
                }
            }
        }
        item {
            Text("Notification Media Player", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Button(onClick = onRequestNotificationPermission) {
                Text("Enable Background Notification Controls")
            }
        }
        item {
            Surface(shape = RoundedCornerShape(16.dp), color = LowkeyCard) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PC Server (server.py · Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val modeLabel = when {
                                !state.usePcServer -> "Standalone On-Phone Mode active (no PC needed)"
                                state.pcServerConnected == true -> "Connected to PC server.py"
                                state.pcServerConnected == false -> "PC unreachable — YouTube auto-falls back to phone"
                                else -> "Ready to connect to PC server.py"
                            }
                            Text(
                                text = modeLabel,
                                color = when {
                                    state.pcServerConnected == true -> LowkeyLime
                                    state.pcServerConnected == false -> Color(0xFFFFB74D)
                                    else -> LowkeyMuted
                                },
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = state.usePcServer,
                            onCheckedChange = { viewModel.toggleUsePcServer(it) }
                        )
                    }
                    Text(
                        text = "Your phone searches YouTube and open-source providers independently by default. Turn this ON only if you want to fetch extra mixes from a PC running pc-server/run_pc_server.py (your phone profile & mixes stay separate and will never be overwritten).",
                        color = LowkeyMuted,
                        fontSize = 11.sp
                    )
                    if (state.usePcServer) {
                        OutlinedTextField(
                            value = serverText,
                            onValueChange = { serverText = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("PC Server URL (e.g. http://192.168.1.10:8000)") },
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.updateServerUrl(serverText) },
                                colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = Color.Black)
                            ) {
                                Text("Save & Connect", fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = { viewModel.fetchPcServerMixes(announce = true) }) {
                                Text("Fetch PC Mixes", color = LowkeyIce)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRowItem(
    track: TrackItem,
    isActive: Boolean,
    isOfflineSaved: Boolean,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) Color(0xFF253226) else LowkeyCard,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF242B38)),
                contentAlignment = Alignment.Center
            ) {
                if (!track.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LowkeyLime)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) LowkeyLime else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} · ${track.provider}",
                    color = if (track.isPreviewOnly) Color(0xFFF6C478) else LowkeyMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onQueue) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Add to queue")
            }
            if (!track.isLive) {
                IconButton(onClick = onDownload, enabled = !isOfflineSaved) {
                    Icon(
                        imageVector = if (isOfflineSaved) Icons.Filled.DownloadDone else Icons.Filled.Download,
                        contentDescription = "Save offline",
                        tint = if (isOfflineSaved) LowkeyLime else LowkeyMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: TrackItem,
    isPlaying: Boolean,
    progressFraction: Float,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
            .background(Color(0xFF1A202B))
    ) {
        LinearProgressIndicator(
            progress = { progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = LowkeyLime,
            trackColor = Color(0xFF2B3444)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LowkeyCard),
                contentAlignment = Alignment.Center
            ) {
                if (!track.artworkUrl.isNullOrBlank()) {
                    AsyncImage(model = track.artworkUrl, contentDescription = track.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LowkeyLime)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = LowkeyMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onPrev) { Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous") }
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(LowkeyLime)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.Black
                )
            }
            IconButton(onClick = onNext) { Icon(Icons.Filled.SkipNext, contentDescription = "Next") }
        }
    }
}

@Composable
private fun FullPlayerSheetContent(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onDismiss: () -> Unit
) {
    val current = state.currentTrack
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(state.activePlaylistName.ifBlank { "Now Playing" }, color = LowkeyLime, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse")
            }
        }
        if (current != null) {
            Text(current.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(current.artist, color = LowkeyMuted, fontSize = 14.sp)

            val dur = state.durationMs.coerceAtLeast(1L)
            Slider(
                value = (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { fraction -> viewModel.seekTo((fraction * dur).toLong()) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = if (state.shuffleEnabled) "Shuffle On" else "Shuffle Off",
                        tint = if (state.shuffleEnabled) LowkeyLime else LowkeyMuted
                    )
                }
                IconButton(onClick = { viewModel.skipPrevious() }) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.width(14.dp))
                IconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(LowkeyLime)
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = Color.Black,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                IconButton(onClick = { viewModel.skipNext() }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                }
                IconButton(onClick = { viewModel.toggleRepeat() }) {
                    Icon(
                        imageVector = Icons.Filled.Repeat,
                        contentDescription = if (state.repeatEnabled) "Repeat On" else "Repeat Off",
                        tint = if (state.repeatEnabled) LowkeyLime else LowkeyMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.toggleMute() }) {
                    Icon(
                        imageVector = if (state.volume <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Mute volume"
                    )
                }
                Slider(
                    value = state.volume,
                    onValueChange = { viewModel.setVolume(it) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text("Up Next (${state.queue.size})", fontWeight = FontWeight.Bold)
        LazyColumn(modifier = Modifier.height(210.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.queue) { idx, item ->
                val saved = state.offlineTracks.any { it.id == item.id }
                TrackRowItem(
                    track = item,
                    isActive = idx == state.currentQueueIndex,
                    isOfflineSaved = saved,
                    onPlay = { viewModel.playQueue(state.queue, idx, state.activePlaylistName, state.activePlaylistName) },
                    onQueue = {},
                    onDownload = { viewModel.downloadOffline(item) }
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeForegroundPlayerScreen(
    video: YouTubeItem,
    onEnterPiP: () -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LowkeySurface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(video.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onEnterPiP) {
                Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "Picture in Picture")
            }
            TextButton(onClick = onClose) { Text("Close") }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.domStorageEnabled = true
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    val embedHtml = """
                        <!doctype html>
                        <html><body style="margin:0;background:#000;">
                        <iframe width="100%" height="100%" style="position:fixed;inset:0;border:0;"
                            src="https://www.youtube.com/embed/${video.videoId}?autoplay=1&playsinline=1"
                            allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
                        </body></html>
                    """.trimIndent()
                    loadDataWithBaseURL("https://www.youtube.com", embedHtml, "text/html", "utf-8", null)
                }
            }
        )
    }
}
