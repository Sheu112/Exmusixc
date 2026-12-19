package app.exmusic.exilonium.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.exmusic.exilonium.R
import app.exmusic.exilonium.preferences.PlayerPreferences
import app.exmusic.exilonium.ui.screens.Route
import app.exmusic.exilonium.Database
import app.exmusic.exilonium.query
import app.exmusic.exilonium.ui.components.themed.ConfirmationDialog
import app.exmusic.exilonium.ui.screens.player.LyricsOffsetDialog
import app.exmusic.exilonium.ui.screens.player.LyricsSourcesDialog
import app.exmusic.exilonium.ui.screens.player.formatOffsetLabel
import androidx.compose.runtime.mutableLongStateOf
import app.exmusic.exilonium.utils.LyricsPrefetch
import app.exmusic.exilonium.utils.LyricsSource

@Route
@Composable
fun LyricsSettings() = with(PlayerPreferences) {
    var showLyricsSources by remember { mutableStateOf(false) }

    var showGlobalOffset by remember { mutableStateOf(false) }
    var confirmResetOffsets by remember { mutableStateOf(false) }
    var confirmRefetch by remember { mutableStateOf(false) }
    var globalOffset by remember { mutableLongStateOf(lyricsGlobalOffset) }

    if (showLyricsSources) {
        LyricsSourcesDialog(onDismiss = { showLyricsSources = false })
    }

    if (showGlobalOffset) {
        LyricsOffsetDialog(
            title = stringResource(R.string.lyrics_global_offset),
            initialOffsetMs = globalOffset,
            onOffsetChange = { },
            onDismiss = { showGlobalOffset = false },
            onSave = {
                lyricsGlobalOffset = it
                globalOffset = it
                showGlobalOffset = false
            }
        )
    }

    if (confirmResetOffsets) {
        ConfirmationDialog(
            text = stringResource(R.string.reset_all_lyrics_offsets_confirm),
            onDismiss = { confirmResetOffsets = false },
            onConfirm = {
                lyricsGlobalOffset = 0L
                globalOffset = 0L
                query { Database.resetAllLyricsOffsets() }
            }
        )
    }

    if (confirmRefetch) {
        ConfirmationDialog(
            text = stringResource(R.string.fetch_all_lyrics_again_confirm),
            onDismiss = { confirmRefetch = false },
            onConfirm = { LyricsPrefetch.refetchLibrary() }
        )
    }

    SettingsCategoryScreen(title = stringResource(R.string.lyrics)) {
        SettingsGroup(title = stringResource(R.string.appearance)) {
            SwitchSettingsEntry(
                title = stringResource(R.string.word_synced_lyrics),
                text = stringResource(R.string.word_synced_lyrics_description),
                isChecked = wordSyncedLyrics,
                onCheckedChange = { wordSyncedLyrics = it }
            )

            SwitchSettingsEntry(
                title = stringResource(R.string.lyrics_keep_screen_awake),
                text = stringResource(R.string.lyrics_keep_screen_awake_description),
                isChecked = lyricsKeepScreenAwake,
                onCheckedChange = { lyricsKeepScreenAwake = it }
            )

            SwitchSettingsEntry(
                title = stringResource(R.string.lyrics_show_system_bars),
                text = stringResource(R.string.lyrics_show_system_bars_description),
                isChecked = lyricsShowSystemBars,
                onCheckedChange = { lyricsShowSystemBars = it }
            )

            SwitchSettingsEntry(
                title = stringResource(R.string.lyrics_blur),
                text = stringResource(R.string.lyrics_blur_description),
                isChecked = lyricsBlur,
                onCheckedChange = { lyricsBlur = it }
            )
        }

        SettingsGroup(title = stringResource(R.string.lyrics_timing)) {
            SettingsEntry(
                title = stringResource(R.string.lyrics_global_offset),
                text = if (globalOffset == 0L) stringResource(R.string.lyrics_global_offset_description)
                else stringResource(
                    if (globalOffset > 0L) R.string.lyrics_global_offset_earlier
                    else R.string.lyrics_global_offset_later,
                    formatOffsetLabel(kotlin.math.abs(globalOffset)).removePrefix("+")
                ),
                onClick = { showGlobalOffset = true }
            )

            SettingsEntry(
                title = stringResource(R.string.reset_all_lyrics_offsets),
                text = stringResource(R.string.reset_all_lyrics_offsets_description),
                onClick = { confirmResetOffsets = true }
            )
        }

        SettingsGroup(title = stringResource(R.string.lyrics_sources)) {
            SettingsEntry(
                title = stringResource(R.string.lyrics_sources),
                text = LyricsSource.summary(),
                onClick = { showLyricsSources = true }
            )

            SwitchSettingsEntry(
                title = stringResource(R.string.prioritize_word_synced_lyrics),
                text = stringResource(R.string.prioritize_word_synced_lyrics_description),
                isChecked = prioritizeWordSyncedLyrics,
                onCheckedChange = { prioritizeWordSyncedLyrics = it }
            )
        }

        SettingsGroup(title = stringResource(R.string.offline)) {
            val progress by LyricsPrefetch.progress.collectAsState()

            SettingsEntry(
                title = stringResource(
                    if (progress?.running == true) R.string.download_all_lyrics_stop
                    else R.string.download_all_lyrics
                ),
                text = progress?.let {
                    stringResource(
                        if (it.running) R.string.download_all_lyrics_progress
                        else R.string.download_all_lyrics_done,
                        it.done,
                        it.total,
                        it.withSynced
                    )
                } ?: stringResource(R.string.download_all_lyrics_description),
                onClick = {
                    if (progress?.running == true) LyricsPrefetch.cancel()
                    else LyricsPrefetch.downloadLibrary()
                }
            )

            SettingsEntry(
                title = stringResource(R.string.fetch_all_lyrics_again),
                text = stringResource(R.string.fetch_all_lyrics_again_description),
                onClick = { confirmRefetch = true }
            )
        }
    }
}
