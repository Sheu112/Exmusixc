package app.vertune.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vertune.desktop.data.Library
import app.vertune.desktop.data.Settings
import app.vertune.desktop.data.Track
import app.vertune.desktop.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/*
 * Dusk's local home sections (the phone's HomeSections.kt): Speed dial, a shuffled grid of songs
 * you play, and Keep listening, your recent songs as big cards. Both come from the library, so they
 * show up even when YouTube Music can't be reached.
 */

private const val SPEED_DIAL_SIZE = 20

/** Changes once per launch, like the phone's home/sessionSeed: Speed dial reshuffles each time Dusk opens. */
private val sessionSeed = Random.nextInt(1, Int.MAX_VALUE)

class LocalHome(val speedDial: List<Track>, val keepListening: List<Track>)

@Composable
fun rememberLocalHome(): LocalHome {
    val version by Library.version.collectAsState()
    val hideExplicit by Settings.hideExplicit.flow.collectAsState()
    val home by produceState(LocalHome(emptyList(), emptyList()), version, hideExplicit) {
        value = withContext(Dispatchers.IO) {
            val top = runCatching { Library.top(60) }.getOrDefault(emptyList()).map { it.track }
            val recent = runCatching { Library.history(60) }.getOrDefault(emptyList())
            fun List<Track>.visible() = filterNot { hideExplicit && it.explicit }.distinctBy { it.id }
            LocalHome(
                speedDial = (top + recent).visible().shuffled(Random(sessionSeed + 1)).take(SPEED_DIAL_SIZE),
                keepListening = recent.visible().take(12)
            )
        }
    }
    return home
}

@Composable
fun SpeedDialSection(songs: List<Track>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val palette = LocalPalette.current
    val current by PlayerController.current.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    // The phone shows 3 or 4 columns; a Mac window has room for more, so as many ~150dp tiles as fit.
    val columns = (maxWidth / 150.dp).toInt().coerceIn(3, 8)
    val rows = songs.chunked(columns).take(3)

    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp)
        ) {
            BasicText(str("speed_dial", "Speed dial"), style = Type.m.semiBold.color(palette.text), modifier = Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(Dimens.thumbnailShape)
                    .background(palette.background1)
                    .clickable { PlayerController.play(songs, songs.indices.random()) }
            ) { AppIcon("dice", palette.textSecondary, size = 18.dp) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until columns) {
                        val track = row.getOrNull(c)
                        if (track == null) Spacer(Modifier.weight(1f)) else Box(Modifier.weight(1f).aspectRatio(1f)) {
                            SpeedDialTile(track, isCurrent = playing && current?.id == track.id) {
                                PlayerController.play(songs, r * columns + c)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialTile(track: Track, isCurrent: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .clip(Dimens.thumbnailShape)
            .background(palette.background1)
            .clickable(onClick = onClick)
    ) {
        Thumbnail(track.thumbnailSized(300), androidx.compose.ui.unit.Dp.Unspecified, Dimens.thumbnailShape, Modifier.fillMaxSize(), fallback = track.thumbnailFallback())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        if (isCurrent) Color.Black.copy(alpha = 0.45f) else Color.Transparent,
                        Color.Black.copy(alpha = if (isCurrent) 0.65f else 0.55f),
                        Color.Black.copy(alpha = 0.9f)
                    )
                )
            )
        )
        if (isCurrent) Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(8.dp).clip(Dimens.thumbnailShape).background(palette.accent)
        )
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)) {
            BasicText(
                track.title,
                style = Type.xs.semiBold.color(if (isCurrent) palette.accent else Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            track.artists?.takeIf { it.isNotBlank() }?.let {
                BasicText(it, style = Type.xxs.color(Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The phone's "Keep listening": recent songs as large cards with a Play all button. */
@Composable
fun KeepListeningSection(songs: List<Track>, nav: Navigator) {
    val palette = LocalPalette.current
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 8.dp)
        ) {
            BasicText(str("keep_listening", "Keep listening"), style = Type.m.semiBold.color(palette.text), modifier = Modifier.weight(1f))
            SecondaryTextButton(str("play", "Play"), { PlayerController.play(songs) })
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
        ) {
            itemsIndexed(songs, key = { _, t -> t.id }) { i, track ->
                Column(
                    Modifier
                        .width(168.dp)
                        .clip(Dimens.thumbnailShape)
                        .hoverHighlight(Dimens.thumbnailShape)
                        .clickable { PlayerController.play(songs, i) }
                        .padding(6.dp)
                ) {
                    Thumbnail(track.thumbnailSized(400), 156.dp, Dimens.thumbnailShape, fallback = track.thumbnailFallback())
                    BasicText(
                        track.title,
                        style = Type.xs.semiBold.color(palette.text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    BasicText(
                        track.artists.orEmpty(),
                        style = Type.xxs.color(palette.textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
