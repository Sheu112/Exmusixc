package app.vertune.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import app.vertune.desktop.data.Library
import app.vertune.desktop.data.Settings
import app.vertune.desktop.data.Track
import app.vertune.desktop.player.AudioEffects
import app.vertune.desktop.player.LyricsLoader
import app.vertune.desktop.player.PlayerController
import app.exmusic.providers.wordsync.WordLyrics
import kotlinx.coroutines.delay

/**
 * The phone's full player (Player.kt and Controls.kt), laid out like the phone in landscape:
 * big cover on the left (click it for lyrics), title and controls on the right in the "New" or
 * "Classic" layout, and the phone's bottom bar with the loop button, the queue and the menu.
 */
@Composable
fun NowPlaying(nav: Navigator) {
    CompositionLocalProvider(LocalPalette provides LocalPalette.current.forPlayer()) {
        NowPlayingContent(nav)
    }
}

@Composable
private fun NowPlayingContent(nav: Navigator) {
    val palette = LocalPalette.current
    val track by PlayerController.current.collectAsState()
    val repeat by PlayerController.repeat.collectAsState()
    val layout by Settings.playerLayout.flow.collectAsState()
    val t = track ?: return
    val aurora = auroraEnabled()

    Box(Modifier.fillMaxSize()) {
    // Dusk's aurora: the album art's colours drifting behind the whole player.
    if (aurora) AuroraBackground(t.thumbnailSized(200), palette.background1)
    else Box(Modifier.fillMaxSize().background(palette.background1))
    Column(
        Modifier
            .fillMaxSize()
            // Swallow clicks so they don't reach the page underneath.
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                AppIconButton(
                    "chevron_down", palette.text, { nav.showPlayer = false },
                    Modifier.padding(start = 16.dp, top = TITLE_BAR_HEIGHT + 8.dp)
                )
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 48.dp, vertical = 24.dp)) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        CoverWithLyrics(t, minOf(maxWidth, maxHeight, 640.dp), nav)
                    }
                    Spacer(Modifier.width(48.dp))
                    Box(Modifier.weight(1f).fillMaxHeight().widthIn(max = 560.dp), contentAlignment = Alignment.Center) {
                        when (layout) {
                            Settings.PlayerLayout.New -> ModernControls(t, nav)
                            Settings.PlayerLayout.Classic -> ClassicControls(t, nav)
                        }
                    }
                }
            }
            if (nav.showQueue) QueuePanel(nav)
        }

        // Dusk's bar under the player: lyrics and looping the song, the queue, more options.
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(if (aurora) Color.Transparent else palette.background2)
                .padding(horizontal = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                AppIconButton("lyrics", palette.text, { nav.showLyrics = true }, size = 20.dp)
                if (layout == Settings.PlayerLayout.New) AppIconButton(
                    "infinite",
                    if (repeat == PlayerController.Repeat.One) palette.text else palette.textDisabled,
                    { PlayerController.setTrackLoop(repeat != PlayerController.Repeat.One) },
                    size = 20.dp
                )
            }
            AppIconButton(
                if (nav.showQueue) "chevron_down" else "chevron_up",
                palette.text,
                { nav.showQueue = !nav.showQueue },
                Modifier.align(Alignment.Center),
                size = 18.dp
            )
            PlayerMenuButton(t, nav, Modifier.align(Alignment.CenterEnd))
        }
    }
    AnimatedVisibility(nav.showLyrics, enter = fadeIn(), exit = fadeOut()) { FullscreenLyrics(t, nav) }
    }
}

// ---------------------------------------------------------------- Full-screen lyrics

/**
 * Dusk's full-screen lyrics (the phone's LyricsDialog): the song at the top, the lyrics big and
 * left-aligned over the aurora, and the seek bar and controls underneath. Esc or the arrow closes it.
 */
@Composable
private fun FullscreenLyrics(t: Track, nav: Navigator) {
    val palette = LocalPalette.current
    val playing by PlayerController.isPlaying.collectAsState()
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {}) {
        if (auroraEnabled()) AuroraBackground(t.thumbnailSized(200), palette.background0)
        else Box(Modifier.fillMaxSize().background(palette.background0))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 40.dp, end = 24.dp, top = TITLE_BAR_HEIGHT + 16.dp, bottom = 8.dp)
            ) {
                Thumbnail(t.thumbnailSized(200), 56.dp, RoundedCornerShape(10.dp), fallback = t.thumbnailFallback())
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(t.title, style = Type.m.bold.color(Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(
                        t.artists.orEmpty(),
                        style = Type.s.medium.color(Color.White.copy(alpha = 0.7f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                AppIconButton("chevron_down", Color.White, { nav.showLyrics = false }, size = 22.dp)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { LyricsOverlay(t, fullScreen = true) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp).padding(bottom = 20.dp)
            ) {
                Box(Modifier.widthIn(max = 720.dp)) {
                    CompositionLocalProvider(LocalPalette provides palette.copy(text = Color.White, background2 = Color.White.copy(alpha = 0.2f))) {
                        PlayerSeekBar()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    AppIconButton("play_skip_back", Color.White, { PlayerController.previous() }, size = 26.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { PlayerController.togglePlay() }
                    ) {
                        AppIcon(if (playing) "pause" else "play", Color.White, size = 28.dp)
                    }
                    AppIconButton("play_skip_forward", Color.White, { PlayerController.next() }, size = 26.dp)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Title and artist

@Composable
private fun MediaInfo(t: Track, nav: Navigator) {
    val palette = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(t.title, transitionSpec = { fadeIn() togetherWith fadeOut() }) { title ->
            BasicText(
                title,
                style = Type.l.bold.color(palette.text).copy(textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = t.albumId != null) {
                    t.albumId?.let { nav.showPlayer = false; nav.go(Screen.Album(it)) }
                }
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                t.artists.orEmpty(),
                style = Type.s.bold.color(palette.textSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clickable(enabled = t.artistId != null) {
                    t.artistId?.let { nav.showPlayer = false; nav.go(Screen.Artist(it)) }
                }
            )
            if (t.explicit) {
                Spacer(Modifier.width(4.dp))
                AppIcon("explicit", palette.text, size = 15.dp)
            }
        }
        val error by PlayerController.error.collectAsState()
        error?.let {
            Spacer(Modifier.height(4.dp))
            BasicText(it, style = Type.xs.medium.color(palette.red), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- Controls

@Composable
private fun playRadius(): Dp {
    val playing by PlayerController.isPlaying.collectAsState()
    return animateDpAsState(if (playing) 16.dp else 32.dp, tween(100, easing = LinearEasing)).value
}

@Composable
private fun PlayerSeekBar() {
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    SeekBar(
        position = position,
        duration = duration,
        onSeek = { PlayerController.seekTo(it) },
        isActive = playing,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ModernControls(t: Track, nav: Navigator) {
    val showLike by Settings.showLike.flow.collectAsState()
    val radius = playRadius()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
        MediaInfo(t, nav)
        Spacer(Modifier.height(32.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (showLike) 4.dp else 8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (showLike) SkipButton("play_skip_back", PlayerController::previous, -PRESS_OFFSET)
            PlayButton(radius, Modifier.height(CONTROL_HEIGHT).weight(if (showLike) 3f else 4f))
            SkipButton("play_skip_forward", PlayerController::next, PRESS_OFFSET)
        }
        Spacer(Modifier.height(24.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (showLike) {
                val liked = rememberLiked(t.id)
                BigIconButton(if (liked) "heart" else "heart_outline", { Library.setLiked(t, !liked) }, Modifier.weight(1f))
            } else SkipButton("play_skip_back", PlayerController::previous, -PRESS_OFFSET)
            Column(Modifier.weight(4f)) { PlayerSeekBar() }
        }
    }
}

@Composable
private fun ClassicControls(t: Track, nav: Navigator) {
    val palette = LocalPalette.current
    val repeat by PlayerController.repeat.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val loading by PlayerController.isLoading.collectAsState()
    val radius = playRadius()
    val liked = rememberLiked(t.id)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
        MediaInfo(t, nav)
        Spacer(Modifier.height(32.dp))
        PlayerSeekBar()
        Spacer(Modifier.height(32.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AppIconButton(if (liked) "heart" else "heart_outline", if (palette.isDefault) palette.red else palette.accent, { Library.setLiked(t, !liked) })
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AppIconButton("play_skip_back", palette.text, PlayerController::previous)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(radius))
                    .clickable { PlayerController.togglePlay() }
                    .background(palette.background2)
                    .size(64.dp)
            ) {
                if (loading) CircularProgressIndicator(color = palette.text, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                else AppIcon(if (playing) "pause" else "play", palette.text, size = 32.dp)
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AppIconButton("play_skip_forward", palette.text, PlayerController::next)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AppIconButton(
                    "infinite",
                    if (repeat == PlayerController.Repeat.One) palette.text else palette.textDisabled,
                    { PlayerController.setTrackLoop(repeat != PlayerController.Repeat.One) }
                )
            }
        }
    }
}

@Composable
private fun PlayButton(radius: Dp, modifier: Modifier) {
    val palette = LocalPalette.current
    val playing by PlayerController.isPlaying.collectAsState()
    val loading by PlayerController.isLoading.collectAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .clickable { PlayerController.togglePlay() }
            .background(palette.accent)
    ) {
        if (loading) CircularProgressIndicator(color = palette.onAccent, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        else AppIcon(if (playing) "pause" else "play", palette.onAccent, size = 32.dp)
    }
}

/** The phone's skip buttons nudge sideways while pressed. */
@Composable
private fun RowScope.SkipButton(icon: String, onClick: () -> Unit, pressOffset: Dp) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val offset by animateDpAsState(if (pressed) pressOffset else 0.dp)
    BigIconButton(
        icon,
        null,
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(32.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .offset { IntOffset(offset.roundToPx(), 0) }
    )
}

@Composable
private fun BigIconButton(icon: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(32.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .background(palette.background2)
            .height(CONTROL_HEIGHT)
    ) {
        AppIcon(icon, palette.text, size = 24.dp)
    }
}

// ---------------------------------------------------------------- Cover and lyrics

@Composable
private fun CoverWithLyrics(t: Track, size: Dp, nav: Navigator) {
    // Like Dusk on the phone: clicking the cover opens the full-screen lyrics.
    Box(
        Modifier
            .size(size)
            .clip(Dimens.thumbnailShape)
            .clickable(remember { MutableInteractionSource() }, indication = null) { nav.showLyrics = true }
    ) {
        Thumbnail(t.thumbnailSized(1200), size, Dimens.thumbnailShape, fallback = t.thumbnailFallback())
    }
}

@Composable
private fun LyricsOverlay(t: Track, fullScreen: Boolean = false) {
    val palette = LocalPalette.current
    // Bumped after the menu changes this song's lyrics (provider, pick, edit, fetch again) to load them anew.
    var reload by remember(t.id) { mutableStateOf(0) }
    val lyrics by produceState<Library.SavedLyrics?>(null, t.id, reload) {
        value = null
        // Wait for the song's length, which helps find the right synced lyrics.
        var d = PlayerController.durationMs.value
        var waited = 0
        while (d <= 0 && waited < 50) { delay(100); waited++; d = PlayerController.durationMs.value }
        value = runCatching { LyricsLoader.load(t, d) }.getOrElse { Library.SavedLyrics("", "") }
    }
    val lines = remember(lyrics?.synced) { LyricsLoader.parseSynced(lyrics?.synced) }

    // Each song remembers word-by-word, line-by-line or unsynchronized (word-by-word until changed),
    // the same way the phone does.
    var chosenMode by remember(t.id, lyrics) { mutableStateOf(lyrics?.mode) }
    val mode = chosenMode ?: LYRICS_MODE_WORD
    val wordMode = mode == LYRICS_MODE_WORD
    val wantsSynced = mode != LYRICS_MODE_UNSYNCED
    val setMode: (Int) -> Unit = { newMode ->
        chosenMode = newMode
        runCatching { Library.saveLyricsMode(t.id, newMode) }
    }
    // This song's own start offset (the phone's "Set start offset"), on top of the one for all songs.
    var startTime by remember(t.id) { mutableStateOf(runCatching { Library.lyricsStart(t.id) }.getOrDefault(0L)) }

    // Word-by-word lyrics (NetEase, then QQ Music), looked up once per song after the rest.
    val wordText by produceState<String?>(null, t.id, lyrics, wantsSynced, wordMode) {
        val saved = lyrics ?: return@produceState
        value = saved.word
        if (saved.word == null && wantsSynced && wordMode) {
            value = runCatching { LyricsLoader.loadWord(t, PlayerController.durationMs.value) }.getOrNull()
        }
    }
    val words = remember(wordText, wordMode) { if (wordMode) LyricsLoader.parseWord(wordText) else null }
    // Which site the word-by-word lyrics came from, for "Lyrics from …".
    val wordSource by produceState(lyrics?.wordSource, t.id, wordText) {
        if (!wordText.isNullOrBlank()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { Library.lyrics(t.id)?.wordSource }.getOrNull()
            } ?: value
        }
    }
    // A song with no timed lyrics at all shows the plain ones, unless synced was picked on purpose.
    val noTimedLyrics = lyrics != null && lines == null && wordText == ""
    val synced = wantsSynced && !(chosenMode == null && noTimedLyrics)
    val missing = lyrics != null && (if (synced) lines == null && words == null else lyrics?.fixed.isNullOrBlank())

    BoxWithConstraints(
        Modifier.fillMaxSize().let { if (fullScreen) it else it.background(Color.Black.copy(alpha = 0.75f)) },
        contentAlignment = Alignment.Center
    ) {
        val height = maxHeight
        when {
            lyrics == null -> Loading()
            missing -> BasicText(
                if (synced) str("synchronized_lyrics_not_available", "Synchronized lyrics are not available for this song")
                else str("lyrics_not_available", "Lyrics are not available for this song"),
                style = Type.xs.medium.color(Color.White).copy(textAlign = TextAlign.Center),
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(0.4f)).padding(8.dp)
            )
            fullScreen && synced && (words != null || lines != null) -> {
                val dusk = remember(words, lines) { words?.toDuskLines() ?: lines.orEmpty().toDuskLines() }
                val lead = lyricsLead(startTime)
                DuskLyricsList(
                    lines = dusk,
                    lead = lead,
                    wordSync = words != null,
                    onSeek = { PlayerController.seekTo((it - lead).coerceAtLeast(0L)) },
                    modifier = Modifier.fillMaxSize()
                )
            }
            synced && words != null -> WordSyncedLyrics(words, height, startTime)
            synced && lines != null -> SyncedLyrics(lines, height, startTime)
            fullScreen -> BasicText(
                lyrics?.fixed.orEmpty(),
                style = Type.xxl.bold.color(Color.White),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 32.dp, horizontal = 50.dp)
            )
            else -> BasicText(
                lyrics?.fixed.orEmpty(),
                style = lyricsText().color(Color.White).copy(textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = height / 4, horizontal = 32.dp)
            )
        }

        // Which provider these lyrics came from, like the phone's "Lyrics from …" line.
        val sourceLabel = when {
            missing -> null
            synced && words != null -> LyricsLoader.sourceLabel(wordSource)
            synced && lines != null -> LyricsLoader.sourceLabel(lyrics?.source)
            else -> null
        }
        if (sourceLabel != null) BasicText(
            "Lyrics from $sourceLabel",
            style = Type.xxs.medium.color(Color.White.copy(alpha = 0.6f)),
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = if (fullScreen) 50.dp else 16.dp, vertical = 14.dp)
        )

        // eXMusic's lyrics menu: the mode pills, Lyrics provider and Pick lyrics, then the actions.
        Box(Modifier.align(if (fullScreen) Alignment.TopEnd else Alignment.BottomEnd).padding(end = if (fullScreen) 20.dp else 0.dp)) {
            var menu by remember { mutableStateOf(false) }
            var dialog by remember { mutableStateOf<LyricsDialog?>(null) }
            val scope = rememberCoroutineScope()
            AppIconButton("ellipsis_horizontal", Color.White, { menu = true }, size = 20.dp)
            DarkMenu(menu, { menu = false }) {
                LyricsModePills(
                    current = when {
                        !synced -> LYRICS_MODE_UNSYNCED
                        wordMode -> LYRICS_MODE_WORD
                        else -> LYRICS_MODE_LINE
                    },
                    onPick = { menu = false; setMode(it) }
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.width(MENU_WIDTH).height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    val provider = LyricsLoader.providerOf(lyrics, synced && words != null)
                    MenuActionCard(
                        icon = "musical_notes",
                        title = "Lyrics provider",
                        subtitle = provider?.label ?: LyricsLoader.sourceLabel(lyrics?.source),
                        onClick = { menu = false; dialog = LyricsDialog.Provider },
                        modifier = Modifier.weight(1f)
                    )
                    MenuActionCard(
                        icon = "download",
                        title = "Pick lyrics",
                        onClick = { menu = false; dialog = LyricsDialog.Pick },
                        modifier = Modifier.weight(1f)
                    )
                }
                MenuGroupedList(
                    buildList {
                        if (synced) add(
                            MenuGroupedItem(
                                icon = "play_skip_forward",
                                text = "Set lyrics start offset",
                                trailing = startTime.takeIf { it != 0L }?.let { formatOffsetLabel(-it) },
                                onClick = { menu = false; dialog = LyricsDialog.Offset }
                            )
                        )
                        add(
                            MenuGroupedItem(icon = "sync", text = "Fetch lyrics again", enabled = lyrics != null) {
                                menu = false
                                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    LyricsLoader.forget(t)
                                    reload++
                                }
                            }
                        )
                        add(MenuGroupedItem(icon = "pencil", text = "Edit lyrics", enabled = lyrics != null) { menu = false; dialog = LyricsDialog.Edit })
                    }
                )
                Spacer(Modifier.height(6.dp))
            }
            when (dialog) {
                LyricsDialog.Provider -> LyricsProviderDialog(
                    current = LyricsLoader.providerOf(lyrics, synced && words != null),
                    track = t,
                    onDismiss = { dialog = null },
                    onFound = { provider ->
                        dialog = null
                        setMode(if (provider == LyricsLoader.Provider.NetEaseQQ) LYRICS_MODE_WORD else LYRICS_MODE_LINE)
                        reload++
                    }
                )
                LyricsDialog.Pick -> PickLyricsDialog(
                    initialQuery = listOfNotNull(t.title, t.artists).joinToString(" "),
                    onDismiss = { dialog = null },
                    onPick = { pick ->
                        dialog = null
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            LyricsLoader.savePicked(t, lyrics?.fixed, pick.synced)
                            setMode(LYRICS_MODE_LINE)
                            reload++
                        }
                    }
                )
                LyricsDialog.Offset -> LyricsOffsetDialog(
                    initialOffsetMs = -startTime,
                    onChange = { earlier -> startTime = -earlier },
                    onDismiss = { dialog = null },
                    onSave = { earlier ->
                        dialog = null
                        startTime = -earlier
                        runCatching { Library.saveLyricsStart(t.id, -earlier) }
                    }
                )
                LyricsDialog.Edit -> {
                    val editingSynced = synced && lines != null
                    TextFieldDialog(
                        title = "Edit lyrics",
                        hint = "Enter lyrics",
                        initial = (if (editingSynced) lyrics?.synced else lyrics?.fixed).orEmpty(),
                        singleLine = false,
                        onDismiss = { dialog = null },
                        onDone = { text ->
                            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                if (editingSynced) LyricsLoader.savePicked(t, lyrics?.fixed, text)
                                else LyricsLoader.savePicked(t, text, lyrics?.synced)
                                if (editingSynced) setMode(LYRICS_MODE_LINE)
                                reload++
                            }
                        }
                    )
                }
                null -> Unit
            }
        }
    }
}

private enum class LyricsDialog { Provider, Pick, Offset, Edit }

@Composable
private fun SyncedLyrics(lines: List<Pair<Long, String>>, height: Dp, startTime: Long) {
    val palette = LocalPalette.current
    // On Windows, lines change on the exact frame (like the phone) instead of at the next of
    // the player's position updates, which come only 4 times a second. The Mac is left as it was.
    val reported by PlayerController.positionMs.collectAsState()
    val position = if (app.vertune.desktop.Paths.isWindows) smoothPosition() else reported
    val lead = lyricsLead(startTime)
    val index = lines.indexOfLast { it.first <= position + lead }.coerceAtLeast(-1)
    FollowingLyricsList(lines, index, height) {
        itemsIndexed(lines) { i, (_, line) ->
            val color by animateColorAsState(if (i == index) Color.White else palette.textDisabled)
            if (line.isBlank()) AppIcon("musical_notes", color, Modifier.padding(vertical = 4.dp, horizontal = 32.dp), size = 16.dp)
            else BasicText(
                line,
                style = lyricsText().color(color).copy(textAlign = TextAlign.Center),
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 32.dp)
            )
        }
    }
}

/**
 * The synced lyrics list. It keeps the current line in view; after you scroll it yourself it
 * goes back on its own, like eXMusic (see [SnapBack]).
 */
@Composable
private fun FollowingLyricsList(key: Any, index: Int, height: Dp, items: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
    var follow by remember(key) { mutableStateOf(true) }
    // Only scrolls you make go through here (wheel, trackpad, dragging), not the automatic ones.
    val userScroll = remember(key) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f) follow = false
                return Offset.Zero
            }
        }
    }
    // Before the first line starts, keep the first line in its spot (not yet lit) so the lyrics show.
    LaunchedEffect(index, follow) { if (follow) state.slideToItem(index.coerceAtLeast(0) + 1, -(height.value / 3).toInt()) }
    Box(Modifier.fillMaxSize().nestedScroll(userScroll)) {
        LazyColumn(state = state, horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()) {
            // Just enough room for the first and last lines to reach the reading spot (a third
            // of the way down), so scrolling stops there instead of running into empty space.
            item { Spacer(Modifier.height(height / 3)) }
            items()
            item { Spacer(Modifier.height(height * 2 / 3)) }
        }
    }
    SnapBack(state, index + 1, follow) { follow = true }
}

/** The player's position, moved forward every frame between its few-times-a-second updates. */
@Composable
private fun smoothPosition(): Long {
    val reported by PlayerController.positionMs.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    var position by remember { mutableStateOf(reported) }
    LaunchedEffect(reported, playing) {
        val base = reported
        val since = System.nanoTime()
        position = base
        if (!playing) return@LaunchedEffect
        while (true) {
            withFrameMillis { }
            position = base + (System.nanoTime() - since) / 1_000_000
        }
    }
    return position
}

/** Like [SyncedLyrics], but the current line lights up word by word as it's sung. */
@Composable
private fun WordSyncedLyrics(lyrics: WordLyrics, height: Dp, startTime: Long) {
    val palette = LocalPalette.current
    val position = smoothPosition()
    val lead = lyricsLead(startTime)

    val lines = lyrics.lines
    val index = lines.indexOfLast { it.start <= position + lead }.coerceAtLeast(-1)
    // Words fill in with the lead too on Windows; on the Mac they keep following the plain
    // position as before (plus any Timing change from the menu).
    val fade by Settings.lyricsWordFade.flow.collectAsState()
    val wordNow = position + if (app.vertune.desktop.Paths.isWindows) lead else lead - LYRICS_LEAD_MS
    FollowingLyricsList(lines, index, height) {
        itemsIndexed(lines) { i, line ->
            val color by animateColorAsState(if (i == index) Color.White else palette.textDisabled)
            val style = lyricsText().copy(textAlign = TextAlign.Center)
            val modifier = Modifier.padding(vertical = 4.dp, horizontal = 32.dp)
            if (i == index) BasicText(wordLine(line, wordNow, Color.White, palette.textDisabled, fade), style = style, modifier = modifier)
            else BasicText(line.text, style = style.color(color), modifier = modifier)
        }
    }
}

/** The line's words, each brightening from [unsung] to [sung] over its own duration. */
private fun wordLine(line: WordLyrics.Line, now: Long, sung: Color, unsung: Color, fade: Int) = buildAnnotatedString {
    line.words.forEachIndexed { i, word ->
        val fadeMs = word.duration * fade / 100
        val progress = when {
            now <= word.start -> 0f
            now >= word.start + fadeMs || fadeMs <= 0 -> 1f
            else -> (now - word.start).toFloat() / fadeMs
        }
        var text = word.text
        if (i == 0) text = text.trimStart()
        if (i == line.words.lastIndex) text = text.trimEnd()
        withStyle(SpanStyle(color = lerp(unsung, sung, progress))) { append(text) }
    }
}

// ---------------------------------------------------------------- Menu and dialogs

@Composable
private fun PlayerMenuButton(t: Track, nav: Navigator, modifier: Modifier) {
    val palette = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    var speedDialog by remember { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    Box(modifier) {
        AppIconButton("ellipsis_horizontal", palette.text, { menu = true }, size = 20.dp)
        DarkMenu(menu, { menu = false }) {
            MenuItem(str("start_radio", "Start radio"), "radio") { menu = false; PlayerController.playWithRadio(t) }
            MenuItem(str("add_to_playlist", "Add to playlist"), "add") { menu = false; nav.addToPlaylist = t }
            MenuItem(str("playback_settings", "Playback settings"), "speed") { menu = false; speedDialog = true }
            MenuItem(str("sleep_timer", "Sleep timer"), "alarm") { menu = false; sleepDialog = true }
            MenuItem(str("pip", "Picture-in-picture"), "expand") { menu = false; nav.showMiniPlayer = true }
            t.albumId?.let { id ->
                MenuItem(str("go_to_album", "Go to album"), "disc") { menu = false; nav.showPlayer = false; nav.go(Screen.Album(id)) }
            }
            t.artistId?.let { id ->
                MenuItem(str("format_go_to_artist", "More of %s", t.artists ?: ""), "person") {
                    menu = false; nav.showPlayer = false; nav.go(Screen.Artist(id))
                }
            }
            MenuItem(str("pre_cache", "Pre cache"), "download") { menu = false; app.vertune.desktop.player.SongCache.precache(t) }
            MenuItem(str("watch_on_youtube", "Watch on YouTube"), "play") { menu = false; openUrl("https://www.youtube.com/watch?v=${t.id}") }
            MenuItem(str("open_in_youtube_music", "Open in YouTube Music"), "play") { menu = false; openUrl("https://music.youtube.com/watch?v=${t.id}") }
        }
    }
    if (speedDialog) PlaybackSettingsDialog { speedDialog = false }
    if (sleepDialog) SleepTimerDialog { sleepDialog = false }
}

@Composable
fun DarkMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(LocalPalette.current.background1)
    ) { content() }
}

@Composable
fun MenuItem(text: String, icon: String?, checked: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    DropdownMenuItem(
        text = { BasicText(text, style = Type.xs.medium.color(palette.text)) },
        leadingIcon = icon?.let { { AppIcon(it, palette.text, size = 18.dp) } },
        trailingIcon = if (checked) {
            { BasicText("✓", style = Type.s.semiBold.color(palette.accent)) }
        } else null,
        onClick = onClick
    )
}

fun openUrl(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

/** The phone's "Playback settings" dialog: speed and pitch. */
@Composable
private fun PlaybackSettingsDialog(onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val speed by Settings.speed.flow.collectAsState()
    val pitch by Settings.pitch.flow.collectAsState()
    var newSpeed by remember { mutableStateOf(speed) }
    var newPitch by remember { mutableStateOf(pitch) }
    DialogFrame(onDismiss) {
        BasicText(str("playback_settings", "Playback settings"), style = Type.s.semiBold.color(palette.text))
        LabeledSlider(str("speed", "Speed"), "%.2fx".format(newSpeed), newSpeed, AudioEffects.MIN_RATE..2f, { newSpeed = it }) {
            Settings.speed.value = newSpeed; PlayerController.applyAudioSettings()
        }
        LabeledSlider(str("pitch", "Pitch"), "%.2fx".format(newPitch), newPitch, 0.5f..2f, { newPitch = it }) {
            Settings.pitch.value = newPitch; PlayerController.applyAudioSettings()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) {
            DialogTextButton(str("reset", "Reset"), {
                newSpeed = 1f; newPitch = 1f
                Settings.speed.value = 1f; Settings.pitch.value = 1f
                PlayerController.applyAudioSettings()
            })
            DialogTextButton(str("done", "Done"), onDismiss, primary = true)
        }
    }
}

@Composable
fun LabeledSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit
) {
    val palette = LocalPalette.current
    Column {
        BasicText("$title ($valueText)", style = Type.xs.semiBold.color(palette.text))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.background2
            )
        )
    }
}

/** The phone's sleep timer: stop after some minutes, or at the end of the song. */
@Composable
private fun SleepTimerDialog(onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val sleepAt by PlayerController.sleepAt.collectAsState()
    val atEnd by PlayerController.sleepAtEndOfSong.collectAsState()
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    DialogFrame(onDismiss) {
        BasicText(str("sleep_timer", "Sleep timer"), style = Type.s.semiBold.color(palette.text))
        when {
            sleepAt != null -> BasicText(
                formatTime(sleepAt!! - now) + " left",
                style = Type.xs.medium.color(palette.textSecondary)
            )
            atEnd -> BasicText(str("sleep_timer_until_song_end", "Until the end of the song"), style = Type.xs.medium.color(palette.textSecondary))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 30, 45, 60, 90, 120).forEach { m ->
                SecondaryTextButton("$m min", { PlayerController.setSleepTimer(m); onDismiss() })
            }
        }
        SecondaryTextButton(str("sleep_timer_until_song_end", "Until the end of the song"), { PlayerController.sleepAtEndOfSong(); onDismiss() })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.End)) {
            if (sleepAt != null || atEnd) DialogTextButton(str("stop_sleep_timer", "Stop sleep timer"), { PlayerController.setSleepTimer(null); onDismiss() })
            DialogTextButton(str("cancel", "Cancel"), onDismiss)
        }
    }
}

private val CONTROL_HEIGHT = 64.dp
private val PRESS_OFFSET = 8.dp
// Lyrics run this many ms ahead of the reported position. The Mac's sound output reports a
// little ahead of what you hear, so it only needs a small lead. Windows reports what you hear,
// like the phone, so it starts from the phone's 250 ms lead plus a little more for Windows'
// own sound output delay. The Timing row in the lyrics menu adds to this.
private val LYRICS_LEAD_MS = if (app.vertune.desktop.Paths.isWindows) 400L else 50L

@Composable
private fun lyricsLead(startTime: Long): Long {
    val extra by Settings.lyricsTimingMs.flow.collectAsState()
    return LYRICS_LEAD_MS + extra - startTime
}


/** Lyrics text at the size picked in the lyrics menu (16 by default, a step up from the phone's 14). */
@Composable
private fun lyricsText(): androidx.compose.ui.text.TextStyle {
    val size by Settings.lyricsTextSize.flow.collectAsState()
    val base = Type.s.medium
    return base.copy(
        fontSize = size.sp,
        lineHeight = if (base.lineHeight.isSpecified) (size * 1.5f).sp else base.lineHeight
    )
}

/**
 * Slides the list so item [index] sits [offset] px into it (negative = further down), even when
 * that item is far off screen; plain animateScrollToItem jumps most of the way in that case.
 */
private suspend fun LazyListState.slideToItem(index: Int, offset: Int) {
    val visible = layoutInfo.visibleItemsInfo
    val target = visible.firstOrNull { it.index == index }
    if (target != null) {
        // Longer trips take longer, so a jump back from far away is an easy glide.
        val distance = (target.offset + offset).toFloat()
        val duration = (450 + kotlin.math.abs(distance) / 2).toInt().coerceAtMost(1100)
        animateScrollBy(distance, tween(duration, easing = FastOutSlowInEasing))
        return
    }
    if (visible.isNotEmpty()) {
        // Guess the distance from the average height of the lines on screen, slide, then settle exactly.
        val average = visible.sumOf { it.size } / visible.size
        val first = visible.first()
        val guess = (index - first.index) * average - (-first.offset) + offset
        animateScrollBy(guess.toFloat(), tween(1100, easing = FastOutSlowInEasing))
    }
    animateScrollToItem(index, offset)
}
