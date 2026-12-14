package com.onel.bazooka.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.onel.bazooka.bazooka
import com.onel.bazooka.ui.bounceClick
import com.onel.bazooka.ui.entrance

/** The Series view has its own sort choices, remembered separately from the movies one. */
enum class SeriesSort(val label: String) {
    NAME("Name A to Z"),
    RECENT("Recently added"),
    EPISODES("Most episodes"),
    CONTINUE("Continue watching first"),
}

fun sortSeries(list: List<Series>, sort: SeriesSort, inProgress: (Series) -> Boolean): List<Series> = when (sort) {
    SeriesSort.NAME -> list.sortedBy { it.name.lowercase() }
    SeriesSort.RECENT -> list.sortedBy { it.recentRank }
    SeriesSort.EPISODES -> list.sortedByDescending { it.episodes.size }
    SeriesSort.CONTINUE -> list.sortedWith(compareByDescending<Series> { inProgress(it) }.thenBy { it.name.lowercase() })
}

private fun episodeLabel(e: Episode) = "S%02dE%02d".format(e.season, e.episode)

/** The episode to play next: the one you stopped in, else the first unwatched, else the first. */
private fun nextEpisode(series: Series, isInProgress: (Episode) -> Boolean, isWatched: (Episode) -> Boolean): Episode =
    series.ordered.firstOrNull(isInProgress) ?: series.ordered.firstOrNull { !isWatched(it) } ?: series.ordered.first()

/** A show in the grid: a thumbnail, its name, and how much of it you've watched. */
@Composable
fun SeriesCard(series: Series, modifier: Modifier, onClick: () -> Unit) {
    val resume = LocalContext.current.bazooka.resume
    val watched = series.episodes.count { resume.isWatched(it.video.uri) }
    val cover = nextEpisode(series, { resume.progress(it.video.uri) != null }, { resume.isWatched(it.video.uri) })
    Box(
        modifier
            .aspectRatio(16f / 11f)
            .bounceClick(onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = cover.video.uri, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)), startY = 80f)))
        Text(
            "$watched/${series.episodes.size}",
            style = MaterialTheme.typography.labelSmall, color = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 12.dp)) {
            Text(
                series.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
            )
            val seasons = series.seasons.size
            Text(
                "$seasons season${if (seasons == 1) "" else "s"} · ${series.episodes.size} episodes",
                color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall
            )
        }
        LinearProgressIndicator(
            progress = { watched.toFloat() / series.episodes.size.coerceAtLeast(1) },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
            trackColor = Color.White.copy(alpha = 0.2f),
        )
    }
}

/** One show opened up: seasons across the top, episodes below, and a button to carry on where you were. */
@Composable
fun SeriesDetail(series: Series, onBack: () -> Unit, onPlay: (Video) -> Unit) {
    val resume = LocalContext.current.bazooka.resume
    // bumped when you tick an episode, so the list redraws
    var refresh by remember { mutableIntStateOf(0) }
    var season by rememberSaveable(series.name) { mutableIntStateOf(series.seasons.first()) }
    @Suppress("UNUSED_EXPRESSION") refresh

    val watched = series.episodes.count { resume.isWatched(it.video.uri) }
    val next = nextEpisode(series, { resume.progress(it.video.uri) != null }, { resume.isWatched(it.video.uri) })
    val nextStarted = resume.progress(next.video.uri) != null

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(series.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${series.seasons.size} season${if (series.seasons.size == 1) "" else "s"} · $watched of ${series.episodes.size} watched",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = { onPlay(next.video) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(20.dp))
            Text(
                "  " + when {
                    watched == series.episodes.size -> "Watch again · ${episodeLabel(next)}"
                    nextStarted -> "Continue ${episodeLabel(next)}"
                    watched == 0 -> "Start ${episodeLabel(next)}"
                    else -> "Next up ${episodeLabel(next)}"
                }
            )
        }

        if (series.seasons.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                series.seasons.forEach { s ->
                    FilterChip(selected = s == season, onClick = { season = s }, label = { Text("Season $s") })
                }
            }
        }

        val episodes = series.episodesOf(season)
        val listState = rememberSaveable(series.name, season, saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
            androidx.compose.foundation.lazy.LazyListState()
        }
        LazyColumn(
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(episodes, key = { _, e -> e.video.uri.toString() }) { index, e ->
                @Suppress("UNUSED_VARIABLE") val tick = refresh   // read here so a tick redraws this row
                val isWatched = resume.isWatched(e.video.uri)
                val progress = resume.progress(e.video.uri)
                Row(
                    Modifier.fillMaxWidth()
                        .entrance(index)
                        .bounceClick { onPlay(e.video) }
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
                        AsyncImage(model = e.video.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (progress != null) LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                            trackColor = Color.White.copy(alpha = 0.2f)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Episode ${e.episode}", style = MaterialTheme.typography.titleSmall,
                            color = if (isWatched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                        Text(e.video.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        Text(
                            formatDuration(e.video.durationMs), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { resume.setWatched(e.video.uri, !isWatched); refresh++ }) {
                        Icon(
                            if (isWatched) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            if (isWatched) "Mark as not watched" else "Mark as watched",
                            tint = if (isWatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
