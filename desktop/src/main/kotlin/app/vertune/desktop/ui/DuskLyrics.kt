package app.vertune.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.exmusic.providers.wordsync.WordLyrics
import app.vertune.desktop.player.PlayerController
import kotlin.math.abs

/*
 * The phone's full-screen lyrics (ui/screens/player/Lyrics.kt with fullScreen = true and
 * WordSyncedLyricLine.kt): big, bold, left-aligned lines, the current one bright and the others
 * fading and blurring with distance, sung words swept in with a soft edge and a glow.
 */

/** One lyric line: its time, its text, and (for word-by-word lyrics) where each word sits in it. */
class DuskLine(val start: Long, val end: Long, val text: String, val words: List<DuskWord>) {
    val isWordSynced get() = words.isNotEmpty()
}

class DuskWord(val start: Long, val end: Long, val from: Int, val to: Int)

fun WordLyrics.toDuskLines(): List<DuskLine> = lines.map { line ->
    val text = StringBuilder()
    val words = line.words.map { word ->
        val from = text.length
        text.append(word.text)
        DuskWord(word.start, word.end, from, text.length)
    }
    // Leading spaces would push the line off its left edge
    val trim = text.length - text.trimStart().length
    DuskLine(
        start = line.start,
        end = line.end,
        text = text.toString().trim(),
        words = words.mapNotNull { w ->
            val from = (w.from - trim).coerceAtLeast(0)
            val to = (w.to - trim).coerceAtMost(text.length - trim)
            if (to > from) DuskWord(w.start, w.end, from, minOf(to, text.trim().length)) else null
        }
    )
}

fun List<Pair<Long, String>>.toDuskLines(): List<DuskLine> = mapIndexed { i, (start, text) ->
    DuskLine(start, getOrNull(i + 1)?.first ?: (start + 5_000), text.trim(), emptyList())
}

private val LYRIC_EASING = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
private val LINE_FALLOFF_ALPHA = floatArrayOf(1f, 0.74f, 0.6f, 0.48f, 0.4f, 0.34f)
private val LINE_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)
private const val UNSUNG_ALPHA = 0.45f
private const val GLOW_ALPHA = 0.62f
private const val INACTIVE_SCALE = 0.98f
private const val SETTLE_MS = 400
private val WIPE_FEATHER = 30.dp
private val GLOW_RADIUS = 6.dp

/** The big lyrics style (the phone uses 34 sp; a little larger on a computer screen). */
@Composable
private fun duskLyricStyle(): TextStyle {
    val size by app.vertune.desktop.data.Settings.lyricsTextSize.flow.collectAsState()
    // The lyrics menu's size (16 by default) scales the big text too: 16 → 38 sp
    val fontSize = (size * 2.4f).coerceIn(24f, 64f)
    return Type.xxl.copy(fontSize = fontSize.sp, lineHeight = (fontSize * 1.32f).sp, fontWeight = FontWeight.ExtraBold)
}

/**
 * The player's position plus [lead], moved forward every frame between the player's few position
 * updates a second, so words light up smoothly.
 */
@Composable
private fun rememberLyricsClock(lead: Long): MutableLongState {
    val reported by PlayerController.positionMs.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val currentLead by rememberUpdatedState(lead)
    val clock = remember { mutableLongStateOf(reported + lead) }
    LaunchedEffect(reported, playing) {
        val since = System.nanoTime()
        clock.longValue = reported + currentLead
        if (!playing) return@LaunchedEffect
        while (true) {
            withFrameMillis { }
            clock.longValue = reported + currentLead + (System.nanoTime() - since) / 1_000_000
        }
    }
    return clock
}

@Composable
fun DuskLyricsList(
    lines: List<DuskLine>,
    lead: Long,
    wordSync: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) = BoxWithConstraints(modifier) {
    val clock = rememberLyricsClock(lead)
    val index by remember(lines) {
        derivedStateOf { lines.indexOfLast { it.start <= clock.longValue }.coerceAtLeast(0) }
    }
    val state = rememberLazyListState()
    var follow by remember(lines) { mutableStateOf(true) }
    val userScroll = remember(lines) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y != 0f && source == NestedScrollSource.UserInput) follow = false
                return Offset.Zero
            }
        }
    }
    val topRoom = maxHeight * 0.22f
    val bottomRoom = maxHeight * 0.75f

    // Glide the current line up to the reading spot, like the phone's scroll run.
    LaunchedEffect(index, follow, lines) {
        if (!follow) return@LaunchedEffect
        val visible = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (visible == null) state.scrollToItem(index)
        else state.animateScrollBy(visible.offset.toFloat(), tween(450, easing = LYRIC_EASING))
    }

    val style = duskLyricStyle()
    Box(Modifier.fillMaxSize().nestedScroll(userScroll)) {
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(top = topRoom, bottom = bottomRoom, start = 40.dp, end = 40.dp),
            modifier = Modifier.fillMaxSize().fadingEdges(48.dp)
        ) {
            itemsIndexed(lines, key = { i, _ -> i }) { i, line ->
                DuskLyricLine(
                    line = line,
                    isCurrent = i == index,
                    isSung = i < index,
                    step = abs(i - index),
                    wordSync = wordSync,
                    clock = clock,
                    style = style,
                    onClick = { follow = true; onSeek(line.start) }
                )
            }
        }
    }
    SnapBack(state, index, follow) { follow = true }
}

/**
 * eXMusic's snap back instead of a Sync button: once you stop scrolling the lyrics, they glide
 * back to the current line after 0.6 s if it's still on screen, or after 5 s if you scrolled away.
 */
@Composable
internal fun SnapBack(state: androidx.compose.foundation.lazy.LazyListState, currentIndex: Int, follow: Boolean, onSnap: () -> Unit) {
    val playing by PlayerController.isPlaying.collectAsState()
    val onScreen by remember(state, currentIndex) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.index == currentIndex } }
    }
    LaunchedEffect(follow, state.isScrollInProgress, playing, onScreen) {
        if (follow || state.isScrollInProgress || !playing) return@LaunchedEffect
        kotlinx.coroutines.delay(if (onScreen) SNAP_BACK_NEAR_MS else SNAP_BACK_FAR_MS)
        onSnap()
    }
}

private const val SNAP_BACK_NEAR_MS = 600L
private const val SNAP_BACK_FAR_MS = 5_000L

@Composable
private fun DuskLyricLine(
    line: DuskLine,
    isCurrent: Boolean,
    isSung: Boolean,
    step: Int,
    wordSync: Boolean,
    clock: MutableLongState,
    style: TextStyle,
    onClick: () -> Unit
) {
    val lineAlpha by animateFloatAsState(
        if (isCurrent) 1f else LINE_FALLOFF_ALPHA[step.coerceAtMost(LINE_FALLOFF_ALPHA.lastIndex)],
        tween(SETTLE_MS, easing = LYRIC_EASING)
    )
    val scale by animateFloatAsState(if (isCurrent) 1f else INACTIVE_SCALE, tween(SETTLE_MS, easing = LYRIC_EASING))
    val blurOn by app.vertune.desktop.data.Settings.lyricsBlur.flow.collectAsState()
    val blur by animateDpAsState(
        if (!blurOn || isCurrent) 0.dp else LINE_FALLOFF_BLUR[step.coerceAtMost(LINE_FALLOFF_BLUR.lastIndex)],
        tween(SETTLE_MS, easing = LYRIC_EASING)
    )
    val sweep = wordSync && line.isWordSynced
    val baseAlpha by animateFloatAsState(if (isCurrent && !sweep) 1f else if (isSung) 1f else UNSUNG_ALPHA)

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .graphicsLayer {
                alpha = lineAlpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .let { if (blur > 0.dp) it.blur(blur, BlurredEdgeTreatment.Unbounded) else it }
            .padding(horizontal = 10.dp, vertical = 14.dp)
    ) {
        if (line.text.isBlank()) {
            BasicText("•  •  •", style = style.color(Color.White.copy(alpha = if (isCurrent) 1f else UNSUNG_ALPHA)))
            return@Box
        }
        var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
        // With a Custom colour (Appearance), the glow carries the highlight colour.
        val custom = app.vertune.desktop.data.Settings.colorSource.flow.collectAsState().value == app.vertune.desktop.data.Settings.ColorSource.Custom
        val glowColor = if (custom) androidx.compose.ui.graphics.lerp(LocalPalette.current.accent, Color.White, 0.3f) else Color.White
        BasicText(line.text, style = style.color(Color.White.copy(alpha = baseAlpha)), onTextLayout = { layout = it })
        if (sweep) {
            val glow by animateFloatAsState(if (isCurrent) GLOW_ALPHA else 0f, tween(420))
            if (glow > 0.01f) BasicText(
                line.text,
                style = style.color(glowColor),
                modifier = Modifier
                    .graphicsLayer { alpha = glow }
                    .blur(GLOW_RADIUS, BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent { layout?.let { drawSwept(it, revealed(line, clock.longValue)) } }
            )
            // The sung part in full white, with a soft leading edge. Always on its own layer: the
            // soft edge is a DstIn mask, which would cut into the screen without one.
            BasicText(
                line.text,
                style = style.color(Color.White),
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent { layout?.let { drawSwept(it, revealed(line, clock.longValue)) } }
            )
        }
    }
}

/** How many characters of the line have been sung at [position], with a fraction for the word being sung. */
private fun revealed(line: DuskLine, position: Long): Float {
    val words = line.words
    if (words.isEmpty() || position < words.first().start) return 0f
    if (position >= words.last().end) return line.text.length.toFloat()
    for (word in words) {
        if (position < word.start) return word.from.toFloat()
        if (position < word.end) {
            val f = (position - word.start).toFloat() / (word.end - word.start).coerceAtLeast(1)
            return word.from + f * (word.to - word.from)
        }
    }
    return line.text.length.toFloat()
}

private fun ContentDrawScope.drawSwept(layout: TextLayoutResult, chars: Float) {
    if (chars <= 0f) return
    val length = layout.layoutInput.text.length
    if (chars >= length) {
        drawContent()
        return
    }
    val feather = WIPE_FEATHER.toPx()
    for (line in 0 until layout.lineCount) {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, visibleEnd = true)
        if (chars <= start) return
        val top = layout.getLineTop(line) - 4.dp.toPx()
        val bottom = layout.getLineBottom(line) + 2.dp.toPx()
        val left = layout.getLineLeft(line) - 4.dp.toPx()
        if (chars >= end) {
            clipRect(left, top, size.width + 8.dp.toPx(), bottom) { this@drawSwept.drawContent() }
            continue
        }
        val whole = chars.toInt()
        val x0 = layout.getHorizontalPosition(whole, usePrimaryDirection = true)
        val x1 = layout.getHorizontalPosition((whole + 1).coerceAtMost(end), usePrimaryDirection = true)
        val x = x0 + (x1 - x0) * (chars - whole)
        clipRect(left, top, x + feather, bottom) {
            this@drawSwept.drawContent()
            drawRect(
                Brush.horizontalGradient(0f to Color.White, 1f to Color.Transparent, startX = x, endX = x + feather),
                blendMode = BlendMode.DstIn
            )
        }
    }
}

/** Fades the top and bottom edges of a scrolling list, like the phone's lyricsFadingEdges. */
private fun Modifier.fadingEdges(height: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = height.toPx()
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = h), blendMode = BlendMode.DstIn)
        drawRect(
            Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - h, endY = size.height),
            blendMode = BlendMode.DstIn
        )
    }
