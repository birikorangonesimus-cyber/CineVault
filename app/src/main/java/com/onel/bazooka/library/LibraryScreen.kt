package com.onel.bazooka.library

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.onel.bazooka.bazooka
import com.onel.bazooka.settings.HapticEvent
import com.onel.bazooka.ui.SlashLoader
import com.onel.bazooka.ui.bounceClick
import com.onel.bazooka.ui.entrance

private val videoPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private enum class SortBy(val label: String) {
    NEWEST("Newest first"),
    NAME("Name A to Z"),
    LONGEST("Longest first"),
    BIGGEST("Biggest file first"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onPlay: (Uri, String) -> Unit) {
    val context = LocalContext.current
    val app = context.bazooka
    val view = LocalView.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, videoPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    var videos by remember { mutableStateOf(LibraryCache.videos) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(SortBy.entries.getOrElse(app.playerPrefs.librarySort) { SortBy.NEWEST }) }
    val gridState = rememberLazyGridState()
    val seriesGridState = rememberLazyGridState()
    var sortMenu by remember { mutableStateOf(false) }

    // pull down to rescan: new files show up without leaving the app
    var refreshTick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(granted, refreshTick) {
        if (granted) {
            refreshing = refreshTick > 0
            val fresh = runCatching { loadLocalVideos(context) }.getOrNull()
            if (fresh != null) {
                LibraryCache.videos = fresh
                videos = fresh
            }
            refreshing = false
        } else launcher.launch(videoPermission)
    }

    fun play(video: Video) {
        app.haptics.perform(view, HapticEvent.TAP)
        onPlay(video.uri, video.title)
    }

    val list = videos
    // shows (S01E02-style file names) are pulled out into their own Series view
    val grouped = remember(list) { list?.let { groupSeries(it) } }
    var libView by remember { mutableIntStateOf(app.playerPrefs.libraryView) }
    var seriesSort by remember { mutableStateOf(SeriesSort.entries.getOrElse(app.playerPrefs.seriesSort) { SeriesSort.NAME }) }
    var openSeries by rememberSaveable { mutableStateOf<String?>(null) }
    val hasSeries = grouped != null && grouped.series.isNotEmpty()
    val showingSeries = hasSeries && libView == 1

    val openShow = grouped?.series?.firstOrNull { it.key == openSeries }
    if (openShow != null) {
        BackHandler { openSeries = null }
        SeriesDetail(openShow, onBack = { openSeries = null }, onPlay = { play(it) })
        return
    }

    Column(Modifier.fillMaxSize()) {
        // ---- header: title, search and sort ----
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.headlineMedium)
                if (list != null && list.isNotEmpty()) {
                    Text(
                        "${list.size} videos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Search")
            }
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    // the Series view keeps its own sort choice, separate from the movies one
                    if (showingSeries) SeriesSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    fontWeight = if (option == seriesSort) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == seriesSort) MaterialTheme.colorScheme.primary else Color.Unspecified
                                )
                            },
                            onClick = { seriesSort = option; app.playerPrefs.seriesSort = option.ordinal; sortMenu = false }
                        )
                    } else SortBy.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    fontWeight = if (option == sort) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == sort) MaterialTheme.colorScheme.primary else Color.Unspecified
                                )
                            },
                            onClick = { sort = option; app.playerPrefs.librarySort = option.ordinal; sortMenu = false }
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            searching,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                singleLine = true, placeholder = { Text("Search your videos") },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        if (hasSeries) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showingSeries,
                    onClick = { libView = 0; app.playerPrefs.libraryView = 0 },
                    label = { Text("Movies") }
                )
                FilterChip(
                    selected = showingSeries,
                    onClick = { libView = 1; app.playerPrefs.libraryView = 1 },
                    label = { Text("Series (${grouped?.series?.size ?: 0})") }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refreshTick++ },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
        when {
            !granted -> EmptyState(Icons.Filled.VideoLibrary, "Let CineVault see your videos",
                "It only reads the list of videos on this phone to show them here. Nothing is uploaded.") {
                Button(onClick = { launcher.launch(videoPermission) }) { Text("Allow access") }
            }
            list == null -> EmptyState(null, "", "") { SlashLoader() }
            list.isEmpty() -> EmptyState(Icons.Filled.VideoLibrary, "No videos yet",
                "Videos on this phone will show up here. You can also open movies from a computer on the Network tab.") {}
            else -> {
                // when shows exist, the Movies view leaves their episodes out
                val movieBase = grouped?.movies ?: list
                val filtered = remember(movieBase, query, sort) {
                    val base = if (query.isBlank()) movieBase else movieBase.filter { it.title.contains(query.trim(), ignoreCase = true) }
                    when (sort) {
                        SortBy.NEWEST -> base
                        SortBy.NAME -> base.sortedBy { it.title.lowercase() }
                        SortBy.LONGEST -> base.sortedByDescending { it.durationMs }
                        SortBy.BIGGEST -> base.sortedByDescending { it.sizeBytes }
                    }
                }
                val browsing = query.isBlank()
                val inProgress = list.filter { app.resume.progress(it.uri) != null }
                val featured = if (browsing) inProgress.firstOrNull() ?: movieBase.firstOrNull() else null

                if (showingSeries) {
                    val shownSeries = remember(grouped, query, seriesSort) {
                        val all = grouped?.series.orEmpty()
                        val matching = if (query.isBlank()) all else all.filter { s ->
                            s.name.contains(query.trim(), ignoreCase = true)
                        }
                        sortSeries(matching, seriesSort) { s -> s.episodes.any { app.resume.progress(it.video.uri) != null } }
                    }
                    if (shownSeries.isEmpty()) {
                        EmptyState(Icons.Filled.SearchOff, "No series match", "No show has \"${query.trim()}\" in its name.") {}
                    } else LazyVerticalGrid(
                        state = seriesGridState,
                        columns = GridCells.Adaptive(160.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(shownSeries, key = { _, s -> s.key }) { index, show ->
                            SeriesCard(show, Modifier.entrance(index)) { openSeries = show.key }
                        }
                    }
                } else if (filtered.isEmpty()) {
                    if (query.isBlank()) EmptyState(Icons.Filled.VideoLibrary, "No standalone movies",
                        "Everything here is part of a series. Switch to Series to see it.") {}
                    else EmptyState(Icons.Filled.SearchOff, "Nothing matches", "No video has \"${query.trim()}\" in its name.") {}
                } else LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (featured != null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            FeaturedCard(featured, app.resume.progress(featured.uri), app.resume.position(featured.uri)) { play(featured) }
                        }
                    }
                    if (browsing && inProgress.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                SectionLabel("Continue watching")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(inProgress, key = { "c" + it.uri }) { video ->
                                        PosterCard(video, app.resume.progress(video.uri), Modifier.width(220.dp)) { play(video) }
                                    }
                                }
                            }
                        }
                    }
                    if (browsing && sort == SortBy.NEWEST && movieBase.size > 6) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                SectionLabel("Recently added")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(movieBase.take(8), key = { "r" + it.uri }) { video ->
                                        PosterCard(video, app.resume.progress(video.uri), Modifier.width(220.dp)) { play(video) }
                                    }
                                }
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionLabel(if (browsing) "All videos" else "Results (${filtered.size})")
                    }
                    itemsIndexed(filtered, key = { _, v -> v.uri.toString() }) { index, video ->
                        PosterCard(video, app.resume.progress(video.uri), Modifier.entrance(index)) { play(video) }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SectionLabel(text: String) = Text(
    text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)
)

/** The big card at the top: what you were watching, or your newest video. */
@Composable
private fun FeaturedCard(video: Video, progress: Float?, positionMs: Long, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .bounceClick(onClick)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = video.uri, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)), startY = 120f)
            )
        )
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (progress != null) "CONTINUE WATCHING" else "LATEST",
                style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f),
                letterSpacing = 2.sp
            )
            Text(
                video.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            Text(
                if (progress != null) "${formatDuration(positionMs)} of ${formatDuration(video.durationMs)}"
                else formatDuration(video.durationMs),
                color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd).padding(18.dp)
                .size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, "Play", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                trackColor = Color.White.copy(alpha = 0.2f),
            )
        }
    }
}

/** A thumbnail with the title laid over a soft dark fade, so no text hangs below. */
@Composable
private fun PosterCard(video: Video, progress: Float?, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .aspectRatio(16f / 11f)
            .bounceClick(onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = video.uri, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)), startY = 90f)
            )
        )
        Text(
            formatDuration(video.durationMs),
            style = MaterialTheme.typography.labelSmall, color = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd).padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Text(
            video.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 12.dp)
        )
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                trackColor = Color.White.copy(alpha = 0.2f),
            )
        }
    }
}

@Composable
private fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    body: String,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Box(
                Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp)) }
        }
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium)
        if (body.isNotEmpty()) Text(
            body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        content()
    }
}
