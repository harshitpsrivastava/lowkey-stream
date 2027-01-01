package com.lowkey.music.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.zIndex
import com.lowkey.music.model.QueueOperations
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import com.lowkey.music.model.AppTutorialCatalog
import com.lowkey.music.model.LowkeyRepeatMode
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.TutorialDestination
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.ui.LowkeyUiState
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.MainTab
import com.lowkey.music.ui.theme.LowkeyBg
import com.lowkey.music.ui.theme.LowkeyCard
import com.lowkey.music.ui.theme.LowkeyHeroEnd
import com.lowkey.music.ui.theme.LowkeyHeroStart
import com.lowkey.music.ui.theme.LowkeyIce
import com.lowkey.music.ui.theme.LowkeyIsLight
import com.lowkey.music.ui.theme.LowkeyLime
import com.lowkey.music.ui.theme.LowkeyLine
import com.lowkey.music.ui.theme.LowkeyMuted
import com.lowkey.music.ui.theme.LowkeyOnAccent
import com.lowkey.music.ui.theme.LowkeyPlayBg
import com.lowkey.music.ui.theme.LowkeyPlayInk
import com.lowkey.music.ui.theme.LowkeySurface
import com.lowkey.music.ui.theme.LowkeyText
import com.lowkey.music.ui.theme.lowkeyThemeOptions
import kotlin.math.abs
import kotlin.math.roundToInt

fun formatPlaybackClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

@Composable
fun LowkeyBrandMark(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.rotate(-10f),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(3.5.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LowkeyLime)
        )
        Box(
            Modifier
                .width(3.5.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LowkeyLime)
        )
        Box(
            Modifier
                .width(3.5.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LowkeyLime)
        )
    }
}

@Composable
fun LowkeyTopBar(
    activeTab: MainTab,
    isLightTheme: Boolean,
    activeThemeLabel: String = "Forest Lime",
    hasUpdateAvailable: Boolean = false,
    onBrandClick: () -> Unit,
    onSearchClick: () -> Unit,
    onToggleTheme: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Surface(color = LowkeySurface.copy(alpha = 0.96f)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onBrandClick)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    LowkeyBrandMark()
                    Text(
                        text = "lowkey",
                        color = LowkeyText,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        letterSpacing = (-0.9).sp
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeTab != MainTab.LOCAL && activeTab != MainTab.SEARCH) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = LowkeyCard,
                            border = BorderStroke(1.dp, LowkeyLine),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable(onClick = onSearchClick)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "Search",
                                    tint = LowkeyText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LowkeyCard,
                        border = BorderStroke(1.dp, LowkeyLine),
                        modifier = Modifier
                            .height(34.dp)
                            .clickable(onClick = onToggleTheme)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(LowkeyLime)
                            )
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = "Switch theme ($activeThemeLabel)",
                                tint = LowkeyText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (activeTab == MainTab.SETTINGS) LowkeyLime.copy(alpha = 0.16f) else LowkeyCard,
                        border = BorderStroke(
                            1.dp,
                            if (activeTab == MainTab.SETTINGS) LowkeyLime.copy(alpha = 0.5f) else LowkeyLine
                        ),
                        modifier = Modifier
                            .size(34.dp)
                            .clickable(onClick = onSettingsClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = if (hasUpdateAvailable) "Settings, update available" else "Settings",
                                tint = if (activeTab == MainTab.SETTINGS) LowkeyLime else LowkeyText,
                                modifier = Modifier.size(16.dp)
                            )
                            if (hasUpdateAvailable) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = LowkeyLime,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(5.dp)
                                        .size(7.dp)
                                ) {}
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
        }
    }
}

@Composable
fun WebPageHeading(
    eyebrow: String,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow.uppercase(),
                color = LowkeyMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                color = LowkeyText,
                style = MaterialTheme.typography.headlineSmall,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(text = subtitle, color = LowkeyMuted, fontSize = 12.sp)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
fun WebSectionHeader(
    eyebrow: String,
    title: String,
    accentGlyph: String = "↗",
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow.uppercase(),
                color = LowkeyMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = title,
                    color = LowkeyText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
                Text(text = accentGlyph, color = LowkeyMuted, fontSize = 15.sp)
            }
        }
        if (actionText != null && onAction != null) {
            Text(
                text = actionText,
                color = LowkeyLime,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun SunriseArtBox(
    caption: String,
    modifier: Modifier = Modifier,
    boxSize: Dp = 104.dp
) {
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFEDB88F), Color(0xFFBD795C), Color(0xFF1D312C))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.verticalGradient(listOf(Color(0xFFF9DFAE), Color(0xFFF0AB77))),
                radius = size.minDimension * 0.29f,
                center = Offset(w * 0.56f, h * 0.44f)
            )
            val mountain = Path().apply {
                moveTo(0f, h * 0.72f)
                lineTo(w * 0.26f, h * 0.56f)
                lineTo(w * 0.46f, h * 0.75f)
                lineTo(w * 0.68f, h * 0.52f)
                lineTo(w, h * 0.74f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = mountain,
                brush = Brush.verticalGradient(
                    listOf(Color(0xCC2A352B), Color(0xFF17251F))
                )
            )
        }
        Text(
            text = caption.uppercase(),
            color = Color(0xFF3E3026),
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        )
    }
}

@Composable
fun FeaturedHeroCard(
    mix: PlaylistMix,
    subtitle: String,
    eraLabel: String,
    collageUrls: List<String> = emptyList(),
    onPlayClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LowkeyCard,
        border = BorderStroke(1.dp, LowkeyLine),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(LowkeyHeroStart, LowkeyHeroEnd)))
                .padding(16.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.32f)
            ) {
                val center = Offset(this.size.width * 0.88f, this.size.height * 0.14f)
                listOf(58f, 92f, 128f, 168f).forEach { r ->
                    drawCircle(
                        color = Color(0xFFD5EA9D).copy(alpha = 0.28f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.5f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (collageUrls.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                    ) {
                        PlaylistCollageArt(
                            collageUrls = collageUrls,
                            mix = mix,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xB80A0C0B),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                        ) {
                            Text(
                                text = mix.badge.ifBlank { "MIX" }.uppercase(),
                                color = Color(0xFFF4F6EE),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                } else {
                    SunriseArtBox(caption = mix.badge.ifBlank { "MADE\nFOR YOU" }, boxSize = 104.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "MADE FOR YOU ✦",
                        color = LowkeyLime,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = mix.name,
                        color = LowkeyText,
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = LowkeyMuted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "YouTube & open audio · $eraLabel",
                        color = LowkeyMuted,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = LowkeyLime,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onPlayClick)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Stream ${mix.name}",
                                    tint = LowkeyOnAccent,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        Text(
                            text = "Stream playlist",
                            color = LowkeyText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onPlayClick)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "01 / 04",
                            color = LowkeyMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProceduralMixArtCanvas(mix: PlaylistMix, modifier: Modifier = Modifier) {
    val variant = remember(mix.name, mix.badge) {
        val seed = "${mix.name}|${mix.badge}".fold(17) { acc, ch -> acc * 31 + ch.code }
        abs(seed) % 6
    }
    val gradientColors = remember(variant) {
        when (variant) {
            0 -> listOf(Color(0xFFD9BA84), Color(0xFF6C8165), Color(0xFF2B463D))
            1 -> listOf(Color(0xFFABC8D0), Color(0xFF698D9C), Color(0xFF394D63))
            2 -> listOf(Color(0xFFD88E87), Color(0xFFE9B69A), Color(0xFF68735A))
            3 -> listOf(Color(0xFF71749E), Color(0xFFAAA5BA), Color(0xFF54475F))
            4 -> listOf(Color(0xFFC1D574), Color(0xFF687B42), Color(0xFF374330))
            else -> listOf(Color(0xFFDE9568), Color(0xFFC86847), Color(0xFF773D3F))
        }
    }
    Box(
        modifier = modifier.drawWithCache {
            val baseBrush = Brush.linearGradient(gradientColors)
            val scrimBrush = Brush.verticalGradient(listOf(Color.Transparent, Color(0x990A0C0B)))
            val overlayPath = when (variant) {
                0 -> Path().apply {
                    moveTo(0f, size.height * 0.52f)
                    lineTo(size.width * 0.52f, size.height * 0.66f)
                    lineTo(size.width, size.height * 0.45f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                1 -> Path().apply {
                    moveTo(0f, size.height * 0.62f)
                    lineTo(size.width, size.height * 0.54f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                3 -> Path().apply {
                    moveTo(0f, size.height * 0.58f)
                    lineTo(size.width, size.height * 0.74f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                else -> null
            }
            val ringCenter = Offset(size.width * 0.76f, size.height * 0.24f)
            val ringStroke = Stroke(width = 1.6f)
            onDrawBehind {
                drawRect(brush = baseBrush)
                when (variant) {
                    0 -> {
                        drawCircle(Color(0xCCF7DD9F), size.minDimension * 0.28f, Offset(size.width * 0.82f, size.height * 0.16f))
                        overlayPath?.let { drawPath(it, Color(0xB81F332B)) }
                    }
                    1 -> {
                        drawCircle(Color(0xBFEBDBB3), size.minDimension * 0.26f, Offset(size.width * 0.34f, size.height * 0.38f))
                        overlayPath?.let { drawPath(it, Color(0xC8243540)) }
                    }
                    2 -> {
                        drawCircle(Color(0xFFF0C49F), size.minDimension * 0.21f, Offset(size.width * 0.24f, size.height * 0.28f))
                        drawCircle(Color(0xCE46503E), size.minDimension * 0.42f, Offset(size.width * 0.72f, size.height * 0.92f))
                    }
                    3 -> {
                        drawCircle(Color(0xFFE6BB9D), size.minDimension * 0.24f, Offset(size.width * 0.74f, size.height * 0.28f))
                        overlayPath?.let { drawPath(it, Color(0xCA3E3B4E)) }
                    }
                    else -> {
                        drawCircle(Color(0x75FFFFFF), size.minDimension * 0.22f, ringCenter, style = ringStroke)
                        drawCircle(Color(0x75FFFFFF), size.minDimension * 0.36f, ringCenter, style = ringStroke)
                        drawCircle(Color(0x75FFFFFF), size.minDimension * 0.52f, ringCenter, style = ringStroke)
                    }
                }
                drawRect(brush = scrimBrush)
            }
        }
    )
}

@Composable
fun PlaylistCollageArt(
    collageUrls: List<String>,
    mix: PlaylistMix,
    modifier: Modifier = Modifier
) {
    val cleanUrls = remember(collageUrls) {
        collageUrls.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(4)
    }
    Box(modifier = modifier) {
        ProceduralMixArtCanvas(mix = mix, modifier = Modifier.fillMaxSize())
        when {
            cleanUrls.size >= 2 -> {
                val tl = cleanUrls[0]
                val tr = cleanUrls[1]
                val bl = cleanUrls[2 % cleanUrls.size]
                val br = cleanUrls[3 % cleanUrls.size]
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AsyncImage(
                                model = tl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxSize().background(Color(0x550A0C0B)))
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AsyncImage(
                                model = tr,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Box(modifier = Modifier.height(1.dp).fillMaxWidth().background(Color(0x550A0C0B)))
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AsyncImage(
                                model = bl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxSize().background(Color(0x550A0C0B)))
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AsyncImage(
                                model = br,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x880A0C0B))))
                )
            }
            cleanUrls.size == 1 -> {
                AsyncImage(
                    model = cleanUrls[0],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x880A0C0B))))
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WebMixCard(
    mix: PlaylistMix,
    modifier: Modifier = Modifier,
    collageUrls: List<String> = emptyList(),
    isDeleteReady: Boolean = false,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    Surface(
        modifier = modifier
            .width(166.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        shape = RoundedCornerShape(12.dp),
        color = LowkeySurface,
        border = BorderStroke(
            width = if (isDeleteReady) 1.5.dp else 1.dp,
            color = if (isDeleteReady) Color(0xFFEF4444) else LowkeyLine
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.42f)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                PlaylistCollageArt(collageUrls = collageUrls, mix = mix, modifier = Modifier.fillMaxSize())
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xA60C0E0C),
                    border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(7.dp)
                ) {
                    Text(
                        text = mix.badge.uppercase(),
                        color = Color(0xFFF4F6EE),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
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
                            Icon(Icons.Filled.Close, contentDescription = "Delete playlist", tint = Color.White, modifier = Modifier.size(12.dp))
                            Text("Delete", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = LowkeyLime,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = LowkeyOnAccent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = mix.name,
                    color = LowkeyText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mix.subtitle,
                    color = LowkeyMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun WebModePill(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) LowkeyLime.copy(alpha = 0.16f) else LowkeyCard,
        border = BorderStroke(1.dp, if (active) LowkeyLime.copy(alpha = 0.55f) else LowkeyLine),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (active) LowkeyLime else LowkeyMuted.copy(alpha = 0.4f))
            )
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) LowkeyLime else LowkeyMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                color = if (active) LowkeyLime else LowkeyMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSwatchGrid(
    selectedThemeId: String,
    onSelectTheme: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lowkeyThemeOptions.forEach { preset ->
            val selected = preset.id == selectedThemeId
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) LowkeyLime.copy(alpha = 0.12f) else LowkeySurface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) LowkeyLime else LowkeyLine
                ),
                modifier = Modifier
                    .width(156.dp)
                    .clickable { onSelectTheme(preset.id) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                        preset.swatches.forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(1.dp, LowkeyLine, CircleShape)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preset.label,
                            color = LowkeyText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = preset.modeLabel,
                            color = if (selected) LowkeyLime else LowkeyMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WebSettingsAccordionCard(
    eyebrow: String,
    title: String,
    statusText: String,
    leadingBadge: @Composable () -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LowkeyCard,
        border = BorderStroke(1.dp, LowkeyLine),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                leadingBadge()
                Column(modifier = Modifier.weight(1f)) {
                    if (eyebrow.isNotBlank()) {
                        Text(
                            text = eyebrow.uppercase(),
                            color = LowkeyMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp
                        )
                    }
                    Text(
                        text = title,
                        color = LowkeyText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = statusText,
                        color = LowkeyLime,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (trailingAction != null) {
                    trailingAction()
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = LowkeyMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(if (expanded) 180f else 0f)
                )
            }
            if (expanded) {
                HorizontalDivider(thickness = 1.dp, color = LowkeyLine)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
fun WebTrackRowItem(
    track: TrackItem,
    isActive: Boolean,
    isOfflineSaved: Boolean,
    isDownloading: Boolean = false,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isActive) LowkeyLime.copy(alpha = 0.12f) else LowkeySurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) LowkeyLime.copy(alpha = 0.45f) else LowkeyLine
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LowkeyCard),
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) LowkeyLime else LowkeyText,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = track.artist,
                        color = LowkeyMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (track.isPreviewOnly) Color(0x2BF6C478) else LowkeyCard,
                        border = BorderStroke(
                            1.dp,
                            if (track.isPreviewOnly) Color(0x66F6C478) else LowkeyLine
                        )
                    ) {
                        Text(
                            text = track.provider,
                            color = if (track.isPreviewOnly) Color(0xFFF6C478) else LowkeyMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            IconButton(onClick = onQueue, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Add to queue", tint = LowkeyMuted, modifier = Modifier.size(18.dp))
            }
            if (!track.isLive) {
                IconButton(onClick = onDownload, enabled = !isOfflineSaved && !isDownloading, modifier = Modifier.size(34.dp)) {
                    if (isDownloading) {
                        CircularProgressIndicator(
                            color = LowkeyLime,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isOfflineSaved) Icons.Filled.DownloadDone else Icons.Filled.Download,
                            contentDescription = "Save offline",
                            tint = if (isOfflineSaved) LowkeyLime else LowkeyMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UnifiedYouTubeRowItem(
    video: YouTubeItem,
    isActive: Boolean,
    onPlay: () -> Unit,
    onQueue: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isActive) LowkeyLime.copy(alpha = 0.12f) else LowkeySurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) LowkeyLime.copy(alpha = 0.45f) else LowkeyLine
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 58.dp, height = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LowkeyCard),
                contentAlignment = Alignment.Center
            ) {
                if (video.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = LowkeyIce)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = video.title,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) LowkeyLime else LowkeyText,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val subtitle = listOf(video.channelTitle, video.duration)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    Text(
                        text = subtitle,
                        color = LowkeyMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val pillColor = if (video.isEmbedRestricted) Color(0x2BF6C478) else LowkeyIce.copy(alpha = 0.14f)
                    val pillBorder = if (video.isEmbedRestricted) Color(0x66F6C478) else LowkeyIce.copy(alpha = 0.40f)
                    val pillTextColor = if (video.isEmbedRestricted) Color(0xFFF6C478) else LowkeyIce
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor,
                        border = BorderStroke(1.dp, pillBorder)
                    ) {
                        Text(
                            text = if (video.isEmbedRestricted) "Shield Browser · Restricted" else "YouTube",
                            color = pillTextColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (onQueue != null) {
                IconButton(onClick = onQueue, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Add to queue",
                        tint = LowkeyMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = LowkeyCard,
                border = BorderStroke(1.dp, LowkeyLine),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (video.isEmbedRestricted) Icons.Filled.Shield else Icons.Filled.PlayArrow,
                        contentDescription = if (video.isEmbedRestricted) "Open in Lowkey Shield Browser" else "Play YouTube",
                        tint = if (video.isEmbedRestricted) LowkeyLime else LowkeyIce,
                        modifier = Modifier.size(if (video.isEmbedRestricted) 16.dp else 18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SearchPlatformFilterDropdown(
    selectedPlatformId: String,
    options: List<com.lowkey.music.model.SearchPlatformFilterOption>,
    onSelectPlatform: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.id == selectedPlatformId }?.label ?: "All platforms"
    Box {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selectedPlatformId != "all") LowkeyLime.copy(alpha = 0.16f) else LowkeySurface,
            border = BorderStroke(
                1.dp,
                if (selectedPlatformId != "all") LowkeyLime.copy(alpha = 0.55f) else LowkeyLine
            ),
            modifier = Modifier.clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (selectedPlatformId != "all") LowkeyLime else LowkeyMuted.copy(alpha = 0.6f))
                )
                Text(
                    text = selectedLabel,
                    color = if (selectedPlatformId != "all") LowkeyLime else LowkeyText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Filter by platform",
                    tint = if (selectedPlatformId != "all") LowkeyLime else LowkeyMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = LowkeySurface
        ) {
            options.forEach { option ->
                val isSelected = option.id == selectedPlatformId
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) LowkeyLime else LowkeyMuted.copy(alpha = 0.3f))
                            )
                            Text(
                                text = option.label,
                                color = if (isSelected) LowkeyLime else LowkeyText,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectPlatform(option.id)
                    }
                )
            }
        }
    }
}

@Composable
fun WebMiniPlayerBar(
    title: String,
    artist: String,
    artworkUrl: String?,
    isYouTubeActive: Boolean,
    isYouTubeVideoVisible: Boolean = isYouTubeActive,
    isPlaying: Boolean,
    progressState: StateFlow<LowkeyViewModel.PlaybackProgress>,
    onCoverPositioned: (Rect) -> Unit,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    val density = LocalDensity.current
    val expandSwipeThresholdPx = with(density) { 18.dp.toPx() }
    var miniDragDeltaY by remember { mutableFloatStateOf(0f) }
    var miniSwipeTriggered by remember { mutableStateOf(false) }

    Surface(color = LowkeySurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(onOpenPlayer, expandSwipeThresholdPx) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            miniDragDeltaY = 0f
                            miniSwipeTriggered = false
                        },
                        onDragEnd = {
                            if (!miniSwipeTriggered && miniDragDeltaY <= -(expandSwipeThresholdPx * 0.65f)) {
                                onOpenPlayer()
                            }
                            miniDragDeltaY = 0f
                            miniSwipeTriggered = false
                        },
                        onDragCancel = {
                            miniDragDeltaY = 0f
                            miniSwipeTriggered = false
                        },
                        onVerticalDrag = { change, dragAmount ->
                            miniDragDeltaY += dragAmount
                            if (!miniSwipeTriggered && miniDragDeltaY <= -expandSwipeThresholdPx) {
                                change.consume()
                                miniSwipeTriggered = true
                                onOpenPlayer()
                            }
                        }
                    )
                }
                .clickable(onClick = onOpenPlayer)
        ) {
            MiniProgressLine(isYouTubeActive = isYouTubeActive, progressState = progressState)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = if (isYouTubeVideoVisible) 56.dp else 42.dp, height = 42.dp)
                        .onGloballyPositioned { onCoverPositioned(it.boundsInRoot()) }
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isYouTubeVideoVisible) Color.Black else LowkeyCard)
                        .border(1.dp, if (isYouTubeVideoVisible) LowkeyLime.copy(alpha = 0.55f) else LowkeyLine, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!artworkUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = artworkUrl,
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = LowkeyLime)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "Now Playing" },
                        color = LowkeyText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isYouTubeActive) "$artist · YouTube" else artist,
                        color = LowkeyMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = LowkeyText)
                }
                Surface(
                    shape = CircleShape,
                    color = LowkeyPlayBg,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onPlayPause)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = LowkeyPlayInk,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = LowkeyText)
                }
            }
        }
    }
}

@Composable
private fun MiniProgressLine(
    isYouTubeActive: Boolean,
    progressState: StateFlow<LowkeyViewModel.PlaybackProgress>
) {
    val progress by progressState.collectAsState()
    val pos = if (isYouTubeActive) progress.youtubePositionMs else progress.audioPositionMs
    val dur = (if (isYouTubeActive) progress.youtubeDurationMs else progress.audioDurationMs).coerceAtLeast(1L)
    val fraction = (pos.toFloat() / dur).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp),
        color = LowkeyLime,
        trackColor = LowkeyCard
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebExpandedPlayerOverlay(
    state: LowkeyUiState,
    viewModel: LowkeyViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isYouTube = state.isYouTubeActive
    val showLiveVideo = isYouTube && state.youtubeVideoEnabled
    val currentAudio = state.currentTrack
    var showQueueView by remember { mutableStateOf(false) }
    var showRenameQueueDialog by remember { mutableStateOf(false) }
    var showAddToQueueDialog by remember { mutableStateOf(false) }

    val overlayInk = if (showLiveVideo) Color(0xFFF4F5EF) else LowkeyText
    val overlayMuted = if (showLiveVideo) Color(0xFFC5CEC8) else LowkeyMuted
    val pillBg = if (showLiveVideo) Color(0x99121814) else LowkeyCard
    val pillBorder = if (showLiveVideo) Color(0x38FFFFFF) else LowkeyLine
    val queueCount = state.queue.size

    val density = LocalDensity.current
    val collapseThresholdPx = with(density) { 56.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }
    var currentDragY by remember { mutableFloatStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()

    val swipeCollapseModifier = Modifier.pointerInput(showQueueView, collapseThresholdPx) {
        detectVerticalDragGestures(
            onDragStart = {
                currentDragY = 0f
            },
            onDragEnd = {
                val shouldCollapse = currentDragY >= collapseThresholdPx
                currentDragY = 0f
                coroutineScope.launch {
                    if (shouldCollapse) {
                        dragOffsetY.snapTo(0f)
                        onDismiss()
                    } else {
                        dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                    }
                }
            },
            onDragCancel = {
                currentDragY = 0f
                coroutineScope.launch {
                    dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                }
            },
            onVerticalDrag = { change, dragAmount ->
                if (currentDragY > 0f || dragAmount > 0f) {
                    change.consume()
                    currentDragY = (currentDragY + dragAmount).coerceAtLeast(0f)
                    val target = currentDragY
                    coroutineScope.launch { dragOffsetY.snapTo(target) }
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (!showQueueView) swipeCollapseModifier else Modifier)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.value.roundToInt().coerceAtLeast(0)) }
                .alpha((1f - (dragOffsetY.value / (collapseThresholdPx * 4f))).coerceIn(0.45f, 1f))
        ) {
            if (showLiveVideo) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (showQueueView) {
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xF50B0F0D),
                                        Color(0xF70B0F0D),
                                        Color(0xFA0B0F0D)
                                    )
                                )
                            } else {
                                Brush.verticalGradient(
                                    0.0f to Color(0xBA0A0C0A),
                                    0.30f to Color(0x180A0C0A),
                                    0.62f to Color(0x680A0C0A),
                                    1.0f to Color(0xF20A0C0A)
                                )
                            }
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LowkeyBg)
                )
                val backdropArt = state.unifiedArtworkUrl
                if (!backdropArt.isNullOrBlank()) {
                    AsyncImage(
                        model = backdropArt,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.24f),
                        contentScale = ContentScale.Crop
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    LowkeyBg.copy(alpha = 0.72f),
                                    LowkeyBg.copy(alpha = 0.90f),
                                    LowkeyBg
                                )
                            )
                        )
                )
            }

            Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (showQueueView) swipeCollapseModifier else Modifier),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LowkeyBrandMark()
                    Text(
                        text = "lowkey",
                        color = overlayInk,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isYouTube) {
                        Surface(
                            shape = CircleShape,
                            color = if (state.shieldConfig.shieldsEnabled) LowkeyLime.copy(alpha = 0.22f) else pillBg,
                            border = BorderStroke(1.dp, if (state.shieldConfig.shieldsEnabled) LowkeyLime else pillBorder),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable { viewModel.toggleKnownTrackerBlocking() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Toggle Lowkey Shield (${state.blockedTrackerCount} blocked)",
                                    tint = if (state.shieldConfig.shieldsEnabled) LowkeyLime else overlayMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (state.youtubeVideoEnabled) LowkeyLime.copy(alpha = 0.22f) else pillBg,
                            border = BorderStroke(1.dp, if (state.youtubeVideoEnabled) LowkeyLime else pillBorder),
                            modifier = Modifier
                                .size(34.dp)
                                .clickable { viewModel.toggleYouTubeVideoMode() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.youtubeVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                    contentDescription = if (state.youtubeVideoEnabled) "Turn off video (show thumbnail)" else "Turn on video",
                                    tint = if (state.youtubeVideoEnabled) LowkeyLime else overlayMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (showQueueView) LowkeyLime.copy(alpha = 0.2f) else pillBg,
                        border = BorderStroke(1.dp, if (showQueueView) LowkeyLime else pillBorder),
                        modifier = Modifier
                            .size(34.dp)
                            .clickable { showQueueView = !showQueueView }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Queue ($queueCount)",
                                tint = if (showQueueView) LowkeyLime else overlayInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = pillBg,
                        border = BorderStroke(1.dp, pillBorder),
                        modifier = Modifier
                            .size(34.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Minimize player",
                                tint = overlayInk
                            )
                        }
                    }
                }
            }

            if (showQueueView) {
                val queueListState = rememberLazyListState()
                val stableKeys = remember(state.queue) {
                    QueueOperations.stableQueueKeys(state.queue.map { it.keyId })
                }
                val latestKeys by rememberUpdatedState(stableKeys)
                var draggingKey by remember { mutableStateOf<String?>(null) }
                var dragOffsetY by remember { mutableFloatStateOf(0f) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "UP NEXT · PLAY QUEUE ($queueCount)",
                            color = overlayMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = state.activePlaylistName.ifBlank { "Now Playing" },
                                color = overlayInk,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            IconButton(
                                onClick = { showRenameQueueDialog = true },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Rename queue",
                                    tint = overlayMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = pillBg,
                            border = BorderStroke(1.dp, pillBorder),
                            modifier = Modifier.clickable { showAddToQueueDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Add track to queue",
                                    tint = LowkeyLime,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Add",
                                    color = overlayInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        TextButton(
                            onClick = { viewModel.clearQueue() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Clear", color = LowkeyLime, fontSize = 12.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WebModePill(
                            label = if (state.shuffleEnabled) "Shuffle · On" else "Shuffle · Off",
                            active = state.shuffleEnabled,
                            icon = Icons.Filled.Shuffle,
                            onClick = { viewModel.toggleShuffle() }
                        )
                        WebModePill(
                            label = when (state.repeatMode) {
                                LowkeyRepeatMode.OFF -> "Repeat · Off"
                                LowkeyRepeatMode.ALL -> "Repeat · Playlist"
                                LowkeyRepeatMode.ONE -> "Repeat · 1"
                            },
                            active = state.repeatMode != LowkeyRepeatMode.OFF,
                            icon = if (state.repeatMode == LowkeyRepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                            onClick = { viewModel.toggleRepeat() }
                        )
                    }
                    Text(
                        text = "Drag ≡ to reorder",
                        color = overlayMuted,
                        fontSize = 10.sp
                    )
                }
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    itemsIndexed(state.queue, key = { idx, _ -> stableKeys[idx] }) { idx, entry ->
                        val rowKey = stableKeys[idx]
                        val isActive = idx == state.currentQueueIndex
                        val isDragging = draggingKey == rowKey
                        var handleCoords by remember(rowKey) { mutableStateOf<LayoutCoordinates?>(null) }

                        EditableQueueEntryRow(
                            entry = entry,
                            positionNumber = idx + 1,
                            isActive = isActive,
                            isDragging = isDragging,
                            dragHandleModifier = Modifier
                                .onGloballyPositioned { handleCoords = it }
                                .pointerInput(rowKey, queueListState) {
                                    fun screenY(localPos: Offset): Float =
                                        handleCoords?.takeIf { it.isAttached }?.localToRoot(localPos)?.y ?: localPos.y

                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        var started = false
                                        val startScreenY = screenY(down.position)
                                        var prevScreenY = startScreenY
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                val curScreenY = screenY(change.position)
                                                val dy = curScreenY - prevScreenY
                                                prevScreenY = curScreenY
                                                if (!started && abs(curScreenY - startScreenY) > viewConfiguration.touchSlop * 0.4f) {
                                                    started = true
                                                    draggingKey = rowKey
                                                    dragOffsetY = 0f
                                                }
                                                if (started) {
                                                    change.consume()
                                                    dragOffsetY += dy
                                                    val curIdx = latestKeys.indexOf(rowKey)
                                                    if (curIdx >= 0) {
                                                        val visibleItems = queueListState.layoutInfo.visibleItemsInfo
                                                        val curInfo = visibleItems.firstOrNull { it.key == rowKey }
                                                        if (curInfo != null) {
                                                            val curCenter = curInfo.offset + dragOffsetY + curInfo.size / 2f
                                                            val targetInfo = visibleItems.firstOrNull { info ->
                                                                info.key != rowKey && (
                                                                    (dragOffsetY > 0f && info.index > curIdx && curCenter > info.offset + info.size / 2f) ||
                                                                        (dragOffsetY < 0f && info.index < curIdx && curCenter < info.offset + info.size / 2f)
                                                                    )
                                                            }
                                                            if (targetInfo != null) {
                                                                val firstIdx = queueListState.firstVisibleItemIndex
                                                                val firstOffset = queueListState.firstVisibleItemScrollOffset
                                                                val pinAnchor = curIdx == firstIdx || targetInfo.index == firstIdx
                                                                val stepDelta = (targetInfo.offset - curInfo.offset).toFloat()
                                                                viewModel.moveQueueItem(curIdx, targetInfo.index)
                                                                dragOffsetY -= stepDelta
                                                                if (pinAnchor) {
                                                                    coroutineScope.launch {
                                                                        queueListState.scrollToItem(firstIdx, firstOffset)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } finally {
                                            if (draggingKey == rowKey) {
                                                draggingKey = null
                                                dragOffsetY = 0f
                                            }
                                        }
                                    }
                                },
                            onPlay = {
                                viewModel.playUnifiedAt(idx)
                                if (entry is UnifiedSearchEntry.Video) {
                                    showQueueView = false
                                }
                            },
                            onRemove = { viewModel.removeQueueItem(idx) },
                            modifier = Modifier
                                .zIndex(if (isDragging) 2f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = if (isDragging) 1.02f else 1f
                                    scaleY = if (isDragging) 1.02f else 1f
                                }
                        )
                    }
                }
            } else if (state.hasActivePlayer) {
                if (!showLiveVideo) {
                    Spacer(Modifier.weight(0.4f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val art = state.unifiedArtworkUrl
                        if (!art.isNullOrBlank()) {
                            AsyncImage(
                                model = art,
                                contentDescription = state.unifiedTitle,
                                modifier = Modifier
                                    .size(236.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(1.dp, LowkeyLine, RoundedCornerShape(18.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            SunriseArtBox(
                                caption = state.unifiedProvider.ifBlank { "LOWKEY AUDIO" },
                                boxSize = 236.dp
                            )
                        }
                    }
                    Spacer(Modifier.weight(0.6f))
                } else {
                    Spacer(Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "NOW PLAYING · ${state.unifiedProvider.uppercase()}",
                            color = LowkeyLime,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = state.unifiedTitle,
                            color = overlayInk,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.unifiedArtist,
                            color = overlayMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isYouTube && currentAudio != null && !currentAudio.isLive) {
                        val saved = state.offlineTracks.any { it.id == currentAudio.id }
                        val downloading = state.isDownloadingId(currentAudio.id)
                        Surface(
                            shape = CircleShape,
                            color = LowkeyCard,
                            border = BorderStroke(1.dp, if (saved) LowkeyLime else LowkeyLine),
                            modifier = Modifier
                                .size(40.dp)
                                .clickable(enabled = !saved && !downloading) { viewModel.downloadOffline(currentAudio) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (downloading) {
                                    CircularProgressIndicator(
                                        color = LowkeyLime,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (saved) Icons.Filled.DownloadDone else Icons.Filled.Download,
                                        contentDescription = "Save offline",
                                        tint = if (saved) LowkeyLime else overlayInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                val trackColors = SliderDefaults.colors(
                    thumbColor = LowkeyLime,
                    activeTrackColor = LowkeyLime,
                    inactiveTrackColor = if (showLiveVideo) Color(0x44FFFFFF) else LowkeyCard
                )
                ExpandedSeekSlider(
                    isYouTube = isYouTube,
                    progressState = viewModel.progressState,
                    overlayMuted = overlayMuted,
                    trackColors = trackColors,
                    onSeekTo = { viewModel.seekTo(it) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.toggleShuffle() }) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = if (state.shuffleEnabled) "Shuffle On" else "Shuffle Off",
                            tint = if (state.shuffleEnabled) LowkeyLime else overlayMuted
                        )
                    }
                    IconButton(onClick = { viewModel.skipPrevious() }) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = overlayInk, modifier = Modifier.size(32.dp))
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (showLiveVideo) Color(0xFFF2F1E9) else LowkeyPlayBg,
                        modifier = Modifier
                            .size(64.dp)
                            .clickable { viewModel.togglePlayPause() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.unifiedIsPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.unifiedIsPlaying) "Pause" else "Play",
                                tint = if (showLiveVideo) Color(0xFF191A17) else LowkeyPlayInk,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.skipNext() }) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = overlayInk, modifier = Modifier.size(32.dp))
                    }
                    IconButton(onClick = { viewModel.toggleRepeat() }) {
                        Icon(
                            imageVector = if (state.repeatMode == LowkeyRepeatMode.ONE) {
                                Icons.Filled.RepeatOne
                            } else {
                                Icons.Filled.Repeat
                            },
                            contentDescription = when (state.repeatMode) {
                                LowkeyRepeatMode.OFF -> "Repeat Off (stops after song)"
                                LowkeyRepeatMode.ALL -> "Repeat Whole Playlist"
                                LowkeyRepeatMode.ONE -> "Repeat Same Song"
                            },
                            tint = if (state.repeatMode != LowkeyRepeatMode.OFF) LowkeyLime else overlayMuted
                        )
                    }
                }
                var isDraggingVolume by remember { mutableStateOf(false) }
                var dragVolume by remember { mutableFloatStateOf(state.volume) }
                val displayedVolume = if (isDraggingVolume) dragVolume else state.volume
                val volumePercent = (displayedVolume * 100f).roundToInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { viewModel.toggleMute() }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (displayedVolume <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute volume",
                            tint = if (displayedVolume <= 0.01f) Color(0xFFE2877E) else overlayMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Slider(
                        value = displayedVolume,
                        onValueChange = { next ->
                            isDraggingVolume = true
                            dragVolume = next
                            viewModel.setVolume(next, persist = false)
                        },
                        onValueChangeFinished = {
                            viewModel.setVolume(dragVolume, persist = true)
                            isDraggingVolume = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = trackColors,
                        thumb = {
                            Box(
                                modifier = Modifier.size(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clip(CircleShape)
                                        .background(LowkeyLime)
                                )
                            }
                        },
                        track = { sliderState ->
                            SliderDefaults.Track(
                                sliderState = sliderState,
                                colors = trackColors,
                                enabled = true,
                                thumbTrackGapSize = 0.dp,
                                drawStopIndicator = null,
                                modifier = Modifier.height(4.dp)
                            )
                        }
                    )
                    Text(
                        text = "$volumePercent%",
                        color = overlayMuted,
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(44.dp)
                    )
                }
            }
        }
        }
    }

    if (showRenameQueueDialog) {
        var nextName by remember(state.activePlaylistName, showRenameQueueDialog) {
            mutableStateOf(state.activePlaylistName)
        }
        AlertDialog(
            onDismissRequest = { showRenameQueueDialog = false },
            containerColor = LowkeySurface,
            titleContentColor = LowkeyText,
            textContentColor = LowkeyMuted,
            title = { Text("Rename Queue", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = nextName,
                    onValueChange = { if (it.length <= 40) nextName = it },
                    label = { Text("Queue name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                val canSave = nextName.trim().isNotEmpty()
                TextButton(
                    onClick = {
                        viewModel.renameActiveQueue(nextName)
                        showRenameQueueDialog = false
                    },
                    enabled = canSave
                ) {
                    Text(
                        text = "Save",
                        color = if (canSave) LowkeyLime else LowkeyMuted,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameQueueDialog = false }) {
                    Text("Cancel", color = LowkeyMuted)
                }
            }
        )
    }

    if (showAddToQueueDialog) {
        var query by remember(showAddToQueueDialog) { mutableStateOf(state.searchQuery) }
        AlertDialog(
            onDismissRequest = { showAddToQueueDialog = false },
            containerColor = LowkeySurface,
            titleContentColor = LowkeyText,
            textContentColor = LowkeyMuted,
            title = { Text("Add Song to Queue", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { next ->
                            query = next
                            viewModel.searchAll(next)
                        },
                        placeholder = { Text("Search track or artist...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.searching) {
                        LinearProgressIndicator(
                            color = LowkeyLime,
                            trackColor = LowkeyCard,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val queuedKeys = remember(state.queue) { state.queue.map { it.keyId }.toSet() }
                    val suggestions = state.unifiedSearchResults.take(8)
                    if (suggestions.isEmpty() && !state.searching) {
                        Text(
                            text = if (query.trim().length < 2) "Type at least 2 characters to search." else "No matching tracks found.",
                            color = LowkeyMuted,
                            fontSize = 12.sp
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(suggestions, key = { idx, item -> "add:$idx:${item.keyId}" }) { _, entry ->
                                val alreadyInQueue = entry.keyId in queuedKeys
                                val title = when (entry) {
                                    is UnifiedSearchEntry.Audio -> entry.track.title
                                    is UnifiedSearchEntry.Video -> entry.video.title
                                }
                                val artist = when (entry) {
                                    is UnifiedSearchEntry.Audio -> "${entry.track.artist} · ${entry.track.provider}"
                                    is UnifiedSearchEntry.Video -> "${entry.video.channelTitle} · ${entry.video.duration}"
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (alreadyInQueue) LowkeyLime.copy(alpha = 0.12f) else LowkeyCard,
                                    border = BorderStroke(1.dp, if (alreadyInQueue) LowkeyLime.copy(alpha = 0.45f) else LowkeyLine),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !alreadyInQueue) { viewModel.addUnifiedToQueue(entry) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = title,
                                                color = if (alreadyInQueue) LowkeyLime else LowkeyText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = artist,
                                                color = LowkeyMuted,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = if (alreadyInQueue) Icons.Filled.Check else Icons.Filled.Add,
                                            contentDescription = if (alreadyInQueue) "$title already in queue" else "Add $title to queue",
                                            tint = LowkeyLime,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddToQueueDialog = false }) {
                    Text("Done", color = LowkeyLime, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun EditableQueueEntryRow(
    entry: UnifiedSearchEntry,
    positionNumber: Int,
    isActive: Boolean,
    isDragging: Boolean,
    dragHandleModifier: Modifier,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title: String
    val subtitle: String
    val badgeText: String
    val artUrl: String?
    val isRestricted: Boolean
    when (entry) {
        is UnifiedSearchEntry.Video -> {
            title = entry.video.title
            subtitle = "${entry.video.channelTitle} · ${entry.video.duration}"
            badgeText = if (entry.video.isEmbedRestricted) "Shield Browser" else "YouTube"
            artUrl = entry.video.thumbnailUrl
            isRestricted = entry.video.isEmbedRestricted
        }
        is UnifiedSearchEntry.Audio -> {
            title = entry.track.title
            subtitle = entry.track.artist
            badgeText = entry.track.provider
            artUrl = entry.track.artworkUrl
            isRestricted = false
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = when {
            isDragging -> LowkeyCard
            isActive -> LowkeyLime.copy(alpha = 0.14f)
            else -> LowkeySurface
        },
        border = BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = when {
                isDragging -> LowkeyLime
                isActive -> LowkeyLime.copy(alpha = 0.50f)
                else -> LowkeyLine
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(dragHandleModifier),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.DragHandle,
                    contentDescription = "Drag to reorder track $positionNumber",
                    tint = if (isDragging) LowkeyLime else LowkeyMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 38.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(LowkeyCard),
                contentAlignment = Alignment.Center
            ) {
                if (!artUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artUrl,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = LowkeyLime,
                        modifier = Modifier.size(16.dp)
                    )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isActive) "Playing · $subtitle" else subtitle,
                        color = if (isActive) LowkeyLime.copy(alpha = 0.85f) else LowkeyMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LowkeyIce.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LowkeyIce.copy(alpha = 0.38f))
                    ) {
                        Text(
                            text = if (isRestricted) "Shield" else badgeText,
                            color = LowkeyIce,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove from queue",
                    tint = LowkeyMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpandedSeekSlider(
    isYouTube: Boolean,
    progressState: StateFlow<LowkeyViewModel.PlaybackProgress>,
    overlayMuted: Color,
    trackColors: androidx.compose.material3.SliderColors,
    onSeekTo: (Long) -> Unit
) {
    val progress by progressState.collectAsState()
    val pos = if (isYouTube) progress.youtubePositionMs else progress.audioPositionMs
    val durRaw = if (isYouTube) progress.youtubeDurationMs else progress.audioDurationMs
    val dur = durRaw.coerceAtLeast(1L)
    Column {
        Slider(
            value = (pos.toFloat() / dur).coerceIn(0f, 1f),
            enabled = durRaw > 0L,
            onValueChange = { fraction -> if (durRaw > 0L) onSeekTo((fraction * dur).toLong()) },
            colors = trackColors,
            thumb = {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(LowkeyLime)
                )
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    colors = trackColors,
                    enabled = durRaw > 0L,
                    thumbTrackGapSize = 0.dp,
                    drawStopIndicator = null,
                    modifier = Modifier.height(4.dp)
                )
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(formatPlaybackClock(pos), color = overlayMuted, fontSize = 11.sp)
            Text(formatPlaybackClock(durRaw), color = overlayMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun LowkeyTutorialOverlay(
    stepIndex: Int,
    onSelectStep: (Int) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val steps = AppTutorialCatalog.steps
    if (steps.isEmpty()) return
    val safeIndex = stepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[safeIndex]
    val isLastStep = safeIndex == steps.lastIndex
    val stepIcon = when (step.destination) {
        TutorialDestination.HOME -> Icons.Filled.Home
        TutorialDestination.SEARCH -> Icons.Filled.Search
        TutorialDestination.LIBRARY -> Icons.Filled.LibraryMusic
        TutorialDestination.LOCAL -> Icons.Filled.MusicNote
        TutorialDestination.PLAYER -> Icons.Filled.PlayArrow
        TutorialDestination.SETTINGS -> Icons.Filled.Shield
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = {})
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = LowkeySurface,
            border = BorderStroke(1.dp, LowkeyLine),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LowkeyLime.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LowkeyLime.copy(alpha = 0.40f))
                    ) {
                        Text(
                            text = "STEP ${safeIndex + 1} / ${steps.size} · ${step.destination.badgeLabel}",
                            color = LowkeyLime,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    TextButton(
                        onClick = onSkip,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Skip",
                            color = LowkeyIce,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LowkeyLime.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, LowkeyLime.copy(alpha = 0.45f)),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = stepIcon,
                                contentDescription = null,
                                tint = LowkeyLime,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = step.title,
                            color = LowkeyText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = step.subtitle,
                            color = LowkeyMuted,
                            fontSize = 12.sp
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LowkeyCard,
                    border = BorderStroke(1.dp, LowkeyLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        step.highlights.forEach { tip ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = LowkeyLime,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(15.dp)
                                )
                                Text(
                                    text = tip,
                                    color = LowkeyText,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    steps.forEachIndexed { idx, _ ->
                        val active = idx == safeIndex
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(7.dp)
                                .width(if (active) 22.dp else 7.dp)
                                .clip(CircleShape)
                                .background(if (active) LowkeyLime else LowkeyLine)
                                .clickable { onSelectStep(idx) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (safeIndex > 0) {
                        OutlinedButton(
                            onClick = onBack,
                            border = BorderStroke(1.dp, LowkeyLine)
                        ) {
                            Text("Back", color = LowkeyText, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onSkip,
                            border = BorderStroke(1.dp, LowkeyLine)
                        ) {
                            Text("Explore Now", color = LowkeyMuted, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Button(
                        onClick = onNext,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LowkeyLime,
                            contentColor = LowkeyOnAccent
                        )
                    ) {
                        Text(
                            text = if (isLastStep) "Start Exploring" else "Next",
                            fontWeight = FontWeight.Bold
                        )
                        if (!isLastStep) {
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
