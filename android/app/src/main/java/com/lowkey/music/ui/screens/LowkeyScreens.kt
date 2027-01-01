package com.lowkey.music.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.lowkey.music.data.GitHubUpdateChecker
import com.lowkey.music.data.SponsorBlockRepository
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.SharedFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.roundToInt
import coil.compose.AsyncImage
import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.adblock.ShieldConfig
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.GreetingMode
import com.lowkey.music.model.LowkeyRepeatMode
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.SearchFilterCatalog
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.data.AppStorageCleaner
import com.lowkey.music.playback.AudioSoundProfile
import com.lowkey.music.playback.LowkeyAudioEffects
import com.lowkey.music.ui.LowkeyUiState
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.MainTab
import com.lowkey.music.ui.theme.LowkeyBg
import com.lowkey.music.ui.theme.LowkeyCard
import com.lowkey.music.ui.theme.LowkeyGlowTop
import com.lowkey.music.ui.theme.LowkeyIce
import com.lowkey.music.ui.theme.LowkeyIsLight
import com.lowkey.music.ui.theme.LowkeyLime
import com.lowkey.music.ui.theme.LowkeyLine
import com.lowkey.music.ui.theme.LowkeyMuted
import com.lowkey.music.ui.theme.LowkeyOnAccent
import com.lowkey.music.ui.theme.LowkeySurface
import com.lowkey.music.ui.theme.LowkeyText
import com.lowkey.music.ui.theme.lowkeyThemeOptions
import com.lowkey.music.voice.VoiceSearchPhase
import com.lowkey.music.voice.VoiceSearchState

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun isTrustedYouTubeBridgeUrl(urlString: String?): Boolean {
    if (urlString.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(urlString.trim()) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (!uri.userInfo.isNullOrBlank()) return false
    val host = uri.host?.lowercase(Locale.US).orEmpty()
    return host == "youtube.com" ||
        host == "www.youtube.com" ||
        host == "m.youtube.com" ||
        host == "youtube-nocookie.com" ||
        host == "www.youtube-nocookie.com"
}

private fun isHttpOrHttpsUrl(urlString: String?): Boolean {
    if (urlString.isNullOrBlank()) return false
    val scheme = runCatching { Uri.parse(urlString.trim()).scheme?.lowercase(Locale.US) }.getOrNull()
    return scheme == "http" || scheme == "https"
}

@Composable
fun LowkeyAppScreen(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onRequestNotificationPermission: () -> Unit,
    onPickLocalAudio: () -> Unit = {},
    onPickLocalFolder: () -> Unit = {},
    onExportPlaylists: () -> Unit = {},
    onImportPlaylists: () -> Unit = {},
    voiceSearchState: VoiceSearchState = VoiceSearchState(),
    onStartVoiceSearch: () -> Unit = {},
    onCancelVoiceSearch: () -> Unit = {}
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var miniCoverRect by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(state.activeTab) {
        if (state.activeTab != MainTab.SEARCH && voiceSearchState.phase != VoiceSearchPhase.IDLE) {
            onCancelVoiceSearch()
        }
    }

    BackHandler(enabled = state.unifiedIsPlaying) {
        context.findActivity()?.moveTaskToBack(true)
    }

    BackHandler(enabled = state.activeDetailMix != null) {
        viewModel.closePlaylistDetail()
    }

    BackHandler(enabled = state.isPlayerExpanded) {
        viewModel.setPlayerExpanded(false)
    }

    BackHandler(enabled = state.showAppTutorial) {
        if (state.tutorialStepIndex > 0) {
            viewModel.prevTutorialStep()
        } else {
            viewModel.skipAppTutorial()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.zIndex(0f),
            containerColor = LowkeyBg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                val activeThemeLabel = lowkeyThemeOptions.firstOrNull { it.id == state.appearanceThemeId }?.label ?: "Forest Lime"
                val hasUpdateAvailable = state.githubUpdateInfo?.updateAvailable == true
                LowkeyTopBar(
                    activeTab = state.activeTab,
                    isLightTheme = LowkeyIsLight,
                    activeThemeLabel = activeThemeLabel,
                    hasUpdateAvailable = hasUpdateAvailable,
                    onBrandClick = { viewModel.selectTab(MainTab.HOME) },
                    onSearchClick = { viewModel.selectTab(MainTab.SEARCH) },
                    onToggleTheme = { viewModel.toggleLightDarkTheme() },
                    onSettingsClick = { viewModel.selectTab(MainTab.SETTINGS) }
                )
            },
            bottomBar = {
                Column(modifier = Modifier.background(LowkeySurface)) {
                    if (state.hasActivePlayer) {
                        WebMiniPlayerBar(
                            title = state.unifiedTitle,
                            artist = state.unifiedArtist,
                            artworkUrl = state.unifiedArtworkUrl,
                            isYouTubeActive = state.isYouTubeActive,
                            isYouTubeVideoVisible = state.isYouTubeActive && state.youtubeVideoEnabled,
                            isPlaying = state.unifiedIsPlaying,
                            progressState = viewModel.progressState,
                            onCoverPositioned = { bounds -> if (miniCoverRect != bounds) miniCoverRect = bounds },
                            onOpenPlayer = { viewModel.setPlayerExpanded(true) },
                            onPlayPause = { viewModel.togglePlayPause() },
                            onNext = { viewModel.skipNext() },
                            onPrev = { viewModel.skipPrevious() }
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
                    NavigationBar(containerColor = LowkeySurface, tonalElevation = 0.dp) {
                        MainTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                MainTab.HOME -> Icons.Filled.Home
                                MainTab.SEARCH -> Icons.Filled.Search
                                MainTab.LIBRARY -> Icons.Filled.LibraryMusic
                                MainTab.LOCAL -> Icons.Filled.MusicNote
                                MainTab.SETTINGS -> Icons.Filled.Settings
                            }
                            val selected = state.activeTab == tab
                            val showUpdateDot = tab == MainTab.SETTINGS && state.githubUpdateInfo?.updateAvailable == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Box {
                                        Icon(icon, contentDescription = tab.label, modifier = Modifier.size(20.dp))
                                        if (showUpdateDot) {
                                            Surface(
                                                shape = CircleShape,
                                                color = LowkeyLime,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(7.dp)
                                            ) {}
                                        }
                                    }
                                },
                                label = { Text(tab.label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = LowkeyLime,
                                    selectedTextColor = LowkeyLime,
                                    unselectedIconColor = LowkeyMuted,
                                    unselectedTextColor = LowkeyMuted,
                                    indicatorColor = LowkeyLime.copy(alpha = 0.14f)
                                )
                            )
                        }
                    }
                }
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(LowkeyGlowTop, LowkeyBg, LowkeyBg)
                        )
                    )
                    .padding(paddingValues)
            ) {
                val tabStateHolder = rememberSaveableStateHolder()
                tabStateHolder.SaveableStateProvider(state.activeTab) {
                    when (state.activeTab) {
                        MainTab.HOME -> HomeTab(state, viewModel)
                        MainTab.SEARCH -> SearchTab(
                            state = state,
                            viewModel = viewModel,
                            voiceSearchState = voiceSearchState,
                            onStartVoiceSearch = onStartVoiceSearch,
                            onCancelVoiceSearch = onCancelVoiceSearch
                        )
                        MainTab.LIBRARY -> LibraryTab(state, viewModel)
                        MainTab.LOCAL -> LocalTab(state, viewModel, onPickLocalAudio, onPickLocalFolder)
                        MainTab.SETTINGS -> SettingsTab(
                            state = state,
                            viewModel = viewModel,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onExportPlaylists = onExportPlaylists,
                            onImportPlaylists = onImportPlaylists
                        )
                    }
                }
            }
        }

        val activeYouTube = state.activeYouTubeVideo
        var activatedYouTubeVideoId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(activeYouTube?.videoId, state.youtubeIsPlaying) {
            if (activeYouTube != null && state.youtubeIsPlaying) {
                activatedYouTubeVideoId = activeYouTube.videoId
            } else if (activeYouTube == null) {
                activatedYouTubeVideoId = null
            }
        }
        if (activeYouTube != null && (state.youtubeIsPlaying || activatedYouTubeVideoId == activeYouTube.videoId)) {
            val savedSec = remember(activeYouTube.videoId) {
                (viewModel.progressState.value.youtubePositionMs / 1000L).toInt().coerceAtLeast(0)
            }
            UnifiedYouTubeWebViewStage(
                video = activeYouTube,
                nextPreloadVideo = state.nextPreloadYouTubeVideo,
                shouldPreCueShadow = state.shouldPreCueShadow,
                shieldConfig = state.shieldConfig,
                initialVolume = LowkeyAudioEffects.mapVolumeToGain(state.volume, state.audioAntiDistortion),
                autoPlay = state.youtubeIsPlaying,
                startSeconds = savedSec,
                isVideoEnabled = state.youtubeVideoEnabled,
                dataSaverMode = state.audioDataSaver,
                isExpanded = state.isPlayerExpanded,
                dockedBounds = miniCoverRect,
                jsCommands = viewModel.youtubeJsCommands,
                onRequestBlocked = { viewModel.recordShieldBlocked() },
                onProgress = { posMs, durMs, playing -> viewModel.onYouTubeProgress(posMs, durMs, playing) },
                onEnded = { viewModel.onYouTubeEnded() },
                onEmbedRestricted = { viewModel.onYouTubeEmbedRestricted() },
                modifier = Modifier.zIndex(if (state.youtubeVideoEnabled && state.isPlayerExpanded) 2f else if (state.youtubeVideoEnabled) 1f else 0f)
            )
        }

        AnimatedVisibility(
            visible = state.activeDetailMix != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 16 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 16 },
            modifier = Modifier.zIndex(2.5f)
        ) {
            state.activeDetailMix?.let { rawMix ->
                val displayMix = state.effectiveMix(rawMix)
                PlaylistDetailOverlay(
                    mix = displayMix,
                    customization = state.customizationFor(rawMix),
                    tracks = state.activePlaylistTracks,
                    state = state,
                    viewModel = viewModel,
                    onClose = { viewModel.closePlaylistDetail() }
                )
            }
        }

        AnimatedVisibility(
            visible = state.isPlayerExpanded && state.hasActivePlayer,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 14 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 14 },
            modifier = Modifier.zIndex(3f)
        ) {
            WebExpandedPlayerOverlay(
                state = state,
                viewModel = viewModel,
                onDismiss = { viewModel.setPlayerExpanded(false) }
            )
        }

        state.activeBrowserVideo?.let { restrictedVideo ->
            LowkeyShieldBrowserOverlay(
                video = restrictedVideo,
                shieldConfig = state.shieldConfig,
                blockedCount = state.blockedTrackerCount,
                jsCommands = viewModel.browserJsCommands,
                onToggleShield = { viewModel.toggleKnownTrackerBlocking() },
                onRequestBlocked = { viewModel.recordShieldBlocked() },
                onBrowserState = { title, playing -> viewModel.updateBrowserVideoState(title, playing) },
                onClose = { viewModel.closeShieldBrowser() },
                modifier = Modifier.zIndex(4f)
            )
        }

        AnimatedVisibility(
            visible = state.showAppTutorial,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.zIndex(5f)
        ) {
            LowkeyTutorialOverlay(
                stepIndex = state.tutorialStepIndex,
                onSelectStep = { viewModel.selectTutorialStep(it) },
                onNext = { viewModel.nextTutorialStep() },
                onBack = { viewModel.prevTutorialStep() },
                onSkip = { viewModel.skipAppTutorial() }
            )
        }
    }

    if (!state.showAppTutorial && state.showSecurityUpgradeNotice) {
        SecurityUpgradeNoticeDialog(
            securityPatchMessage = GitHubUpdateChecker.securityPatchNoticeMessage(state.githubUpdateInfo),
            onExportPlaylists = onExportPlaylists,
            onOpenReleases = { viewModel.openGitHubReleasesPage() },
            onDismiss = { viewModel.dismissSecurityUpgradeNotice() }
        )
    }

    if (!state.showAppTutorial && !state.showSecurityUpgradeNotice && state.showProfileDialog) {
        var dialogName by remember(state.profileName, state.showProfileDialog) { mutableStateOf(state.profileName) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissProfilePrompt() },
            containerColor = LowkeySurface,
            titleContentColor = LowkeyText,
            textContentColor = LowkeyMuted,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LowkeyBrandMark()
                    Text("Welcome to Lowkey", fontWeight = FontWeight.Bold)
                }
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
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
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

    val pendingUpdate = state.githubUpdateInfo
    if (
        !state.showAppTutorial &&
        !state.showSecurityUpgradeNotice &&
        !state.showProfileDialog &&
        state.showUpdateReminderDialog &&
        pendingUpdate?.updateAvailable == true
    ) {
        val latestLabel = pendingUpdate.latestReleaseTag
            ?: pendingUpdate.mainVersionName?.let { "v$it" }
            ?: pendingUpdate.mainCommitSha?.let { "main ($it)" }
            ?: "New version"
        val apkAsset = pendingUpdate.apkAsset
        val hasCachedApk = !state.downloadedUpdateApkPath.isNullOrBlank()
        AlertDialog(
            onDismissRequest = {
                if (state.updateDownloadProgress == null) viewModel.dismissUpdateReminder()
            },
            containerColor = LowkeySurface,
            titleContentColor = LowkeyText,
            textContentColor = LowkeyMuted,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = LowkeyLime.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, LowkeyLime),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = LowkeyLime,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text("Update Available", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            "GitHub · v${state.appVersionName} -> $latestLabel",
                            color = LowkeyLime,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = pendingUpdate.latestReleaseNotes?.takeIf { it.isNotBlank() }
                            ?: pendingUpdate.mainCommitMessage?.takeIf { it.isNotBlank() }
                            ?: "A newer Lowkey build is live on GitHub.",
                        color = LowkeyText,
                        fontSize = 13.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (apkAsset != null) {
                        val sizeMb = apkAsset.sizeBytes / (1024f * 1024f)
                        Text(
                            text = String.format(Locale.US, "Package: %s (%.1f MB)", apkAsset.name, sizeMb),
                            color = LowkeyMuted,
                            fontSize = 11.sp
                        )
                    } else if (!pendingUpdate.mainWebVersion.isNullOrBlank()) {
                        Text(
                            text = "Latest GitHub commit includes updates (${pendingUpdate.mainWebVersion}).",
                            color = LowkeyMuted,
                            fontSize = 11.sp
                        )
                    }
                    state.updateDownloadProgress?.let { progress ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = LowkeyLime,
                                trackColor = LowkeyCard
                            )
                            Text(
                                text = "Downloading APK… ${(progress * 100f).toInt().coerceIn(0, 100)}%",
                                color = LowkeyLime,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (!state.githubUpdateError.isNullOrBlank()) {
                        Text(
                            text = state.githubUpdateError,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp
                        )
                    }
                    if (state.needsInstallPermission) {
                        Text(
                            text = "Allow “Install unknown apps” for Lowkey so the update can install.",
                            color = LowkeyLime,
                            fontSize = 11.sp
                        )
                    }
                }
            },
            confirmButton = {
                if (apkAsset != null) {
                    Button(
                        onClick = {
                            if (hasCachedApk && state.needsInstallPermission) {
                                viewModel.openUnknownSourcesSettings()
                            } else if (hasCachedApk) {
                                viewModel.installPendingDownloadedApk()
                            } else {
                                viewModel.downloadAndInstallGitHubUpdate()
                            }
                        },
                        enabled = state.updateDownloadProgress == null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LowkeyLime,
                            contentColor = LowkeyOnAccent
                        )
                    ) {
                        val actionLabel = when {
                            state.updateDownloadProgress != null -> "Downloading…"
                            hasCachedApk && state.needsInstallPermission -> "Allow & Install"
                            hasCachedApk -> "Install Now"
                            else -> "Update Now"
                        }
                        Text(actionLabel, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = {
                            viewModel.dismissUpdateReminder()
                            viewModel.openGitHubReleasesPage()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LowkeyLime,
                            contentColor = LowkeyOnAccent
                        )
                    ) {
                        Text("View Releases", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissUpdateReminder() },
                    enabled = state.updateDownloadProgress == null
                ) {
                    Text("Later", color = LowkeyMuted)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecurityUpgradeNoticeDialog(
    securityPatchMessage: String?,
    onExportPlaylists: () -> Unit,
    onOpenReleases: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LowkeySurface,
        titleContentColor = LowkeyText,
        textContentColor = LowkeyMuted,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = LowkeyLime.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, LowkeyLime),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = LowkeyLime,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = "Important Security Upgrade Coming",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Lowkey is open source, so the next major update (v1.5.0) switches to a private release signing key to protect updates.",
                    color = LowkeyMuted,
                    fontSize = 13.sp
                )
                if (!securityPatchMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LowkeyLime.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LowkeyLime),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = LowkeyLime,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = securityPatchMessage,
                                color = LowkeyText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "When v1.5.0 releases, Android will require a one-time reinstall:\nExport playlists (JSON) → Uninstall old Lowkey → Install v1.5.0 from GitHub Releases → Import playlists.",
                        color = LowkeyText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportPlaylists,
                        border = BorderStroke(1.dp, LowkeyLime.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Export playlists",
                            color = LowkeyLime,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = onOpenReleases,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "GitHub Releases",
                            color = LowkeyIce,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LowkeyLime,
                    contentColor = LowkeyOnAccent
                )
            ) {
                Text("Got it", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun HomeTab(state: LowkeyUiState, viewModel: LowkeyViewModel) {
    val leadMix = state.regionalMoodMixes.firstOrNull()
    val greeting = state.greetingSlot
    val profileInitial = state.displayProfileName.firstOrNull()?.uppercaseChar()?.toString() ?: "J"
    val accentColor = when {
        greeting.isNightVibes && LowkeyIsLight -> Color(0xFF4338CA)
        greeting.isNightVibes -> Color(0xFFA5B4FC)
        else -> LowkeyLime
    }
    val greetingIcon = when (greeting.mode) {
        GreetingMode.MORNING -> Icons.Filled.LightMode
        GreetingMode.AFTERNOON -> Icons.Filled.LightMode
        GreetingMode.EVENING -> Icons.Filled.AutoAwesome
        GreetingMode.NIGHT -> Icons.Filled.DarkMode
    }
    val shortClock = greeting.formattedDateTime.substringAfter("·", "").trim()
    val metaLine = listOfNotNull(
        shortClock.takeIf { it.isNotBlank() },
        state.selectedLocation.label,
        state.selectedEra.label
    ).joinToString(" · ")
    val greetingBgColors = when {
        greeting.isNightVibes && LowkeyIsLight -> listOf(Color(0xFFE7EAFA), LowkeyCard)
        greeting.isNightVibes -> listOf(Color(0xFF171D35), LowkeyCard)
        else -> listOf(LowkeySurface, LowkeyCard)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = LowkeyCard,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        greeting.isNightVibes && LowkeyIsLight -> Color(0x444338CA)
                        greeting.isNightVibes -> Color(0x55A5B4FC)
                        else -> LowkeyLine
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.openProfilePrompt() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.horizontalGradient(greetingBgColors))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = LowkeyLime,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = profileInitial,
                                color = LowkeyOnAccent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = greeting.eyebrow,
                            color = LowkeyMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${greeting.period}, ${state.displayProfileName}",
                            color = LowkeyText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = metaLine,
                            color = accentColor,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = LowkeySurface,
                        border = BorderStroke(1.dp, LowkeyLine),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = greetingIcon,
                                contentDescription = greeting.period,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Edit profile",
                        tint = LowkeyMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (leadMix != null) {
            item {
                val styleCopy = if (state.selectedStyles.isNotEmpty()) {
                    "${state.selectedLocation.label} (${state.selectedStyles.joinToString(", ")})"
                } else {
                    state.selectedLocation.label
                }
                FeaturedHeroCard(
                    mix = leadMix,
                    subtitle = styleCopy,
                    eraLabel = state.selectedEra.label,
                    collageUrls = state.collageFor(leadMix),
                    onPlayClick = { viewModel.openAndPlayMix(leadMix, autoPlay = true) }
                )
            }
        }

        if (state.recommendedMixes.isNotEmpty()) {
            item {
                WebSectionHeader(
                    eyebrow = "JUST FOR YOU · BASED ON YOUR REGION & TASTE",
                    title = "Recommended just for you",
                    accentGlyph = "✦",
                    actionText = "Refresh ↻",
                    onAction = { viewModel.refreshRecommendations() }
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.recommendedMixes, key = { "rec:${it.id}" }) { rawMix ->
                        val mix = state.effectiveMix(rawMix)
                        WebMixCard(
                            mix = mix,
                            collageUrls = state.collageFor(rawMix),
                            isDeleteReady = state.deleteReadyMixId == rawMix.id,
                            onClick = {
                                if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                                else viewModel.openPlaylistDetail(rawMix)
                            },
                            onLongPress = { viewModel.markPlaylistDeleteReady(rawMix.id) },
                            onDelete = { viewModel.deletePlaylistMix(rawMix) }
                        )
                    }
                }
            }
        }

        item {
            WebSectionHeader(
                eyebrow = "A PLACE TO START",
                title = "${state.selectedLocation.label} · ${state.selectedEra.label}",
                accentGlyph = "↗",
                actionText = "Browse library →",
                onAction = { viewModel.selectTab(MainTab.LIBRARY) }
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.regionalMoodMixes, key = { "reg:${it.id}" }) { rawMix ->
                    val mix = state.effectiveMix(rawMix)
                    WebMixCard(
                        mix = mix,
                        collageUrls = state.collageFor(rawMix),
                        isDeleteReady = state.deleteReadyMixId == rawMix.id,
                        onClick = {
                            if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                            else viewModel.openPlaylistDetail(rawMix)
                        },
                        onLongPress = { viewModel.markPlaylistDeleteReady(rawMix.id) },
                        onDelete = { viewModel.deletePlaylistMix(rawMix) }
                    )
                }
            }
        }

        if (state.usePcServer && state.pcServerMixes.isNotEmpty()) {
            item {
                WebSectionHeader(
                    eyebrow = "PC COMPANION",
                    title = "From Your PC (server.py)",
                    accentGlyph = "↗"
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.pcServerMixes, key = { "pc:${it.id}" }) { rawMix ->
                        val mix = state.effectiveMix(rawMix)
                        WebMixCard(
                            mix = mix,
                            collageUrls = state.collageFor(rawMix),
                            isDeleteReady = state.deleteReadyMixId == rawMix.id,
                            onClick = {
                                if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                                else viewModel.openPlaylistDetail(rawMix)
                            },
                            onLongPress = { viewModel.markPlaylistDeleteReady(rawMix.id) },
                            onDelete = { viewModel.deletePlaylistMix(rawMix) }
                        )
                    }
                }
            }
        }

        if (state.activePlaylistTracks.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "STREAMING PLAYLIST",
                                color = LowkeyMuted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            Text(
                                text = state.activePlaylistName,
                                color = LowkeyLime,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WebModePill(
                                label = if (state.shuffleEnabled) "Shuffle" else "Shuffle",
                                active = state.shuffleEnabled,
                                icon = Icons.Filled.Shuffle,
                                onClick = { viewModel.toggleShuffle() }
                            )
                            WebModePill(
                                label = when (state.repeatMode) {
                                    LowkeyRepeatMode.OFF -> "Repeat"
                                    LowkeyRepeatMode.ALL -> "Repeat · All"
                                    LowkeyRepeatMode.ONE -> "Repeat · 1"
                                },
                                active = state.repeatMode != LowkeyRepeatMode.OFF,
                                icon = if (state.repeatMode == LowkeyRepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                onClick = { viewModel.toggleRepeat() }
                            )
                        }
                    }
                }
            }
            itemsIndexed(state.activePlaylistTracks, key = { idx, entry -> "active:$idx:${entry.keyId}" }) { idx, entry ->
                when (entry) {
                    is UnifiedSearchEntry.Video -> {
                        val v = entry.video
                        val isActive = state.activeYouTubeVideo?.videoId == v.videoId ||
                            state.activeBrowserVideo?.videoId == v.videoId
                        UnifiedYouTubeRowItem(
                            video = v,
                            isActive = isActive,
                            onPlay = {
                                viewModel.playUnifiedQueue(
                                    entries = state.activePlaylistTracks,
                                    startIndex = idx,
                                    playlistId = state.activePlaylistName,
                                    playlistName = state.activePlaylistName
                                )
                            },
                            onQueue = { viewModel.addUnifiedToQueue(entry) }
                        )
                    }
                    is UnifiedSearchEntry.Audio -> {
                        val track = entry.track
                        val saved = state.offlineTracks.any { it.id == track.id }
                        WebTrackRowItem(
                            track = track,
                            isActive = state.currentTrack?.id == track.id && state.activeYouTubeVideo == null,
                            isOfflineSaved = saved,
                            isDownloading = state.isDownloadingId(track.id),
                            onPlay = {
                                viewModel.playUnifiedQueue(
                                    entries = state.activePlaylistTracks,
                                    startIndex = idx,
                                    playlistId = state.activePlaylistName,
                                    playlistName = state.activePlaylistName
                                )
                            },
                            onQueue = { viewModel.addUnifiedToQueue(entry) },
                            onDownload = { viewModel.downloadOffline(track) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchTab(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    voiceSearchState: VoiceSearchState = VoiceSearchState(),
    onStartVoiceSearch: () -> Unit = {},
    onCancelVoiceSearch: () -> Unit = {}
) {
    var query by remember(state.searchQuery) { mutableStateOf(state.searchQuery) }
    val isListening = voiceSearchState.phase == VoiceSearchPhase.LISTENING
    val isProcessingVoice = voiceSearchState.phase == VoiceSearchPhase.PROCESSING
    val isVoiceError = voiceSearchState.phase == VoiceSearchPhase.ERROR
    val isVoiceHighlighted = voiceSearchState.isActive || isVoiceError
    val displayQuery = when {
        voiceSearchState.isActive -> voiceSearchState.partialTranscript
        isVoiceError -> ""
        else -> query
    }
    val micPulseScale by animateFloatAsState(
        targetValue = if (isListening) 1f + (voiceSearchState.rmsLevel * 0.24f) else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "voice_mic_pulse"
    )
    val barLevel = if (isListening) voiceSearchState.rmsLevel.coerceIn(0.15f, 1f) else 0.15f
    val bar1 by animateFloatAsState(barLevel * 0.65f + 0.2f, tween(90), label = "search_bar1")
    val bar2 by animateFloatAsState(barLevel * 0.95f + 0.1f, tween(90), label = "search_bar2")
    val bar3 by animateFloatAsState(barLevel * 0.55f + 0.25f, tween(90), label = "search_bar3")
    val suggestedTags = remember(state.recentSearches) {
        (state.recentSearches + listOf("lofi", "arijit singh", "2000s bollywood", "acoustic", "late night"))
            .distinct()
            .take(8)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = displayQuery,
                onValueChange = { next ->
                    if (isVoiceError) {
                        onCancelVoiceSearch()
                        query = next
                    } else if (!voiceSearchState.isActive) {
                        query = next
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                placeholder = {
                    Text(
                        text = when (voiceSearchState.phase) {
                            VoiceSearchPhase.LISTENING -> "Listening…"
                            VoiceSearchPhase.PROCESSING -> "Finding your song…"
                            VoiceSearchPhase.ERROR -> voiceSearchState.errorMessage
                                ?.takeIf { it.isNotBlank() }
                                ?: "Didn't catch that · type or mic"
                            VoiceSearchPhase.IDLE -> "Search songs, artists, YouTube…"
                        },
                        color = if (isVoiceHighlighted) LowkeyLime else LowkeyMuted,
                        fontSize = 13.sp,
                        fontWeight = if (isVoiceHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    if (isListening) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.height(18.dp)
                        ) {
                            listOf(bar1, bar2, bar3).forEach { frac ->
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height((18f * frac.coerceIn(0.2f, 1f)).dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(LowkeyLime)
                                )
                            }
                        }
                    } else if (isProcessingVoice) {
                        Icon(Icons.Filled.Mic, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                    } else if (isVoiceError) {
                        Icon(Icons.Filled.MicOff, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = LowkeyMuted)
                    }
                },
                singleLine = true,
                readOnly = voiceSearchState.isActive,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (isVoiceHighlighted) onCancelVoiceSearch()
                    viewModel.searchAll(displayQuery)
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LowkeyLime,
                    unfocusedBorderColor = if (isVoiceHighlighted) LowkeyLime.copy(alpha = 0.78f) else LowkeyLine,
                    focusedContainerColor = if (isVoiceHighlighted) LowkeyLime.copy(alpha = 0.10f) else LowkeySurface,
                    unfocusedContainerColor = if (isVoiceHighlighted) LowkeyLime.copy(alpha = 0.10f) else LowkeySurface,
                    focusedTextColor = LowkeyText,
                    unfocusedTextColor = LowkeyText
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (displayQuery.isNotEmpty() && !voiceSearchState.isActive) {
                            IconButton(onClick = {
                                query = ""
                                viewModel.clearSearch()
                            }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear text", tint = LowkeyMuted)
                            }
                        }
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
                            if (isListening) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .scale(micPulseScale)
                                        .clip(CircleShape)
                                        .background(LowkeyLime.copy(alpha = 0.24f))
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isListening) LowkeyLime else if (isProcessingVoice || isVoiceError) LowkeyCard else Color.Transparent,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable(onClick = onStartVoiceSearch)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                        contentDescription = if (isListening) "Stop listening" else if (isVoiceError) "Retry voice search" else "Voice search",
                                        tint = if (isListening) LowkeyOnAccent else if (isProcessingVoice || isVoiceError) LowkeyLime else LowkeyText,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                        if (isVoiceHighlighted) {
                            IconButton(onClick = onCancelVoiceSearch) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel voice search", tint = LowkeyMuted)
                            }
                        } else {
                            IconButton(onClick = { viewModel.searchAll(displayQuery) }) {
                                Icon(Icons.Filled.Search, contentDescription = "Search", tint = LowkeyLime)
                            }
                        }
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchPlatformFilterDropdown(
                    selectedPlatformId = state.selectedSearchPlatform,
                    options = state.availableSearchPlatformOptions,
                    onSelectPlatform = { viewModel.selectSearchPlatform(it) }
                )
                FilterChip(
                    selected = state.restrictionFreeOnly,
                    onClick = { viewModel.toggleRestrictionFreeOnly() },
                    label = { Text("Restriction-free", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LowkeyLime.copy(alpha = 0.16f),
                        selectedLabelColor = LowkeyLime
                    )
                )
            }
        }
        if (state.searching) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = LowkeyLime) }
        }
        if (!state.searching && state.unifiedSearchResults.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val emptyText = if (state.searchQuery.length >= 2) {
                            "No results in ${SearchFilterCatalog.labelFor(state.selectedSearchPlatform)} for “${state.searchQuery}”. Try “All platforms” or another search."
                        } else {
                            "Type a song, artist, radio station, or YouTube track above — or pick a quick tag:"
                        }
                        Text(
                            text = emptyText,
                            color = LowkeyMuted,
                            fontSize = 12.sp
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            suggestedTags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = LowkeySurface,
                                    border = BorderStroke(1.dp, LowkeyLine),
                                    modifier = Modifier.clickable {
                                        query = tag
                                        viewModel.searchAll(tag)
                                    }
                                ) {
                                    Text(
                                        text = tag,
                                        color = LowkeyText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.unifiedSearchResults.isNotEmpty()) {
            item {
                val filterLabel = SearchFilterCatalog.labelFor(state.selectedSearchPlatform)
                val queryLabel = state.searchQuery.ifBlank { query }
                Text(
                    text = "Showing ${state.unifiedSearchResults.size} $filterLabel results for “$queryLabel”",
                    color = LowkeyMuted,
                    fontSize = 12.sp
                )
            }
            itemsIndexed(state.unifiedSearchResults, key = { idx, entry -> "search:$idx:${entry.keyId}" }) { idx, entry ->
                when (entry) {
                    is UnifiedSearchEntry.Audio -> {
                        val track = entry.track
                        val saved = state.offlineTracks.any { it.id == track.id }
                        WebTrackRowItem(
                            track = track,
                            isActive = state.currentTrack?.id == track.id,
                            isOfflineSaved = saved,
                            isDownloading = state.isDownloadingId(track.id),
                            onPlay = {
                                viewModel.playSearchResultWithMix(
                                    entry = entry,
                                    searchQuery = state.searchQuery
                                )
                            },
                            onQueue = { viewModel.addUnifiedToQueue(entry) },
                            onDownload = { viewModel.downloadOffline(track) }
                        )
                    }
                    is UnifiedSearchEntry.Video -> {
                        val video = entry.video
                        UnifiedYouTubeRowItem(
                            video = video,
                            isActive = state.activeYouTubeVideo?.videoId == video.videoId,
                            onPlay = {
                                if (video.isEmbedRestricted) {
                                    viewModel.openRestrictedVideoInBrowser(video)
                                } else {
                                    viewModel.playSearchResultWithMix(
                                        entry = entry,
                                        searchQuery = state.searchQuery
                                    )
                                }
                            },
                            onQueue = { viewModel.addUnifiedToQueue(entry) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryTab(state: LowkeyUiState, viewModel: LowkeyViewModel) {
    var showCreateDialog by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            WebPageHeading(
                eyebrow = "YOUR COLLECTION, YOUR WAY",
                title = "Your library",
                subtitle = "The playlists you’ve made room for (hold any mix card to delete).",
                trailing = {
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                    ) {
                        Text("+ New playlist", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            )
        }
        if (state.savedPlaylists.isNotEmpty()) {
            item {
                WebSectionHeader(
                    eyebrow = "CUSTOM COLLECTION",
                    title = "Custom Playlists (${state.savedPlaylists.size})",
                    accentGlyph = "✦"
                )
            }
            items(state.savedPlaylists, key = { "saved:${it.id}" }) { saved ->
                val mix = remember(saved) {
                    PlaylistMix(
                        id = saved.id,
                        name = saved.name,
                        subtitle = saved.mood.ifBlank { "Custom playlist" },
                        query = saved.query,
                        badge = saved.mood.ifBlank { "CUSTOM" }.uppercase()
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LowkeySurface,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.openPlaylistDetail(mix) }
                ) {
                    Row(
                        modifier = Modifier.padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            PlaylistCollageArt(
                                collageUrls = state.collageFor(mix),
                                mix = mix,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(saved.name, color = LowkeyText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(saved.query, color = LowkeyMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { viewModel.deleteSavedPlaylist(saved) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Delete ${saved.name}", tint = LowkeyMuted)
                        }
                    }
                }
            }
        }
        item {
            WebSectionHeader(
                eyebrow = "ALL YOUR PLAYLISTS",
                title = "Made for your mood",
                accentGlyph = "↗"
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.regionalMoodMixes, key = { "lib:${it.id}" }) { rawMix ->
                    val mix = state.effectiveMix(rawMix)
                    WebMixCard(
                        mix = mix,
                        collageUrls = state.collageFor(rawMix),
                        isDeleteReady = state.deleteReadyMixId == rawMix.id,
                        onClick = {
                            if (state.deleteReadyMixId != null) viewModel.markPlaylistDeleteReady(null)
                            else viewModel.openPlaylistDetail(rawMix)
                        },
                        onLongPress = { viewModel.markPlaylistDeleteReady(rawMix.id) },
                        onDelete = { viewModel.deletePlaylistMix(rawMix) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        val moodPresets = listOf("2000s", "Romantic", "90s", "Lo-Fi", "Acoustic", "Party", "Late Night")
        var name by remember { mutableStateOf("") }
        var query by remember { mutableStateOf("") }
        var selectedMood by remember { mutableStateOf("custom") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = LowkeySurface,
            titleContentColor = LowkeyText,
            title = { Text("Create Playlist", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 32) name = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { if (it.length <= 120) query = it },
                        label = { Text("Mood or search keywords") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("MOOD STYLE", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        moodPresets.forEach { preset ->
                            FilterChip(
                                selected = selectedMood == preset,
                                onClick = {
                                    selectedMood = preset
                                    if (query.isBlank()) query = "$preset music mix"
                                },
                                label = { Text(preset, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.createSavedPlaylist(name, query, selectedMood)) {
                            showCreateDialog = false
                        }
                    },
                    enabled = name.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                ) {
                    Text("Create", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = LowkeyMuted) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalTab(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onPickLocalAudio: () -> Unit,
    onPickLocalFolder: () -> Unit
) {
    var localQuery by remember { mutableStateOf("") }
    var showStreamDialog by remember { mutableStateOf(false) }
    val allLocal = (state.localTracks + state.offlineTracks + state.directStreams).distinctBy { it.id }
    val cleanQuery = localQuery.trim()
    val filteredLocal = remember(allLocal, cleanQuery) {
        if (cleanQuery.isBlank()) allLocal
        else allLocal.filter {
            it.title.contains(cleanQuery, ignoreCase = true) ||
                it.artist.contains(cleanQuery, ignoreCase = true) ||
                it.provider.contains(cleanQuery, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            WebPageHeading(
                eyebrow = "MUSIC ON THIS DEVICE",
                title = "Local library",
                subtitle = "Your music, in its own place. Search only your local library below.",
                trailing = {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LowkeyCard,
                        border = BorderStroke(1.dp, LowkeyLine)
                    ) {
                        Text(
                            text = "${state.offlineTracks.size} offline",
                            color = LowkeyLime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            )
        }
        item {
            OutlinedTextField(
                value = localQuery,
                onValueChange = { localQuery = it },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                placeholder = { Text("Search local library (files, folders, offline)…", color = LowkeyMuted, fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = LowkeyMuted) },
                trailingIcon = {
                    if (localQuery.isNotEmpty()) {
                        IconButton(onClick = { localQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear local search", tint = LowkeyMuted)
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LowkeyLime,
                    unfocusedBorderColor = LowkeyLine,
                    focusedContainerColor = LowkeySurface,
                    unfocusedContainerColor = LowkeySurface,
                    focusedTextColor = LowkeyText,
                    unfocusedTextColor = LowkeyText
                )
            )
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickLocalFolder,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add folder", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.clickable { onPickLocalAudio() }
                ) {
                    Text(
                        text = "+ Add files",
                        color = LowkeyText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.clickable { showStreamDialog = true }
                ) {
                    Text(
                        text = "+ Direct URL",
                        color = LowkeyText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
        if (state.scanningFolders) {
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
        if (state.localFolders.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LowkeySurface,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LINKED FOLDERS (${state.localFolders.size})",
                                color = LowkeyMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            TextButton(
                                onClick = { viewModel.rescanLocalFolders() },
                                enabled = !state.scanningFolders,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rescan", color = LowkeyLime, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        state.localFolders.forEach { folder ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LowkeyCard,
                                border = BorderStroke(1.dp, LowkeyLine),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Folder, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.displayName,
                                            color = LowkeyText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${folder.trackCount} ${if (folder.trackCount == 1) "audio file" else "audio files"}",
                                            color = LowkeyMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.removeLocalFolder(folder) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove ${folder.displayName}", tint = LowkeyMuted, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (filteredLocal.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(28.dp))
                        Text(
                            text = if (allLocal.isEmpty()) "Your local library starts here" else "No local matches for “$cleanQuery”",
                            color = LowkeyText,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Add audio files from your device or tap ↓ on any track to save offline.",
                            color = LowkeyMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            itemsIndexed(filteredLocal, key = { idx, track -> "loc:$idx:${track.id}" }) { idx, track ->
                WebTrackRowItem(
                    track = track,
                    isActive = state.currentTrack?.id == track.id,
                    isOfflineSaved = track.isOfflineCached,
                    onPlay = { viewModel.playQueue(filteredLocal, idx, "local", "Local & Offline Audio") },
                    onQueue = { viewModel.addTrackToQueue(track) },
                    onDownload = {}
                )
            }
        }
    }

    if (showStreamDialog) {
        var title by remember { mutableStateOf("") }
        var artist by remember { mutableStateOf("") }
        var audioUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showStreamDialog = false },
            containerColor = LowkeySurface,
            title = { Text("Add Direct HTTPS Stream", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Track title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = audioUrl, onValueChange = { audioUrl = it }, label = { Text("HTTPS audio URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.addDirectStream(title, artist, audioUrl, "")) {
                            showStreamDialog = false
                        }
                    },
                    enabled = title.isNotBlank() && artist.isNotBlank() && audioUrl.startsWith("https://"),
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                ) {
                    Text("Add stream", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStreamDialog = false }) { Text("Cancel", color = LowkeyMuted) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onRequestNotificationPermission: () -> Unit,
    onExportPlaylists: () -> Unit = {},
    onImportPlaylists: () -> Unit = {}
) {
    var serverText by remember(state.serverBaseUrl) { mutableStateOf(state.serverBaseUrl) }
    var profileInput by remember(state.profileName) { mutableStateOf(state.profileName) }
    val profileInitial = state.displayProfileName.firstOrNull()?.uppercaseChar()?.toString() ?: "J"

    var shieldExpanded by remember { mutableStateOf(false) }
    var audioQualityExpanded by remember { mutableStateOf(false) }
    var updatesExpanded by remember { mutableStateOf(state.githubUpdateInfo?.updateAvailable == true) }
    LaunchedEffect(Unit) {
        viewModel.refreshCacheUsage()
    }
    LaunchedEffect(state.githubUpdateInfo?.updateAvailable) {
        if (state.githubUpdateInfo?.updateAvailable == true) {
            updatesExpanded = true
        }
    }
    var appearanceExpanded by remember { mutableStateOf(false) }
    var profileExpanded by remember { mutableStateOf(false) }
    var regionExpanded by remember { mutableStateOf(false) }
    var platformsExpanded by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }

    val updateInfo = state.githubUpdateInfo
    val updateStatusLabel = when {
        state.updateDownloadProgress != null -> {
            val pct = ((state.updateDownloadProgress ?: 0f) * 100f).toInt().coerceIn(0, 100)
            "Downloading update ($pct%)"
        }
        state.checkingForUpdate -> "Checking GitHub…"
        updateInfo?.updateAvailable == true -> {
            val newTag = updateInfo.latestReleaseTag ?: updateInfo.mainVersionName?.let { "v$it" }.orEmpty()
            "New update on GitHub · $newTag"
        }
        state.githubUpdateError != null -> "Check failed · tap to retry"
        updateInfo != null -> "Up to date · v${state.appVersionName}"
        else -> "v${state.appVersionName} · Ready to check GitHub"
    }

    val activeThemeLabel = lowkeyThemeOptions.firstOrNull { it.id == state.appearanceThemeId }?.label ?: "Forest Lime"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    WebPageHeading(
                        eyebrow = "YOUR LISTENING, YOUR CHOICE",
                        title = "Settings",
                        subtitle = "Choose how you want to listen and manage your app preferences."
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { viewModel.openAppTutorial(0) },
                    border = BorderStroke(1.dp, LowkeyLime.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "App Guide",
                        color = LowkeyLime,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "YOUR PROFILE",
                title = "Username & Greeting",
                statusText = "Signed in as ${state.displayProfileName}",
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeyLime, modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(profileInitial, color = LowkeyOnAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }
                    }
                },
                expanded = profileExpanded,
                onToggleExpand = { profileExpanded = !profileExpanded }
            ) {
                OutlinedTextField(
                    value = profileInput,
                    onValueChange = { if (it.length <= 32) profileInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Display name") },
                    placeholder = { Text("Enter your name (e.g. Alex)") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.saveProfileName(profileInput) },
                        enabled = profileInput.trim().isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                    ) {
                        Text("Save name", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { viewModel.openAppTutorial(0) },
                        border = BorderStroke(1.dp, LowkeyLine)
                    ) {
                        Text("Replay Tutorial", color = LowkeyIce, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    text = "Phone clock greetings: 4:00 AM–11:59 AM Good Morning · 12:00 PM–4:00 PM Good Afternoon · 4:00 PM–9:59 PM Good Evening · 10:00 PM–4:00 AM Night Vibes.",
                    color = LowkeyMuted,
                    fontSize = 11.sp
                )
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "SOUND & CLARITY",
                title = "Audio Quality & EQ",
                statusText = "${state.audioSoundProfile.label} · ${if (state.audioAntiDistortion) "Limiter ON" else "Limiter OFF"}${if (state.audioDataSaver) " · Data Saver" else " · Full quality"}",
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = audioQualityExpanded,
                onToggleExpand = { audioQualityExpanded = !audioQualityExpanded }
            ) {
                Text(
                    text = "Sound profile applies bass warmth, harshness taming, and pre-amp headroom to Local & Open Audio playback (API 28+ DynamicsProcessing with safe Equalizer fallback on API 24–27).",
                    color = LowkeyMuted,
                    fontSize = 11.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AudioSoundProfile.entries.forEach { preset ->
                        val selected = state.audioSoundProfile == preset
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setAudioSoundProfile(preset) },
                            label = {
                                Text(
                                    text = preset.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LowkeyLime.copy(alpha = 0.16f),
                                selectedLabelColor = LowkeyLime
                            )
                        )
                    }
                }
                Text(
                    text = state.audioSoundProfile.description,
                    color = LowkeyLime,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                ShieldLayerRow(
                    title = "Anti-Distortion Limiter",
                    subtitle = "Adds -1.5 dB headroom + perceptual volume taper to prevent harsh clipping at 100%",
                    checked = state.audioAntiDistortion,
                    onToggle = { viewModel.toggleAudioAntiDistortion(!state.audioAntiDistortion) }
                )
                ShieldLayerRow(
                    title = "Audio Data Saver",
                    subtitle = "OFF (default) keeps higher YouTube audio bitrate in audio-only mode; ON caps to tiny/small",
                    checked = state.audioDataSaver,
                    onToggle = { viewModel.toggleAudioDataSaver(!state.audioDataSaver) }
                )
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "",
                title = "Lowkey Shield",
                statusText = if (state.shieldConfig.shieldsEnabled) {
                    "Active · ${state.shieldConfig.activeLayerCount}/5 layers · ${state.blockedTrackerCount} blocked this session"
                } else {
                    "Shields OFF · YouTube runs unfiltered"
                },
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = if (state.shieldConfig.shieldsEnabled) LowkeyLime else LowkeyMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = shieldExpanded,
                onToggleExpand = { shieldExpanded = !shieldExpanded },
                trailingAction = {
                    Switch(
                        checked = state.shieldConfig.shieldsEnabled,
                        onCheckedChange = { viewModel.toggleKnownTrackerBlocking() }
                    )
                }
            ) {
                Text(
                    text = "Integrates WebView request interception (uBlock host/endpoint filters), YouTube player JSON ad-pruning & auto-skip scriptlets, CSS element hiding, and nocookie isolation.",
                    color = LowkeyMuted,
                    fontSize = 11.sp
                )
                if (state.shieldConfig.shieldsEnabled) {
                    ShieldLayerRow(
                        title = "Ad & Tracker Host Blocker (uBlock)",
                        subtitle = "Blocks doubleclick, googlesyndication, /pagead/, /api/stats/ads & ad streams",
                        checked = state.shieldConfig.blockTrackersAndAds,
                        onToggle = { viewModel.toggleShieldAds() }
                    )
                    ShieldLayerRow(
                        title = "YouTube Ad Scriptlets & Auto-Skip",
                        subtitle = "Strips adPlacements/playerAds JSON & skips pre/mid-roll overlays",
                        checked = state.shieldConfig.youtubeScriptletsEnabled,
                        onToggle = { viewModel.toggleShieldYouTubeScriptlets() }
                    )
                    ShieldLayerRow(
                        title = "Cosmetic Element Hiding",
                        subtitle = "Hides banner promos, companion ad slots & overlay containers",
                        checked = state.shieldConfig.cosmeticFilteringEnabled,
                        onToggle = { viewModel.toggleShieldCosmeticHiding() }
                    )
                    ShieldLayerRow(
                        title = "Privacy Embed & Cookie Shield",
                        subtitle = "Uses youtube-nocookie.com and disables third-party tracking cookies",
                        checked = state.shieldConfig.blockThirdPartyCookies,
                        onToggle = { viewModel.toggleShieldThirdPartyCookies() }
                    )
                    ShieldLayerRow(
                        title = "SponsorBlock Non-Music & Intro Skip",
                        subtitle = "Skips spoken non-music skits, intros & promos smoothly via k-anonymous lookup",
                        checked = state.shieldConfig.skipSponsorSegments,
                        onToggle = { viewModel.toggleShieldSponsorSkip() }
                    )
                    if (state.blockedTrackerCount > 0) {
                        TextButton(onClick = { viewModel.resetShieldBlockedCount() }) {
                            Text("Reset session counter", color = LowkeyIce)
                        }
                    }
                }
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "APP PREFERENCE",
                title = "Appearance",
                statusText = activeThemeLabel,
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = appearanceExpanded,
                onToggleExpand = { appearanceExpanded = !appearanceExpanded }
            ) {
                Text(
                    text = "Choose a dark or light color palette matched to Lowkey web.",
                    color = LowkeyMuted,
                    fontSize = 12.sp
                )
                AppearanceSwatchGrid(
                    selectedThemeId = state.appearanceThemeId,
                    onSelectTheme = { viewModel.updateAppearanceTheme(it) }
                )
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "LOCATION & TASTE",
                title = "Region & Audio Preferences",
                statusText = buildString {
                    append("${state.selectedLocation.label} · ${state.selectedEra.label}")
                    if (state.preferOpenAudioGapless) append(" · Gapless")
                },
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = regionExpanded,
                onToggleExpand = { regionExpanded = !regionExpanded }
            ) {
                Text("LOCATION", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RegionCatalog.presets.forEach { preset ->
                        FilterChip(
                            selected = preset.id == state.selectedLocation.id,
                            onClick = { viewModel.updateRegion(preset.id) },
                            label = { Text(preset.label) }
                        )
                    }
                }
                if (state.selectedLocation.styles.isNotEmpty()) {
                    Text("REGIONAL STYLES", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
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
                Text("MUSIC ERA", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EraStyle.entries.forEach { era ->
                        FilterChip(
                            selected = era == state.selectedEra,
                            onClick = { viewModel.updateEra(era) },
                            label = { Text(era.label) }
                        )
                    }
                }
                Text("AUDIO ENGINE", color = LowkeyMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                ShieldLayerRow(
                    title = "Prefer Open-Audio Gapless Engine",
                    subtitle = "In Audio-Only mode, routes matching tracks through native Media3 ExoPlayer when full-length open audio is available",
                    checked = state.preferOpenAudioGapless,
                    onToggle = { viewModel.togglePreferOpenAudioGapless() }
                )
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "FREE & OPEN SOURCE",
                title = "Open-Source Search Platforms",
                statusText = "${state.enabledPlatformIds.size} / ${SearchPlatformId.entries.size} active",
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = platformsExpanded,
                onToggleExpand = { platformsExpanded = !platformsExpanded },
                trailingAction = if (state.enabledPlatformIds.size < SearchPlatformId.entries.size) {
                    {
                        TextButton(onClick = { viewModel.enableAllPlatforms() }) {
                            Text("Enable all", color = LowkeyLime, fontSize = 12.sp)
                        }
                    }
                } else null
            ) {
                SearchPlatformId.entries.forEach { platform ->
                    val enabled = platform.id in state.enabledPlatformIds
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LowkeySurface,
                        border = BorderStroke(1.dp, if (enabled) LowkeyLime.copy(alpha = 0.45f) else LowkeyLine)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(platform.label, color = LowkeyText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
            WebSettingsAccordionCard(
                eyebrow = "GITHUB UPDATES & RELEASES",
                title = "App Updates (GitHub)",
                statusText = updateStatusLabel,
                leadingBadge = {
                    Surface(
                        shape = CircleShape,
                        color = LowkeySurface,
                        border = BorderStroke(1.dp, if (updateInfo?.updateAvailable == true) LowkeyLime else LowkeyLine),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.SystemUpdate,
                                contentDescription = null,
                                tint = if (updateInfo?.updateAvailable == true) LowkeyLime else LowkeyIce,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                expanded = updatesExpanded,
                onToggleExpand = { updatesExpanded = !updatesExpanded }
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LowkeySurface,
                    border = BorderStroke(1.dp, LowkeyLine)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Installed: v${state.appVersionName} (Build ${state.appVersionCode})",
                            color = LowkeyText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Source: github.com/harshitpsrivastava/lowkey-stream",
                            color = LowkeyMuted,
                            fontSize = 11.sp
                        )
                        if (updateInfo != null) {
                            val releaseSummary = buildString {
                                if (!updateInfo.latestReleaseTag.isNullOrBlank()) {
                                    append("Latest release: ${updateInfo.latestReleaseTag}")
                                    if (updateInfo.isPrerelease) append(" (preview APK)")
                                    updateInfo.apkAsset?.let { asset ->
                                        val mb = asset.sizeBytes / (1024f * 1024f)
                                        append(String.format(Locale.US, " · %s (%.1f MB)", asset.name, mb))
                                    }
                                } else {
                                    append("No tagged GitHub release published yet")
                                }
                            }
                            Text(releaseSummary, color = if (updateInfo.updateAvailable) LowkeyLime else LowkeyMuted, fontSize = 12.sp)

                            val branchSummary = listOfNotNull(
                                updateInfo.mainVersionName?.let { ver ->
                                    val code = updateInfo.mainVersionCode?.let { " (build $it)" }.orEmpty()
                                    "main Android: v$ver$code"
                                },
                                updateInfo.mainWebVersion?.let { "Web: $it" }
                            ).joinToString(" · ")
                            if (branchSummary.isNotBlank()) {
                                Text(branchSummary, color = LowkeyMuted, fontSize = 11.sp)
                            }
                            if (!updateInfo.mainCommitSha.isNullOrBlank()) {
                                val commitMsg = updateInfo.mainCommitMessage.orEmpty().ifBlank { "Latest commit" }
                                Text(
                                    text = "GitHub main [${updateInfo.mainCommitSha}]: $commitMsg",
                                    color = LowkeyMuted,
                                    fontSize = 11.sp,
                                    maxLines = 2
                                )
                            }
                            if (!updateInfo.latestReleaseNotes.isNullOrBlank()) {
                                Text(
                                    text = updateInfo.latestReleaseNotes,
                                    color = LowkeyMuted,
                                    fontSize = 11.sp,
                                    maxLines = 4
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Automatic Update Reminder", color = LowkeyText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "Auto-check GitHub at launch, resume & every 30 min and remind once per new version.",
                            color = LowkeyMuted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = state.autoUpdateRemindersEnabled,
                        onCheckedChange = { viewModel.toggleAutoUpdateReminders(it) }
                    )
                }

                if (state.updateDownloadProgress != null) {
                    val progress = state.updateDownloadProgress ?: 0f
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = LowkeyLime,
                            trackColor = LowkeySurface
                        )
                        Text(
                            text = "Fetching APK directly from GitHub… ${(progress * 100f).toInt().coerceIn(0, 100)}%",
                            color = LowkeyLime,
                            fontSize = 11.sp
                        )
                    }
                }

                if (!state.githubUpdateError.isNullOrBlank()) {
                    Text(
                        text = state.githubUpdateError,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp
                    )
                }

                if (state.needsInstallPermission) {
                    Text(
                        text = "Android requires “Install unknown apps” permission for Lowkey before applying the downloaded APK.",
                        color = LowkeyLime,
                        fontSize = 11.sp
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.checkGitHubUpdates(userInitiated = true) },
                        enabled = !state.checkingForUpdate && state.updateDownloadProgress == null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (updateInfo?.updateAvailable == true && updateInfo.apkAsset == null) LowkeyLime else LowkeyCard,
                            contentColor = if (updateInfo?.updateAvailable == true && updateInfo.apkAsset == null) LowkeyOnAccent else LowkeyText
                        )
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.checkingForUpdate) "Checking…" else "Check GitHub Now", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    val apkAsset = updateInfo?.apkAsset
                    if (apkAsset != null) {
                        val hasCachedApk = !state.downloadedUpdateApkPath.isNullOrBlank()
                        Button(
                            onClick = {
                                if (hasCachedApk && state.needsInstallPermission) {
                                    viewModel.openUnknownSourcesSettings()
                                } else if (hasCachedApk) {
                                    viewModel.installPendingDownloadedApk()
                                } else {
                                    viewModel.downloadAndInstallGitHubUpdate()
                                }
                            },
                            enabled = state.updateDownloadProgress == null,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LowkeyLime,
                                contentColor = LowkeyOnAccent
                            )
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            val btnText = when {
                                state.updateDownloadProgress != null -> "Downloading…"
                                hasCachedApk && state.needsInstallPermission -> "Allow & Install APK"
                                hasCachedApk -> "Install Downloaded APK"
                                updateInfo.updateAvailable -> "Fetch & Install Update"
                                else -> "Download Release APK"
                            }
                            Text(btnText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    TextButton(onClick = { viewModel.openGitHubReleasesPage() }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = LowkeyIce, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("GitHub Releases", color = LowkeyIce, fontSize = 12.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Upcoming v1.5.0 private signing key",
                            color = LowkeyIce,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v1.4.2 keeps the current signing key so updates install seamlessly. When v1.5.0 switches to a private release key, Android will require a one-time reinstall: Export playlists (JSON) → Uninstall old Lowkey → Install v1.5.0 from GitHub Releases → Import playlists.",
                            color = LowkeyMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        item {
            val usage = state.cacheUsageSummary
            val subtitle = when {
                state.isClearingCache -> "Clearing cached audio, artwork & update APKs…"
                usage == null -> "Measuring cache usage…"
                else -> buildString {
                    append("${AppStorageCleaner.formatStorageSize(usage.totalBytes)} cached")
                    val parts = buildList {
                        if (usage.audioCacheBytes > 0L) add("Audio ${AppStorageCleaner.formatStorageSize(usage.audioCacheBytes)}")
                        if (usage.imageCacheBytes > 0L) add("Images ${AppStorageCleaner.formatStorageSize(usage.imageCacheBytes)}")
                        if (usage.webViewCacheBytes > 0L) add("WebView ${AppStorageCleaner.formatStorageSize(usage.webViewCacheBytes)}")
                        if (usage.updateApksBytes > 0L) add("Updates ${AppStorageCleaner.formatStorageSize(usage.updateApksBytes)}")
                    }
                    if (parts.isNotEmpty()) {
                        append(" · ")
                        append(parts.joinToString(" · "))
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = LowkeySurface,
                border = BorderStroke(1.dp, LowkeyLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = LowkeyCard,
                            border = BorderStroke(1.dp, LowkeyLine),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Storage, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Storage & cache", color = LowkeyText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(subtitle, color = LowkeyMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Update APKs auto-delete after install. Playlists & offline downloads stay safe.",
                                color = LowkeyMuted,
                                fontSize = 10.sp
                            )
                        }
                        Button(
                            onClick = { viewModel.clearAppCache() },
                            enabled = !state.isClearingCache && (usage?.totalBytes ?: 0L) > 0L,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LowkeyCard,
                                contentColor = LowkeyText
                            )
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (state.isClearingCache) "Clearing…" else "Clear", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    HorizontalDivider(color = LowkeyLine, thickness = 1.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Playlist backup (JSON)",
                            color = LowkeyMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = onExportPlaylists,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Export", color = LowkeyLime, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = onImportPlaylists,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Import", color = LowkeyIce, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item {
            WebSettingsAccordionCard(
                eyebrow = "BACKGROUND & COMPANION",
                title = "Notifications & PC Server (Optional)",
                statusText = if (state.usePcServer) "PC server.py sync enabled" else "Standalone On-Phone Mode active",
                leadingBadge = {
                    Surface(shape = CircleShape, color = LowkeySurface, border = BorderStroke(1.dp, LowkeyLine), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Storage, contentDescription = null, tint = LowkeyLime, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                expanded = advancedExpanded,
                onToggleExpand = { advancedExpanded = !advancedExpanded }
            ) {
                Button(
                    onClick = onRequestNotificationPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Enable Background Notification Controls", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PC Server (server.py)", color = LowkeyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val modeLabel = when {
                            !state.usePcServer -> "Standalone On-Phone Mode active (no PC needed)"
                            state.pcServerConnected == true -> "Connected to PC server.py"
                            state.pcServerConnected == false -> "PC unreachable — YouTube auto-falls back to phone"
                            else -> "Ready to connect to PC server.py"
                        }
                        Text(modeLabel, color = LowkeyMuted, fontSize = 11.sp)
                    }
                    Switch(checked = state.usePcServer, onCheckedChange = { viewModel.toggleUsePcServer(it) })
                }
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
                            colors = ButtonDefaults.buttonColors(containerColor = LowkeyLime, contentColor = LowkeyOnAccent)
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

@Composable
private fun ShieldLayerRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = LowkeySurface,
        border = BorderStroke(1.dp, LowkeyLine)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = LowkeyText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(subtitle, color = LowkeyMuted, fontSize = 11.sp)
            }
            Switch(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}

private val YOUTUBE_DOCUMENT_START_ORIGINS = setOf(
    "https://www.youtube.com",
    "https://youtube.com",
    "https://m.youtube.com",
    "https://www.youtube-nocookie.com",
    "https://youtube-nocookie.com"
)

private fun applyRendererImportance(webView: WebView) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
    }
}

private fun removeDocumentStartShield(handler: ScriptHandler?) {
    if (handler == null) return
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        runCatching { handler.remove() }
    }
}

private fun installDocumentStartShield(
    webView: WebView,
    shieldConfig: ShieldConfig,
    isEmulatorDevice: Boolean,
    disableAv1Only: Boolean = false,
    previousHandler: ScriptHandler?,
    includeEmbedChromeMask: Boolean = false
): ScriptHandler? {
    removeDocumentStartShield(previousHandler)
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        return null
    }
    val chromeJs = if (includeEmbedChromeMask) LowkeyShieldEngine.buildEmbedChromeMaskScript() else ""
    val codecJs = LowkeyShieldEngine.buildCodecPreferenceScript(
        preferH264 = isEmulatorDevice,
        disableAv1Only = disableAv1Only
    )
    val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(shieldConfig)
    val combined = listOf(chromeJs, codecJs, shieldJs).filter { it.isNotBlank() }.joinToString("\n")
    if (combined.isBlank()) return null
    return runCatching {
        WebViewCompat.addDocumentStartJavaScript(webView, combined, YOUTUBE_DOCUMENT_START_ORIGINS)
    }.getOrNull()
}

private class NonInteractivePlayerWebView(context: Context) : WebView(context) {
    var keepAliveInBackground: Boolean = true
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = false
    override fun performClick(): Boolean = false
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (keepAliveInBackground && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun UnifiedYouTubeWebViewStage(
    video: YouTubeItem,
    nextPreloadVideo: YouTubeItem?,
    shouldPreCueShadow: Boolean,
    shieldConfig: ShieldConfig,
    initialVolume: Float,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = true,
    startSeconds: Int = 0,
    isVideoEnabled: Boolean,
    dataSaverMode: Boolean = false,
    isExpanded: Boolean,
    dockedBounds: Rect?,
    jsCommands: SharedFlow<String>,
    onRequestBlocked: () -> Unit,
    onProgress: (Long, Long, Boolean) -> Unit,
    onEnded: () -> Unit,
    onEmbedRestricted: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isLowRamDevice = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val isDebugBuild = remember(context) {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    val deckCount = if (isLowRamDevice) 1 else 2

    val latestConfig by rememberUpdatedState(shieldConfig)
    val latestVolume by rememberUpdatedState(initialVolume)
    val latestVideoEnabled by rememberUpdatedState(isVideoEnabled)
    val latestDataSaver by rememberUpdatedState(dataSaverMode)
    val latestOnBlocked by rememberUpdatedState(onRequestBlocked)
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestOnEmbedRestricted by rememberUpdatedState(onEmbedRestricted)

    val deckRefs = remember { arrayOfNulls<NonInteractivePlayerWebView>(2) }
    val deckVideoIds = remember { arrayOfNulls<String>(2) }
    val deckLastUrls = remember { AtomicReferenceArray<String?>(2) }
    val deckNeedsRewind = remember { booleanArrayOf(false, false) }
    val docHandlers = remember { arrayOfNulls<ScriptHandler>(2) }
    var activeSlot by remember { mutableIntStateOf(0) }
    val latestActiveSlot by rememberUpdatedState(activeSlot)
    var mountedDeckSignal by remember { mutableIntStateOf(0) }
    var shadowReadyVideoId by remember { mutableStateOf<String?>(null) }
    var shadowSponsorCache by remember { mutableStateOf<Pair<String, String>?>(null) }
    var lastPreCuedVideoId by remember { mutableStateOf<String?>(null) }

    val isEmulatorDevice = remember {
        Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.MODEL.contains("sdk_gphone", ignoreCase = true)
    }

    LaunchedEffect(jsCommands, mountedDeckSignal) {
        jsCommands.collect { script ->
            if (!script.startsWith("__LOAD_URL__:")) {
                deckRefs[latestActiveSlot]?.evaluateJavascript(script, null)
            }
        }
    }

    LaunchedEffect(shieldConfig, isVideoEnabled, mountedDeckSignal) {
        for (slot in 0 until deckCount) {
            val wv = deckRefs[slot] ?: continue
            CookieManager.getInstance().setAcceptThirdPartyCookies(
                wv,
                !shieldConfig.shieldsEnabled || !shieldConfig.blockThirdPartyCookies
            )
            docHandlers[slot] = installDocumentStartShield(
                webView = wv,
                shieldConfig = shieldConfig,
                isEmulatorDevice = isEmulatorDevice,
                disableAv1Only = !isVideoEnabled,
                previousHandler = docHandlers[slot],
                includeEmbedChromeMask = true
            )
            val codecJs = LowkeyShieldEngine.buildCodecPreferenceScript(
                preferH264 = isEmulatorDevice,
                disableAv1Only = !isVideoEnabled
            )
            if (codecJs.isNotBlank()) {
                wv.evaluateJavascript(codecJs, null)
            }
            val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(shieldConfig)
            if (shieldJs.isNotBlank()) {
                wv.evaluateJavascript(shieldJs, null)
            }
        }
    }

    // Active track assignment: zero-reload handoff when shadow deck already warmed the next song.
    LaunchedEffect(video.videoId, mountedDeckSignal) {
        var curSlot = activeSlot
        var curWv = deckRefs[curSlot]
        if (curWv == null) {
            for (attempt in 0 until 25) {
                delay(20L)
                curWv = deckRefs[curSlot]
                if (curWv != null) break
            }
        }
        curWv ?: return@LaunchedEffect

        if (deckVideoIds[curSlot] == video.videoId) {
            return@LaunchedEffect
        }

        val otherSlot = 1 - curSlot
        val prewarmedWv = if (deckCount > 1) deckRefs[otherSlot] else null
        if (prewarmedWv != null && deckVideoIds[otherSlot] == video.videoId) {
            if (isDebugBuild) Log.d("LowkeyYT", "Pre-warm HIT deck=$otherSlot vid=${video.videoId}")
            // Smooth ~200 ms crossfade handoff: fade out Deck A while promoting warmed Deck B.
            deckNeedsRewind[curSlot] = true
            curWv.evaluateJavascript(
                "window.__lowkeyFadeOutAndPause ? window.__lowkeyFadeOutAndPause(180) : (window.__lowkeySetPrewarming && window.__lowkeySetPrewarming(true));",
                null
            )
            activeSlot = otherSlot
            val needsZeroSeek = startSeconds == 0 && deckNeedsRewind[otherSlot]
            deckNeedsRewind[otherSlot] = true
            val seekJs = when {
                startSeconds > 0 -> "window.__lowkeyControl && window.__lowkeyControl('seek', $startSeconds);"
                needsZeroSeek -> "window.__lowkeyControl && window.__lowkeyControl('seek', 0);"
                else -> ""
            }
            val playCmd = if (autoPlay) "play_smooth" else "pause"
            val sponsorJs = shadowSponsorCache
                ?.takeIf { it.first == video.videoId && latestConfig.shieldsEnabled && latestConfig.skipSponsorSegments }
                ?.second
                ?.let { "window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments($it);" }
                .orEmpty()
            val promoteJs = """
                window.__lowkeyResetEnded && window.__lowkeyResetEnded();
                $seekJs
                $sponsorJs
                window.__lowkeySetAudioOnly && window.__lowkeySetAudioOnly(${!latestVideoEnabled});
                window.__lowkeyTargetVolume = $latestVolume;
                window.__lowkeySetPrewarming && window.__lowkeySetPrewarming(${!autoPlay});
                window.__lowkeyControl && window.__lowkeyControl('$playCmd');
            """.trimIndent()
            prewarmedWv.evaluateJavascript(promoteJs, null)
        } else {
            if (isDebugBuild) {
                Log.d("LowkeyYT", "Pre-warm MISS curDeck=$curSlot vid=${video.videoId} (warmed=${deckVideoIds[otherSlot]})")
            }
            deckVideoIds[curSlot] = video.videoId
            deckNeedsRewind[curSlot] = true
            curWv.evaluateJavascript(
                "window.__lowkeySetPrewarming && window.__lowkeySetPrewarming(false);",
                null
            )
            val embedUrl = LowkeyShieldEngine.buildEmbedUrl(
                videoId = video.videoId,
                config = latestConfig,
                autoPlay = autoPlay,
                startSeconds = startSeconds
            )
            deckLastUrls.set(curSlot, embedUrl)
            curWv.loadUrl(embedUrl, mapOf("Referer" to LowkeyShieldEngine.EMBED_REFERER))
        }
    }

    // Shadow pre-warming + SponsorBlock pre-fetch: silently prepares next queued track on Deck B.
    LaunchedEffect(activeSlot, video.videoId, nextPreloadVideo?.videoId, mountedDeckSignal, shieldConfig.shieldsEnabled, shieldConfig.skipSponsorSegments) {
        if (deckCount < 2) return@LaunchedEffect
        val targetNext = nextPreloadVideo ?: return@LaunchedEffect
        if (targetNext.videoId == video.videoId) return@LaunchedEffect
        delay(1_200L)
        val shadowSlot = 1 - activeSlot
        val shadowWv = deckRefs[shadowSlot] ?: return@LaunchedEffect
        if (deckVideoIds[shadowSlot] != targetNext.videoId) {
            deckVideoIds[shadowSlot] = targetNext.videoId
            deckNeedsRewind[shadowSlot] = false
            shadowReadyVideoId = null
            lastPreCuedVideoId = null
            val warmUrl = LowkeyShieldEngine.buildEmbedUrl(
                videoId = targetNext.videoId,
                config = latestConfig,
                autoPlay = false,
                startSeconds = 0
            )
            shadowWv.evaluateJavascript(
                "window.__lowkeySetPrewarming && window.__lowkeySetPrewarming(true);",
                null
            )
            deckLastUrls.set(shadowSlot, warmUrl)
            shadowWv.loadUrl(warmUrl, mapOf("Referer" to LowkeyShieldEngine.EMBED_REFERER))
        } else if (deckNeedsRewind[shadowSlot]) {
            // Reused deck in Repeat All (e.g. 2-song queue A -> B -> A): rewind back to t = 0 cleanly.
            deckNeedsRewind[shadowSlot] = false
            lastPreCuedVideoId = null
            shadowReadyVideoId = targetNext.videoId
            shadowWv.evaluateJavascript(
                "window.__lowkeySetPrewarming && window.__lowkeySetPrewarming(true); " +
                    "window.__lowkeyResetEnded && window.__lowkeyResetEnded(); " +
                    "window.__lowkeyControl && window.__lowkeyControl('seek', 0);",
                null
            )
        }
        if (latestConfig.shieldsEnabled && latestConfig.skipSponsorSegments) {
            val segments = SponsorBlockRepository.fetchSkipSegments(targetNext.videoId)
            val payload = SponsorBlockRepository.toJsArrayString(segments)
            shadowSponsorCache = targetNext.videoId to payload
            if (deckVideoIds[shadowSlot] == targetNext.videoId) {
                shadowWv.evaluateJavascript(
                    "window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments($payload);",
                    null
                )
            }
        } else {
            shadowSponsorCache = targetNext.videoId to "[]"
        }
    }

    // v1.3.5: End-of-track muted buffer pre-cue (~1s decode/buffer fill, pauses cleanly at t=0).
    LaunchedEffect(shouldPreCueShadow, activeSlot, nextPreloadVideo?.videoId, shadowReadyVideoId) {
        if (deckCount < 2 || !shouldPreCueShadow) return@LaunchedEffect
        val targetNext = nextPreloadVideo ?: return@LaunchedEffect
        val shadowSlot = 1 - activeSlot
        val shadowWv = deckRefs[shadowSlot] ?: return@LaunchedEffect
        if (deckVideoIds[shadowSlot] != targetNext.videoId || shadowReadyVideoId != targetNext.videoId) return@LaunchedEffect
        if (lastPreCuedVideoId == targetNext.videoId) return@LaunchedEffect
        lastPreCuedVideoId = targetNext.videoId
        if (isDebugBuild) Log.d("LowkeyYT", "Shadow pre-cue vid=${targetNext.videoId} on deck=$shadowSlot")
        shadowWv.evaluateJavascript("window.__lowkeyPreCueShadow && window.__lowkeyPreCueShadow();", null)
    }

    val activeStageModifier = if (!isVideoEnabled) {
        modifier
            .size(1.dp)
            .alpha(0.01f)
    } else if (isExpanded) {
        modifier
            .fillMaxSize()
            .background(Color.Black)
    } else if (dockedBounds != null && dockedBounds.width > 0f && dockedBounds.height > 0f) {
        val wDp = with(density) { dockedBounds.width.toDp() }
        val hDp = with(density) { dockedBounds.height.toDp() }
        modifier
            .offset { IntOffset(dockedBounds.left.roundToInt(), dockedBounds.top.roundToInt()) }
            .size(width = wDp, height = hDp)
            .background(Color.Black)
            .border(1.dp, LowkeyLime.copy(alpha = 0.65f))
    } else {
        modifier.size(0.dp)
    }

    LaunchedEffect(activeSlot, isExpanded, isVideoEnabled, dockedBounds) {
        val wv = deckRefs[activeSlot]
        wv?.requestLayout()
        if (isVideoEnabled && wv != null) {
            delay(120L)
            wv.evaluateJavascript("window.__lowkeyUpgradeHd && window.__lowkeyUpgradeHd(false);", null)
        }
    }

    for (slot in 0 until deckCount) {
        key(slot) {
            val isSlotActive = slot == activeSlot
            val slotModifier = if (isSlotActive) {
                activeStageModifier
            } else {
                Modifier
                    .size(1.dp)
                    .alpha(0f)
            }
            Box(modifier = slotModifier) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        NonInteractivePlayerWebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            applyRendererImportance(this)
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            isFocusable = false
                            isFocusableInTouchMode = false
                            isClickable = false
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            var lastProgressLogMs = 0L
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onProgress(
                                        currentSec: Double,
                                        durationSec: Double,
                                        playing: Boolean,
                                        videoWidth: Int,
                                        videoHeight: Int,
                                        rectW: Int,
                                        rectH: Int
                                    ) {
                                        if (slot != latestActiveSlot) return
                                        if (!isTrustedYouTubeBridgeUrl(deckLastUrls.get(slot))) return
                                        val now = System.currentTimeMillis()
                                        if (isDebugBuild && now - lastProgressLogMs >= 2500L) {
                                            lastProgressLogMs = now
                                            Log.d(
                                                "LowkeyYT",
                                                "pos=${currentSec.toInt()}s/${durationSec.toInt()}s playing=$playing video=${videoWidth}x${videoHeight} rect=${rectW}x${rectH} hw=$isHardwareAccelerated deck=$slot"
                                            )
                                        }
                                        post {
                                            if (slot != latestActiveSlot) return@post
                                            val liveUrl = this@apply.url?.takeIf { it.isNotBlank() } ?: deckLastUrls.get(slot)
                                            if (!isTrustedYouTubeBridgeUrl(liveUrl)) return@post
                                            latestOnProgress(
                                                (currentSec * 1000.0).toLong(),
                                                (durationSec * 1000.0).toLong(),
                                                playing
                                            )
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onEnded() {
                                        if (slot != latestActiveSlot) return
                                        if (!isTrustedYouTubeBridgeUrl(deckLastUrls.get(slot))) return
                                        post {
                                            if (slot != latestActiveSlot) return@post
                                            val liveUrl = this@apply.url?.takeIf { it.isNotBlank() } ?: deckLastUrls.get(slot)
                                            if (!isTrustedYouTubeBridgeUrl(liveUrl)) return@post
                                            latestOnEnded()
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onEmbedRestricted() {
                                        if (slot != latestActiveSlot) return
                                        if (!isTrustedYouTubeBridgeUrl(deckLastUrls.get(slot))) return
                                        post {
                                            if (slot != latestActiveSlot) return@post
                                            val liveUrl = this@apply.url?.takeIf { it.isNotBlank() } ?: deckLastUrls.get(slot)
                                            if (!isTrustedYouTubeBridgeUrl(liveUrl)) return@post
                                            latestOnEmbedRestricted()
                                        }
                                    }
                                },
                                "LowkeyBridge"
                            )
                            CookieManager.getInstance().setAcceptThirdPartyCookies(
                                this,
                                !latestConfig.shieldsEnabled || !latestConfig.blockThirdPartyCookies
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    if (isDebugBuild) {
                                        val msg = consoleMessage?.message().orEmpty()
                                        if (msg.contains("error", ignoreCase = true) || msg.contains("lowkey", ignoreCase = true)) {
                                            Log.d("LowkeyYT", "JS[$slot]: $msg")
                                        }
                                    }
                                    return super.onConsoleMessage(consoleMessage)
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val verdict = LowkeyShieldEngine.shouldBlockRequest(
                                        request?.url?.toString(),
                                        latestConfig
                                    )
                                    if (verdict.blocked) {
                                        latestOnBlocked()
                                        return LowkeyShieldEngine.buildEmptyInterceptResponse(verdict)
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    return !LowkeyShieldEngine.isSafeEmbedUrl(request?.url?.toString())
                                }

                                private fun injectDeckScripts(view: WebView?, isShadow: Boolean) {
                                    val codecJs = LowkeyShieldEngine.buildCodecPreferenceScript(
                                        preferH264 = isEmulatorDevice,
                                        disableAv1Only = !latestVideoEnabled
                                    )
                                    if (codecJs.isNotBlank()) view?.evaluateJavascript(codecJs, null)
                                    val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(latestConfig)
                                    if (shieldJs.isNotBlank()) view?.evaluateJavascript(shieldJs, null)
                                    view?.evaluateJavascript(
                                        LowkeyShieldEngine.buildChromeFreePlayerBridgeScript(
                                            initialVolume = latestVolume,
                                            startPaused = isShadow,
                                            audioOnlyMode = !latestVideoEnabled,
                                            dataSaverMode = latestDataSaver
                                        ),
                                        null
                                    )
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    deckLastUrls.set(slot, url)
                                    injectDeckScripts(view, slot != latestActiveSlot)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    deckLastUrls.set(slot, url)
                                    val isShadow = slot != latestActiveSlot
                                    injectDeckScripts(view, isShadow)
                                    if (isShadow) {
                                        val vid = deckVideoIds[slot]
                                        if (vid != null) {
                                            view?.post {
                                                if (slot != latestActiveSlot && deckVideoIds[slot] == vid) {
                                                    shadowReadyVideoId = vid
                                                }
                                            }
                                            val cached = shadowSponsorCache?.takeIf { it.first == vid }?.second
                                            if (!cached.isNullOrBlank() && latestConfig.shieldsEnabled && latestConfig.skipSponsorSegments) {
                                                view?.evaluateJavascript("window.__lowkeySetSkipSegments && window.__lowkeySetSkipSegments($cached);", null)
                                            }
                                        }
                                    }
                                }
                            }
                            docHandlers[slot] = installDocumentStartShield(
                                webView = this,
                                shieldConfig = latestConfig,
                                isEmulatorDevice = isEmulatorDevice,
                                disableAv1Only = !latestVideoEnabled,
                                previousHandler = docHandlers[slot],
                                includeEmbedChromeMask = true
                            )
                            deckRefs[slot] = this
                            mountedDeckSignal += 1
                        }
                    },
                    onRelease = { wv ->
                        removeDocumentStartShield(docHandlers[slot])
                        docHandlers[slot] = null
                        deckRefs[slot] = null
                        deckVideoIds[slot] = null
                        deckLastUrls.set(slot, null)
                        (wv as? NonInteractivePlayerWebView)?.keepAliveInBackground = false
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.destroy()
                    }
                )
            }
        }
    }
}

private class RestrictedBrowserWebView(context: Context) : WebView(context) {
    var keepAliveInBackground: Boolean = true
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (keepAliveInBackground && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LowkeyShieldBrowserOverlay(
    video: YouTubeItem,
    shieldConfig: ShieldConfig,
    blockedCount: Int,
    jsCommands: SharedFlow<String>,
    onToggleShield: () -> Unit,
    onRequestBlocked: () -> Unit,
    onBrowserState: (String, Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestConfig by rememberUpdatedState(shieldConfig)
    val latestOnBlocked by rememberUpdatedState(onRequestBlocked)
    val latestOnBrowserState by rememberUpdatedState(onBrowserState)
    var webViewRef by remember { mutableStateOf<RestrictedBrowserWebView?>(null) }
    var docStartScriptHandler by remember { mutableStateOf<ScriptHandler?>(null) }
    var currentUrl by remember(video.videoId) { mutableStateOf(LowkeyShieldEngine.buildBrowserUrl(video.videoId)) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(true) }

    val isEmulatorDevice = remember {
        Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.MODEL.contains("sdk_gphone", ignoreCase = true)
    }

    BackHandler(enabled = true) {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    LaunchedEffect(webViewRef, jsCommands) {
        val wv = webViewRef ?: return@LaunchedEffect
        jsCommands.collect { script ->
            wv.evaluateJavascript(script, null)
        }
    }

    LaunchedEffect(webViewRef, shieldConfig) {
        val wv = webViewRef ?: return@LaunchedEffect
        CookieManager.getInstance().setAcceptThirdPartyCookies(
            wv,
            !shieldConfig.shieldsEnabled || !shieldConfig.blockThirdPartyCookies
        )
        docStartScriptHandler = installDocumentStartShield(
            webView = wv,
            shieldConfig = shieldConfig,
            isEmulatorDevice = isEmulatorDevice,
            previousHandler = docStartScriptHandler
        )
        val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(shieldConfig)
        if (shieldJs.isNotBlank()) {
            wv.evaluateJavascript(shieldJs, null)
        }
    }

    LaunchedEffect(webViewRef, video.videoId) {
        val wv = webViewRef ?: return@LaunchedEffect
        val targetUrl = LowkeyShieldEngine.buildBrowserUrl(video.videoId)
        currentUrl = targetUrl
        wv.loadUrl(targetUrl)
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(LowkeyBg),
        color = LowkeyBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Surface(color = LowkeySurface) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val wv = webViewRef
                                if (wv != null && wv.canGoBack()) wv.goBack() else onClose()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (canGoBack) "Back" else "Close browser",
                                tint = LowkeyText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { webViewRef?.takeIf { it.canGoForward() }?.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (canGoForward) LowkeyText else LowkeyMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LowkeyCard,
                            border = BorderStroke(1.dp, LowkeyLine),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "HTTPS",
                                    tint = LowkeyLime,
                                    modifier = Modifier.size(12.dp)
                                )
                                val hostLabel = runCatching { Uri.parse(currentUrl).host }.getOrNull().orEmpty()
                                val cleanHost = hostLabel.ifBlank { "m.youtube.com" }
                                Text(
                                    text = "$cleanHost · Restricted video",
                                    color = LowkeyText,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (shieldConfig.shieldsEnabled) LowkeyLime.copy(alpha = 0.16f) else LowkeyCard,
                            border = BorderStroke(
                                1.dp,
                                if (shieldConfig.shieldsEnabled) LowkeyLime.copy(alpha = 0.55f) else LowkeyLine
                            ),
                            modifier = Modifier.clickable {
                                onToggleShield()
                                webViewRef?.reload()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Toggle Lowkey Shield",
                                    tint = if (shieldConfig.shieldsEnabled) LowkeyLime else LowkeyMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (shieldConfig.shieldsEnabled) "$blockedCount" else "OFF",
                                    color = if (shieldConfig.shieldsEnabled) LowkeyLime else LowkeyMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload page",
                                tint = LowkeyText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Shield Browser",
                                tint = LowkeyText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (pageLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = LowkeyLime,
                            trackColor = LowkeyCard
                        )
                    } else {
                        HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        RestrictedBrowserWebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            applyRendererImportance(this)
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            isFocusable = true
                            isFocusableInTouchMode = true
                            isClickable = true
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onBrowserState(title: String, url: String, playing: Boolean) {
                                        if (url.isNotBlank() && !LowkeyShieldEngine.isSafeBrowserUrl(url)) return
                                        post {
                                            val effectiveUrl = url.takeIf { it.isNotBlank() } ?: this@apply.url.orEmpty()
                                            if (!LowkeyShieldEngine.isSafeBrowserUrl(effectiveUrl)) return@post
                                            currentUrl = effectiveUrl
                                            canGoBack = canGoBack()
                                            canGoForward = canGoForward()
                                            latestOnBrowserState(title, playing)
                                        }
                                    }
                                },
                                "LowkeyBrowserBridge"
                            )
                            CookieManager.getInstance().setAcceptThirdPartyCookies(
                                this,
                                !latestConfig.shieldsEnabled || !latestConfig.blockThirdPartyCookies
                            )
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val verdict = LowkeyShieldEngine.shouldBlockRequest(
                                        request?.url?.toString(),
                                        latestConfig
                                    )
                                    if (verdict.blocked) {
                                        latestOnBlocked()
                                        return LowkeyShieldEngine.buildEmptyInterceptResponse(verdict)
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (LowkeyShieldEngine.isSafeBrowserUrl(target)) {
                                        currentUrl = target
                                        return false
                                    }
                                    return true
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    pageLoading = true
                                    if (!url.isNullOrBlank() && LowkeyShieldEngine.isSafeBrowserUrl(url)) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    val codecJs = LowkeyShieldEngine.buildCodecPreferenceScript(isEmulatorDevice)
                                    if (codecJs.isNotBlank()) view?.evaluateJavascript(codecJs, null)
                                    val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(latestConfig)
                                    if (shieldJs.isNotBlank()) view?.evaluateJavascript(shieldJs, null)
                                    view?.evaluateJavascript(LowkeyShieldEngine.buildBrowserBridgeScript(), null)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    pageLoading = false
                                    if (!url.isNullOrBlank() && LowkeyShieldEngine.isSafeBrowserUrl(url)) currentUrl = url
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    val codecJs = LowkeyShieldEngine.buildCodecPreferenceScript(isEmulatorDevice)
                                    if (codecJs.isNotBlank()) view?.evaluateJavascript(codecJs, null)
                                    val shieldJs = LowkeyShieldEngine.buildShieldInjectionScript(latestConfig)
                                    if (shieldJs.isNotBlank()) view?.evaluateJavascript(shieldJs, null)
                                    view?.evaluateJavascript(LowkeyShieldEngine.buildBrowserBridgeScript(), null)
                                }
                            }
                            docStartScriptHandler = installDocumentStartShield(
                                webView = this,
                                shieldConfig = latestConfig,
                                isEmulatorDevice = isEmulatorDevice,
                                previousHandler = docStartScriptHandler
                            )
                            webViewRef = this
                        }
                    },
                    onRelease = { wv ->
                        removeDocumentStartShield(docStartScriptHandler)
                        docStartScriptHandler = null
                        (wv as? RestrictedBrowserWebView)?.keepAliveInBackground = false
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.destroy()
                    }
                )
            }
        }
    }
}
