package com.lowkey.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lowkey.music.model.PlaylistCustomization
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.PlaylistSourceMode
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.ui.LowkeyUiState
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.theme.LowkeyBg
import com.lowkey.music.ui.theme.LowkeyCard
import com.lowkey.music.ui.theme.LowkeyGlowTop
import com.lowkey.music.ui.theme.LowkeyLime
import com.lowkey.music.ui.theme.LowkeyLine
import com.lowkey.music.ui.theme.LowkeyMuted
import com.lowkey.music.ui.theme.LowkeyOnAccent
import com.lowkey.music.ui.theme.LowkeySurface
import com.lowkey.music.ui.theme.LowkeyText

@Composable
fun PlaylistDetailOverlay(
    mix: PlaylistMix,
    customization: PlaylistCustomization?,
    tracks: List<UnifiedSearchEntry>,
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAddSongsDialog by remember { mutableStateOf(false) }
    val sourceMode = customization?.sourceMode ?: PlaylistSourceMode.YOUTUBE_MUSIC
    val collageUrls = state.collageFor(mix)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = LowkeyBg
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(LowkeyGlowTop, LowkeySurface.copy(alpha = 0.7f), LowkeyBg, LowkeyBg)
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top navigation row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = LowkeyText
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LowkeyCard.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, LowkeyLine)
                    ) {
                        Text(
                            text = sourceMode.label.uppercase(),
                            color = LowkeyLime,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Row {
                        IconButton(onClick = { showAddSongsDialog = true }) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Add songs",
                                tint = LowkeyText
                            )
                        }
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "Playlist settings",
                                tint = LowkeyLime
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Spotify / JioSaavn / YouTube Music Hero Header
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(186.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(1.dp, LowkeyLine, RoundedCornerShape(18.dp))
                            ) {
                                PlaylistCollageArt(
                                    collageUrls = collageUrls,
                                    mix = mix,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.clickable { showSettingsDialog = true }
                            ) {
                                Text(
                                    text = mix.name,
                                    color = LowkeyText,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit playlist",
                                    tint = LowkeyMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Text(
                                text = buildString {
                                    if (mix.subtitle.isNotBlank()) {
                                        append(mix.subtitle)
                                        append(" · ")
                                    }
                                    append("${tracks.size} ${if (tracks.size == 1) "song" else "songs"}")
                                    append(" · ${sourceMode.label}")
                                },
                                color = LowkeyMuted,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            // Primary action bar right below the title (Play / Shuffle / Add to Queue / Add / Settings)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { viewModel.playPlaylistFromDetail(startIndex = 0, shuffle = false) },
                                    enabled = tracks.isNotEmpty(),
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LowkeyLime,
                                        contentColor = LowkeyOnAccent
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.playPlaylistFromDetail(startIndex = 0, shuffle = true) },
                                    enabled = tracks.isNotEmpty(),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, LowkeyLine),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle play", tint = LowkeyText, modifier = Modifier.size(16.dp))
                                }
                                OutlinedButton(
                                    onClick = { viewModel.addPlaylistToQueue() },
                                    enabled = tracks.isNotEmpty(),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, LowkeyLine),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = LowkeyText, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Queue", color = LowkeyText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { showAddSongsDialog = true }) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Songs", color = LowkeyLime, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                TextButton(onClick = { viewModel.refreshActivePlaylistFromSource() }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = LowkeyMuted, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refresh", color = LowkeyMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (state.loadingPlaylist) {
                        item {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp)),
                                color = LowkeyLime,
                                trackColor = LowkeyCard
                            )
                        }
                    }

                    if (!state.loadingPlaylist && tracks.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = LowkeySurface,
                                border = BorderStroke(1.dp, LowkeyLine),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "No songs in this playlist yet.",
                                        color = LowkeyText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Search YouTube Music to add individual songs, or tap Refresh.",
                                        color = LowkeyMuted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { showAddSongsDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = LowkeyLime,
                                            contentColor = LowkeyOnAccent
                                        )
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add songs", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        tracks,
                        key = { idx, entry -> "pldetail:$idx:${entry.keyId}" }
                    ) { idx, entry ->
                        val isActive = when (entry) {
                            is UnifiedSearchEntry.Video -> state.activeYouTubeVideo?.videoId == entry.video.videoId
                            is UnifiedSearchEntry.Audio -> state.currentTrack?.id == entry.track.id && state.activeYouTubeVideo == null
                        }
                        PlaylistEditableTrackRow(
                            entry = entry,
                            index = idx,
                            total = tracks.size,
                            isActive = isActive,
                            onPlay = { viewModel.playPlaylistFromDetail(startIndex = idx, shuffle = false) },
                            onQueue = { viewModel.addUnifiedToQueue(entry) },
                            onMoveUp = { viewModel.moveEntryInActivePlaylist(idx, idx - 1) },
                            onMoveDown = { viewModel.moveEntryInActivePlaylist(idx, idx + 1) },
                            onRemove = { viewModel.removeEntryFromActivePlaylist(idx) }
                        )
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        PlaylistSettingsDialog(
            mix = mix,
            customization = customization,
            onDismiss = { showSettingsDialog = false },
            onSave = { name, subtitle, mood, query, nextSource ->
                viewModel.saveActivePlaylistSettings(name, subtitle, mood, query, nextSource)
                showSettingsDialog = false
            },
            onReset = {
                viewModel.resetActivePlaylistEdits()
                showSettingsDialog = false
            }
        )
    }

    if (showAddSongsDialog) {
        AddSongsToPlaylistDialog(
            existingIds = tracks.map { it.keyId }.toSet(),
            query = state.playlistAddSearchQuery,
            results = state.playlistAddSearchResults,
            searching = state.playlistAddSearching,
            onQueryChange = { viewModel.updatePlaylistAddQuery(it) },
            onSearch = { viewModel.searchSongsForPlaylist(it) },
            onAdd = { viewModel.addEntryToActivePlaylist(it) },
            onDismiss = {
                viewModel.clearPlaylistAddSearch()
                showAddSongsDialog = false
            }
        )
    }
}

@Composable
private fun PlaylistEditableTrackRow(
    entry: UnifiedSearchEntry,
    index: Int,
    total: Int,
    isActive: Boolean,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val title = when (entry) {
        is UnifiedSearchEntry.Video -> entry.video.title
        is UnifiedSearchEntry.Audio -> entry.track.title
    }
    val artist = when (entry) {
        is UnifiedSearchEntry.Video -> entry.video.channelTitle
        is UnifiedSearchEntry.Audio -> entry.track.artist
    }
    val duration = when (entry) {
        is UnifiedSearchEntry.Video -> entry.video.duration
        is UnifiedSearchEntry.Audio -> entry.track.durationText
    }
    val artwork = when (entry) {
        is UnifiedSearchEntry.Video -> entry.video.thumbnailUrl
        is UnifiedSearchEntry.Audio -> entry.track.artworkUrl
    }
    val badge = when (entry) {
        is UnifiedSearchEntry.Video -> "YouTube Music"
        is UnifiedSearchEntry.Audio -> entry.track.provider
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) LowkeyLime.copy(alpha = 0.12f) else LowkeySurface,
        border = BorderStroke(1.dp, if (isActive) LowkeyLime.copy(alpha = 0.55f) else LowkeyLine),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = (index + 1).toString().padStart(2, '0'),
                color = if (isActive) LowkeyLime else LowkeyMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(20.dp)
            )
            if (!artwork.isNullOrBlank()) {
                AsyncImage(
                    model = artwork,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, LowkeyLine, RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(LowkeyCard),
                    contentAlignment = Alignment.Center
                ) {
                    Text("♫", color = LowkeyLime, fontSize = 16.sp)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = if (isActive) LowkeyLime else LowkeyText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$artist · $duration",
                    color = LowkeyMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = badge,
                    color = LowkeyLime.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            IconButton(onClick = onQueue, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "Add to queue", tint = LowkeyText, modifier = Modifier.size(16.dp))
            }
            Column {
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = "Move up",
                        tint = if (index > 0) LowkeyMuted else LowkeyLine,
                        modifier = Modifier.size(13.dp)
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < total - 1,
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        Icons.Filled.ArrowDownward,
                        contentDescription = "Move down",
                        tint = if (index < total - 1) LowkeyMuted else LowkeyLine,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Remove song", tint = LowkeyMuted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaylistSettingsDialog(
    mix: PlaylistMix,
    customization: PlaylistCustomization?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, PlaylistSourceMode) -> Unit,
    onReset: () -> Unit
) {
    val moods = listOf("YouTube Music", "Bollywood", "Lo-Fi", "Romantic", "2000s", "90s", "Acoustic", "Party", "Late Night")
    var name by remember(mix.id, mix.name) { mutableStateOf(mix.name) }
    var subtitle by remember(mix.id, mix.subtitle) { mutableStateOf(mix.subtitle) }
    var mood by remember(mix.id, mix.badge) { mutableStateOf(customization?.customMood?.ifBlank { mix.badge } ?: mix.badge) }
    var query by remember(mix.id, mix.query) { mutableStateOf(mix.query) }
    var sourceMode by remember(mix.id, customization?.sourceMode) {
        mutableStateOf(customization?.sourceMode ?: PlaylistSourceMode.YOUTUBE_MUSIC)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LowkeySurface,
        titleContentColor = LowkeyText,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(20.dp))
                Text("Playlist Settings", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 42) name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { if (it.length <= 64) subtitle = it },
                    label = { Text("Description / subtitle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { if (it.length <= 120) query = it },
                    label = { Text("Auto-mix search seed") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("SOURCE ENGINE", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlaylistSourceMode.entries.forEach { mode ->
                        val selected = sourceMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) LowkeyLime.copy(alpha = 0.14f) else LowkeyCard,
                            border = BorderStroke(1.dp, if (selected) LowkeyLime else LowkeyLine),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { sourceMode = mode }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) LowkeyLime else LowkeyText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(mode.description, color = LowkeyMuted, fontSize = 11.sp)
                                }
                                if (selected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                Text("MOOD & STYLE TAG", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    moods.forEach { tag ->
                        FilterChip(
                            selected = mood.equals(tag, ignoreCase = true),
                            onClick = { mood = tag },
                            label = { Text(tag, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LowkeyLime.copy(alpha = 0.16f),
                                selectedLabelColor = LowkeyLime
                            )
                        )
                    }
                }
                if (customization != null) {
                    HorizontalDivider(color = LowkeyLine)
                    TextButton(onClick = onReset, contentPadding = PaddingValues(0.dp)) {
                        Text("Reset edits to default", color = LowkeyMuted, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, subtitle, mood, query, sourceMode) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LowkeyLime,
                    contentColor = LowkeyOnAccent
                )
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LowkeyMuted)
            }
        }
    )
}

@Composable
private fun AddSongsToPlaylistDialog(
    existingIds: Set<String>,
    query: String,
    results: List<UnifiedSearchEntry>,
    searching: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onAdd: (UnifiedSearchEntry) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LowkeySurface,
        titleContentColor = LowkeyText,
        title = { Text("Add Songs · YouTube Music", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search songs on YouTube Music…", fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                    trailingIcon = {
                        IconButton(onClick = { onSearch(query) }) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", tint = LowkeyLime)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (searching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = LowkeyLime)
                }
                if (!searching && results.isEmpty()) {
                    Text(
                        text = if (query.length >= 2) "Tap search to find YouTube Music songs." else "Search any song or artist to add it to this playlist.",
                        color = LowkeyMuted,
                        fontSize = 12.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(results, key = { idx, item -> "addsong:$idx:${item.keyId}" }) { _, entry ->
                            val alreadyAdded = entry.keyId in existingIds
                            val title = when (entry) {
                                is UnifiedSearchEntry.Video -> entry.video.title
                                is UnifiedSearchEntry.Audio -> entry.track.title
                            }
                            val artist = when (entry) {
                                is UnifiedSearchEntry.Video -> entry.video.channelTitle
                                is UnifiedSearchEntry.Audio -> entry.track.artist
                            }
                            val dur = when (entry) {
                                is UnifiedSearchEntry.Video -> entry.video.duration
                                is UnifiedSearchEntry.Audio -> entry.track.durationText
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LowkeyCard,
                                border = BorderStroke(1.dp, LowkeyLine),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(title, color = LowkeyText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$artist · $dur", color = LowkeyMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        onClick = { if (!alreadyAdded) onAdd(entry) },
                                        enabled = !alreadyAdded,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (alreadyAdded) Icons.Filled.Check else Icons.Filled.Add,
                                            contentDescription = if (alreadyAdded) "Added" else "Add to playlist",
                                            tint = if (alreadyAdded) LowkeyLime else LowkeyText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}
