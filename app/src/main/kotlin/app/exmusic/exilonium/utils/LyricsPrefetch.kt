package app.exmusic.exilonium.utils

import androidx.media3.common.MediaItem
import app.exmusic.core.ui.utils.songBundle
import app.exmusic.exilonium.Database
import app.exmusic.exilonium.models.Lyrics
import app.exmusic.exilonium.models.Song
import app.exmusic.exilonium.preferences.PlayerPreferences
import app.exmusic.exilonium.service.LOCAL_KEY_PREFIX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Saves lyrics (plain and synced, word-by-word where a source has it) ahead of time, so they
 * work offline. Looks them up the same way the lyrics screen does (LyricsRepository, with the
 * sources and order chosen in Settings → Lyrics) and skips songs that already have what's wanted.
 *
 * Used by the playlist/album download button and by "Download all lyrics" in Settings → Lyrics.
 */
object LyricsPrefetch {
    /** Progress of "Download all lyrics"; null when it hasn't run since the app started. */
    data class Progress(val done: Int, val total: Int, val withSynced: Int, val running: Boolean)

    private class Request(
        val id: String,
        val title: String,
        val artist: String,
        val album: String?,
        val durationMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A few songs at a time: each lookup already asks every enabled source in parallel
    private val slots = Semaphore(3)

    private val mutableProgress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = mutableProgress.asStateFlow()

    private var libraryJob: Job? = null

    /** Saves lyrics for these songs in the background (the download button). */
    fun prefetch(mediaItems: List<MediaItem>) {
        mediaItems.distinctBy { it.mediaId }
            .filterNot { it.mediaId.startsWith(LOCAL_KEY_PREFIX) }
            .forEach { item ->
                scope.launch {
                    slots.withPermit {
                        runCatching {
                            // Lyrics belong to a saved song, so make sure it's in the library first
                            runCatching { Database.insert(item) }
                            fetch(item.toRequest())
                        }.exceptionOrNull()?.let { if (it is CancellationException) throw it else it.printStackTrace() }
                    }
                }
            }
    }

    /** Saves lyrics for every song in the library. Does nothing if it is already running. */
    @Synchronized
    fun downloadLibrary() {
        if (libraryJob?.isActive == true) return
        startLibraryJob { runLibrary() }
    }

    /**
     * "Fetch all lyrics again": forgets every song's saved lyrics text (each song keeps its own
     * offset) and downloads them all again. Stops a download that is already running first.
     */
    @Synchronized
    fun refetchLibrary() {
        val previous = libraryJob
        previous?.cancel()
        startLibraryJob {
            previous?.join()
            Database.clearAllLyricsText()
            LyricsRepository.forgetAll()
            runLibrary()
        }
    }

    private fun startLibraryJob(block: suspend CoroutineScope.() -> Unit) {
        libraryJob = scope.launch(block = block).also { job ->
            job.invokeOnCompletion { mutableProgress.update { it?.copy(running = false) } }
        }
    }

    private suspend fun runLibrary() {
        val songs = Database.songsByRowIdAsc().first()
        mutableProgress.value = Progress(done = 0, total = songs.size, withSynced = 0, running = true)

        coroutineScope {
            songs.map { song ->
                async {
                    slots.withPermit {
                        val hasSynced = runCatching { fetch(song.toRequest()) }
                            .onFailure { if (it is CancellationException) throw it else it.printStackTrace() }
                            .getOrDefault(false)
                        mutableProgress.update { progress ->
                            progress?.copy(
                                done = progress.done + 1,
                                withSynced = progress.withSynced + if (hasSynced) 1 else 0
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }

    @Synchronized
    fun cancel() {
        libraryJob?.cancel()
    }

    /** Returns whether the song ends up with synced lyrics saved. */
    private suspend fun fetch(request: Request): Boolean {
        val saved = Database.lyrics(request.id).first()
        val wantWordSync = PlayerPreferences.wordSyncedLyrics && PlayerPreferences.prioritizeWordSyncedLyrics
        val savedSynced = saved?.synced?.takeIf { it.isNotBlank() }

        val upToDate = savedSynced != null && !saved?.fixed.isNullOrBlank() &&
            (!wantWordSync || SynchronizedLyricsParser.hasWordSync(savedSynced))
        if (upToDate) return true

        val wasCached = LyricsRepository.isTracked(request.id)
        val result = try {
            LyricsRepository.fetchBestLyrics(
                mediaId = request.id,
                videoId = request.id,
                title = request.title,
                artist = request.artist,
                album = request.album,
                durationMs = request.durationMs,
                existingFixed = saved?.fixed?.takeIf { it.isNotBlank() },
                // Keep the saved synced lyrics unless we're looking for a word-by-word version
                existingSynced = savedSynced.takeUnless { wantWordSync },
                preferWordSynced = wantWordSync
            )
        } finally {
            // Don't keep every source's lyrics for the whole library in memory
            if (!wasCached) LyricsRepository.forget(request.id)
        }

        val synced = result.synced?.takeIf { it.isNotBlank() } ?: savedSynced
        Database.upsert(
            Lyrics(
                songId = request.id,
                fixed = result.fixed?.takeIf { it.isNotBlank() } ?: saved?.fixed.orEmpty(),
                synced = synced.orEmpty(),
                startTime = saved?.startTime,
                source = if (result.synced.isNullOrBlank()) saved?.source else result.source?.name
            )
        )
        return synced != null
    }

    private suspend fun Song.toRequest() = Request(
        id = id,
        title = title,
        artist = artistsText.orEmpty(),
        album = runCatching { Database.songAlbumTitle(id) }.getOrNull(),
        durationMs = parseDuration(durationText)
    )

    private suspend fun MediaItem.toRequest() = Request(
        id = mediaId,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString()
            ?: runCatching { Database.songAlbumTitle(mediaId) }.getOrNull(),
        durationMs = parseDuration(mediaMetadata.extras?.songBundle?.durationText)
    )

    /** "3:05" or "1:02:03" in milliseconds; 0 if unknown. */
    private fun parseDuration(text: String?): Long = text
        ?.split(':')
        ?.mapNotNull { it.trim().toLongOrNull() }
        ?.takeIf { it.isNotEmpty() }
        ?.fold(0L) { acc, part -> acc * 60 + part }
        ?.times(1000)
        ?: 0L
}
