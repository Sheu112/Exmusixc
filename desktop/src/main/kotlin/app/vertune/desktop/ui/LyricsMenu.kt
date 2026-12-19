package app.vertune.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vertune.desktop.data.Track
import app.vertune.desktop.player.LyricsLoader
import app.vertune.desktop.player.PlayerController
import kotlinx.coroutines.launch

/*
 * eXMusic's lyrics menu and its dialogs (ui/screens/player/Lyrics.kt and LyricsDialogs.kt on the
 * phone): WordSync / Sync / Unsync pills, Lyrics provider and Pick lyrics cards, then a grouped list
 * with Set lyrics start offset, Fetch lyrics again and Edit lyrics.
 */

internal val MENU_WIDTH = 340.dp
private const val OFFSET_STEP_MS = 100L
private const val MAX_OFFSET_MS = 5_000L

// How a song's lyrics are shown, saved per song (same numbers as the phone's LyricsMode).
internal const val LYRICS_MODE_UNSYNCED = 0
internal const val LYRICS_MODE_LINE = 1
internal const val LYRICS_MODE_WORD = 2

/** The phone's offset label: "+0.3s" is earlier, "-0.3s" later. */
internal fun formatOffsetLabel(offsetMs: Long): String =
    (if (offsetMs > 0) "+" else if (offsetMs < 0) "-" else "") +
        "%.1fs".format(java.util.Locale.ROOT, kotlin.math.abs(offsetMs) / 1000f)

@Composable
internal fun LyricsModePills(current: Int, onPick: (Int) -> Unit) {
    val palette = LocalPalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.width(MENU_WIDTH).padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        listOf(
            Triple(LYRICS_MODE_WORD, "WordSync", "sparkles"),
            Triple(LYRICS_MODE_LINE, "Sync", "time"),
            Triple(LYRICS_MODE_UNSYNCED, "Unsync", "text")
        ).forEach { (mode, label, icon) ->
            val selected = mode == current
            val tint = if (selected) palette.onAccent else palette.textSecondary
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(Dimens.thumbnailShape)
                    .background(if (selected) palette.accent else palette.surface)
                    .clickable { onPick(mode) }
                    .padding(vertical = 8.dp, horizontal = 4.dp)
            ) {
                AppIcon(icon, tint, size = 12.dp)
                Spacer(Modifier.width(4.dp))
                BasicText(label, style = Type.xxs.medium.color(tint), maxLines = 1)
            }
        }
    }
}

@Composable
internal fun MenuActionCard(icon: String, title: String, onClick: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    val palette = LocalPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(Dimens.thumbnailShape)
            .background(palette.surface)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        AppIcon(icon, palette.text, size = 20.dp)
        Spacer(Modifier.height(8.dp))
        BasicText(title, style = Type.xs.semiBold.color(palette.text).copy(textAlign = TextAlign.Center), maxLines = 2)
        if (!subtitle.isNullOrBlank()) BasicText(
            subtitle,
            style = Type.xxs.medium.color(palette.textSecondary).copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal class MenuGroupedItem(
    val icon: String,
    val text: String,
    val trailing: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/** Rows joined into one rounded block, the outer corners round and the inner ones tight. */
@Composable
internal fun MenuGroupedList(items: List<MenuGroupedItem>) {
    val palette = LocalPalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.width(MENU_WIDTH).padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        items.forEachIndexed { i, item ->
            val outer = 16.dp
            val inner = 4.dp
            val shape = RoundedCornerShape(
                topStart = if (i == 0) outer else inner,
                topEnd = if (i == 0) outer else inner,
                bottomStart = if (i == items.lastIndex) outer else inner,
                bottomEnd = if (i == items.lastIndex) outer else inner
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (item.enabled) 1f else 0.4f)
                    .background(palette.surface, shape)
                    .clip(shape)
                    .clickable(enabled = item.enabled, onClick = item.onClick)
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                AppIcon(item.icon, palette.text, size = 16.dp)
                BasicText(item.text, style = Type.xs.medium.color(palette.text), maxLines = 1, modifier = Modifier.weight(1f))
                item.trailing?.let { BasicText(it, style = Type.xxs.medium.color(palette.textSecondary), maxLines = 1) }
            }
        }
    }
}

/** "Lyrics provider": every place lyrics come from, the one in use marked; picking one looks only there. */
@Composable
internal fun LyricsProviderDialog(current: LyricsLoader.Provider?, track: Track, onDismiss: () -> Unit, onFound: (LyricsLoader.Provider) -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var fetching by remember { mutableStateOf<LyricsLoader.Provider?>(null) }
    var notFound by remember { mutableStateOf(emptySet<LyricsLoader.Provider>()) }
    DialogFrame(onDismiss) {
        BasicText("Lyrics provider", style = Type.m.semiBold.color(palette.text))
        LyricsLoader.Provider.entries.forEach { provider ->
            val isCurrent = provider == current
            val status = when {
                isCurrent -> "Current"
                fetching == provider -> "Fetching…"
                provider in notFound -> "Not found"
                else -> provider.detail
            }
            val enabled = !isCurrent && fetching == null && provider !in notFound
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (isCurrent) Modifier.background(palette.background2) else Modifier)
                    .clickable(enabled = enabled) {
                        fetching = provider
                        scope.launch {
                            val found = runCatching {
                                LyricsLoader.fetchFrom(track, PlayerController.durationMs.value, provider)
                            }.getOrDefault(false)
                            fetching = null
                            if (found) onFound(provider) else notFound = notFound + provider
                        }
                    }
                    .alpha(if (enabled || isCurrent) 1f else 0.5f)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(provider.label, style = Type.xs.semiBold.color(palette.text))
                    BasicText(status, style = Type.xxs.medium.color(if (isCurrent) palette.accent else palette.textSecondary))
                }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            DialogTextButton(str("cancel", "Cancel"), onDismiss)
        }
    }
}

/** "Pick lyrics": search LrcLib and choose the version with the right timing. */
@Composable
internal fun PickLyricsDialog(initialQuery: String, onDismiss: () -> Unit, onPick: (LyricsLoader.Pick) -> Unit) {
    val palette = LocalPalette.current
    var query by remember { mutableStateOf(initialQuery) }
    var searched by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<LyricsLoader.Pick>?>(null) }
    LaunchedEffect(searched) {
        results = null
        results = runCatching { LyricsLoader.searchPicks(searched) }.getOrDefault(emptyList())
    }
    DialogFrame(onDismiss) {
        BasicText("Pick lyrics", style = Type.m.semiBold.color(palette.text))
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = Type.xs.medium.color(palette.text),
            cursorBrush = SolidColor(palette.text),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.background2)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { searched = query.trim(); true } else false
                }
        )
        Box(Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 360.dp)) {
            when {
                results == null -> Loading()
                results!!.isEmpty() -> Message("No synced lyrics found")
                else -> LazyColumn {
                    items(results!!) { pick ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(pick) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            BasicText(pick.title, style = Type.xs.semiBold.color(palette.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText(
                                "${pick.artist} • ${formatTime((pick.durationSec * 1000).toLong())}",
                                style = Type.xxs.medium.color(palette.textSecondary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            BasicText(
                                pick.synced.lineSequence().map { it.replace(Regex("""^\[[^]]*]\s*"""), "") }.firstOrNull { it.isNotBlank() }.orEmpty(),
                                style = Type.xxs.color(palette.textDisabled),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            DialogTextButton(str("cancel", "Cancel"), onDismiss)
            DialogTextButton("Search", { searched = query.trim() }, primary = true)
        }
    }
}

/** "Set lyrics start offset": nudge by 0.1 s or slide; the lyrics move live while it's open. */
@Composable
internal fun LyricsOffsetDialog(initialOffsetMs: Long, onChange: (Long) -> Unit, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    val palette = LocalPalette.current
    var offset by remember { mutableLongStateOf(initialOffsetMs) }
    fun set(value: Long) {
        offset = value.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        onChange(offset)
    }
    DialogFrame({ onChange(initialOffsetMs); onDismiss() }) {
        BasicText("Set lyrics start offset", style = Type.m.semiBold.color(palette.text))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            NudgeButton("-0.1s") { set(offset - OFFSET_STEP_MS) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(110.dp)) {
                BasicText(formatOffsetLabel(offset), style = Type.l.semiBold.color(palette.text))
                BasicText(
                    when {
                        offset > 0 -> "Earlier"
                        offset < 0 -> "Later"
                        else -> "Default"
                    },
                    style = Type.xxs.medium.color(palette.textSecondary)
                )
            }
            NudgeButton("+0.1s") { set(offset + OFFSET_STEP_MS) }
        }
        Slider(
            value = offset.toFloat(),
            onValueChange = { set((it / OFFSET_STEP_MS).toLong() * OFFSET_STEP_MS) },
            valueRange = -MAX_OFFSET_MS.toFloat()..MAX_OFFSET_MS.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.background2
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            DialogTextButton(str("reset", "Reset"), { set(0L); onSave(0L) })
            DialogTextButton(str("done", "Done"), { onSave(offset) }, primary = true)
        }
    }
}

@Composable
private fun NudgeButton(label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    BasicText(
        label,
        style = Type.xs.semiBold.color(palette.text),
        modifier = Modifier
            .clip(Dimens.thumbnailShape)
            .background(palette.background2)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}
