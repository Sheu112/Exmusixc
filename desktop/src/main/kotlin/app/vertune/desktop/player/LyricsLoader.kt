package app.vertune.desktop.player

import app.vertune.desktop.data.Library
import app.vertune.desktop.data.Track
import app.exmusic.providers.innertube.Innertube
import app.exmusic.providers.innertube.models.bodies.NextBody
import app.exmusic.providers.innertube.requests.lyrics
import app.exmusic.providers.kugou.KuGou
import app.exmusic.providers.lrclib.LrcLib
import app.exmusic.providers.lrclib.LrcParser
import app.exmusic.providers.lrclib.toLrcFile
import app.exmusic.providers.wordsync.WordLyrics
import app.exmusic.providers.wordsync.WordSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * Finds lyrics the same way the phone does (ui/screens/player/Lyrics.kt): plain lyrics from
 * YouTube Music or LrcLib, synced lyrics from LrcLib or KuGou, and saves them in the library.
 */
object LyricsLoader {
    suspend fun load(track: Track, durationMs: Long): Library.SavedLyrics = withContext(Dispatchers.IO) {
        val saved = runCatching { Library.lyrics(track.id) }.getOrNull()
        if (saved?.fixed != null && saved.synced != null) return@withContext saved

        val artist = track.artists.orEmpty()
        val title = track.title
        val duration = durationMs.milliseconds

        val fixed = saved?.fixed
            ?: Innertube.lyrics(NextBody(videoId = track.id))?.getOrNull()
            ?: LrcLib.bestLyrics(artist = artist, title = title, duration = duration, album = track.album, synced = false)
                ?.map { it?.text }?.getOrNull()

        val (synced, source) = saved?.synced?.let { it to saved.source }
            ?: LrcLib.bestLyrics(artist = artist, title = title, duration = duration, album = track.album)
                ?.map { it?.text }?.getOrNull()?.let { it to SOURCE_LRCLIB }
            ?: LrcLib.bestLyrics(artist = artist, title = title.split("(")[0].trim(), duration = duration, album = track.album)
                ?.map { it?.text }?.getOrNull()?.let { it to SOURCE_LRCLIB }
            ?: KuGou.lyrics(artist = artist, title = title, duration = durationMs / 1000)?.map { it?.value }?.getOrNull()
                ?.let { it to SOURCE_KUGOU }
            ?: (null to null)

        Library.SavedLyrics(
            fixed = fixed.orEmpty(),
            synced = synced.orEmpty(),
            word = saved?.word,
            mode = saved?.mode,
            source = source.takeIf { !synced.isNullOrBlank() },
            wordSource = saved?.wordSource
        ).also {
            runCatching {
                Library.save(track)
                Library.saveLyrics(track.id, it.fixed, it.synced, it.source)
            }
        }
    }

    /** The places the Mac looks for lyrics, in the order it tries them (the phone's Lyrics provider list). */
    enum class Provider(val label: String, val detail: String) {
        NetEaseQQ("NetEase / QQ Music", "Word timings"),
        LrcLib("LrcLib", "Line timings"),
        KuGou("KuGou", "Line timings")
    }

    /** The provider of the lyrics on show: word-by-word ones come from NetEase / QQ Music. */
    fun providerOf(saved: Library.SavedLyrics?, wordShown: Boolean): Provider? = when {
        wordShown -> Provider.NetEaseQQ
        saved?.source == SOURCE_LRCLIB || saved?.source == "LRCLIB" -> Provider.LrcLib
        saved?.source == SOURCE_KUGOU || saved?.source == "KUGOU" -> Provider.KuGou
        else -> null
    }

    /**
     * The phone's "Lyrics provider" switch: looks this song up on [provider] only and saves what it
     * finds. Returns false when that provider has nothing for it.
     */
    suspend fun fetchFrom(track: Track, durationMs: Long, provider: Provider): Boolean = withContext(Dispatchers.IO) {
        val artist = track.artists.orEmpty()
        val title = track.title
        when (provider) {
            Provider.NetEaseQQ -> !loadWord(track, durationMs).isNullOrBlank()
            Provider.LrcLib, Provider.KuGou -> {
                val synced = if (provider == Provider.LrcLib) {
                    LrcLib.bestLyrics(artist = artist, title = title, duration = durationMs.milliseconds, album = track.album)
                        ?.map { it?.text }?.getOrNull()
                        ?: LrcLib.bestLyrics(artist = artist, title = title.split("(")[0].trim(), duration = durationMs.milliseconds, album = track.album)
                            ?.map { it?.text }?.getOrNull()
                } else KuGou.lyrics(artist = artist, title = title, duration = durationMs / 1000)?.map { it?.value }?.getOrNull()
                if (synced.isNullOrBlank()) return@withContext false
                val fixed = runCatching { Library.lyrics(track.id)?.fixed }.getOrNull()
                runCatching {
                    Library.save(track)
                    Library.saveLyrics(track.id, fixed, synced, if (provider == Provider.LrcLib) SOURCE_LRCLIB else SOURCE_KUGOU)
                }
                true
            }
        }
    }

    /** A synced result from "Pick lyrics". */
    data class Pick(val title: String, val artist: String, val durationSec: Double, val synced: String)

    /** The phone's "Pick lyrics": every LrcLib match with line timings, for you to choose from. */
    suspend fun searchPicks(query: String): List<Pick> = withContext(Dispatchers.IO) {
        LrcLib.lyrics(query = query)?.getOrNull().orEmpty().mapNotNull { t ->
            t.syncedLyrics?.let { Pick(t.trackName, t.artistName, t.duration, it) }
        }
    }

    /** Saves lyrics you picked or edited; "Lyrics from" then says "Picked by you". */
    fun savePicked(track: Track, fixed: String?, synced: String?) {
        runCatching {
            Library.save(track)
            Library.saveLyrics(track.id, fixed, synced, SOURCE_PICKED)
        }
    }

    /** "Fetch lyrics again" for one song: forgets what's saved (offset and mode stay). */
    fun forget(track: Track) {
        runCatching { Library.clearLyricsText(track.id) }
    }

    private const val SOURCE_PICKED = "PICKED"
    private const val SOURCE_LRCLIB = "LrcLib"
    private const val SOURCE_KUGOU = "KuGou"

    /** A saved source as shown in "Lyrics from …" (phone backups use the phone's names). */
    fun sourceLabel(saved: String?): String? = when (saved) {
        null, "" -> null
        "NetEase", "NETEASE_QQ" -> "NetEase / QQ Music"
        "QQMusic", "QQ Music" -> "QQ Music"
        "LRCLIB", SOURCE_LRCLIB -> "LrcLib"
        "KUGOU", SOURCE_KUGOU -> "KuGou"
        "BETTER_LYRICS" -> "BetterLyrics"
        "BETTER_LYRICS_PORTATO" -> "BetterLyrics Portato"
        "LRCRED" -> "LRCRED"
        "LYRICS_PLUS" -> "Lyrics+"
        "SIMP_MUSIC" -> "SimpMusic"
        "YOUTUBE_MUSIC" -> "YouTube Music"
        "PICKED" -> "Picked by you"
        else -> saved.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    }

    /**
     * Word-by-word lyrics from NetEase, then QQ Music, like the phone. Returns what was saved
     * ("" when neither has them), or null if the lookup failed and should be tried again later.
     */
    suspend fun loadWord(track: Track, durationMs: Long): String? = withContext(Dispatchers.IO) {
        val result = WordSync.lyrics(title = track.title, artist = track.artists.orEmpty(), durationMs = durationMs)
        if (result == null || result.isFailure) return@withContext null
        val found = result.getOrNull()
        val word = found?.lyrics?.serialize().orEmpty()
        val source = when (found?.source) {
            WordSync.Source.NetEase -> "NetEase"
            WordSync.Source.QQMusic -> "QQ Music"
            null -> null
        }
        runCatching {
            Library.save(track)
            Library.saveWordLyrics(track.id, word, source)
        }
        word
    }

    private val prefetchScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val prefetchSlots = kotlinx.coroutines.sync.Semaphore(2)

    /** Saves lyrics for a whole playlist ahead of time (the download button), so they work offline. */
    fun prefetchAll(tracks: List<Track>) {
        tracks.distinctBy { it.id }.forEach { track ->
            prefetchScope.launch {
                prefetchSlots.withPermit {
                    runCatching {
                        val saved = Library.lyrics(track.id)
                        if (saved?.fixed != null && saved.synced != null && saved.word != null) return@runCatching
                        val durationMs = parseDuration(track.durationText)
                        val lyrics = load(track, durationMs)
                        if (lyrics.word == null) loadWord(track, durationMs)
                    }.exceptionOrNull()?.let { System.err.println("Couldn't save lyrics for ${track.id}: ${it.message}") }
                }
            }
        }
    }

    /** Progress of "Download all lyrics"; null when it hasn't run since the app started. */
    data class Progress(val done: Int, val total: Int, val withSynced: Int, val running: Boolean)

    private val mutableProgress = kotlinx.coroutines.flow.MutableStateFlow<Progress?>(null)
    val progress: kotlinx.coroutines.flow.StateFlow<Progress?> = mutableProgress

    private var libraryJob: kotlinx.coroutines.Job? = null

    /** "Download all lyrics": saves lyrics for every song in the library, like the phone. */
    @Synchronized
    fun downloadLibrary() {
        if (libraryJob?.isActive == true) return
        startLibraryJob { runLibrary() }
    }

    /** "Fetch all lyrics again": forgets the saved lyrics (offsets are kept) and downloads them all again. */
    @Synchronized
    fun refetchLibrary() {
        val previous = libraryJob
        previous?.cancel()
        startLibraryJob {
            previous?.join()
            Library.clearAllLyricsText()
            runLibrary()
        }
    }

    @Synchronized
    fun cancelLibrary() {
        libraryJob?.cancel()
    }

    private fun startLibraryJob(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
        libraryJob = prefetchScope.launch(block = block).also { job ->
            job.invokeOnCompletion { mutableProgress.value = mutableProgress.value?.copy(running = false) }
        }
    }

    private suspend fun runLibrary() {
        val tracks = Library.songs().distinctBy { it.id }
        mutableProgress.value = Progress(done = 0, total = tracks.size, withSynced = 0, running = true)
        kotlinx.coroutines.coroutineScope {
            tracks.map { track ->
                async {
                    prefetchSlots.withPermit {
                        val hasSynced = try {
                            val saved = Library.lyrics(track.id)
                            val durationMs = parseDuration(track.durationText)
                            val lyrics = if (saved?.fixed != null && saved.synced != null) saved else load(track, durationMs)
                            val word = lyrics.word ?: loadWord(track, durationMs)
                            !lyrics.synced.isNullOrBlank() || !word.isNullOrBlank()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            System.err.println("Couldn't save lyrics for ${track.id}: ${e.message}")
                            false
                        }
                        synchronized(this@LyricsLoader) {
                            mutableProgress.value = mutableProgress.value?.let {
                                it.copy(done = it.done + 1, withSynced = it.withSynced + if (hasSynced) 1 else 0)
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    /** "3:05" or "1:02:03" in milliseconds; 0 if unknown. */
    private fun parseDuration(text: String?): Long = text
        ?.split(':')
        ?.mapNotNull { it.trim().toLongOrNull() }
        ?.fold(0L) { acc, part -> acc * 60 + part }
        ?.times(1000)
        ?: 0L

    fun parseWord(text: String?): WordLyrics? = WordLyrics.parseYrc(text)

    /** Synced lyrics as (time in ms → line), with the file's offset applied; null if they can't be read. */
    fun parseSynced(text: String?): List<Pair<Long, String>>? {
        if (text.isNullOrBlank()) return null
        val file = LrcParser.parse(text)?.toLrcFile() ?: return null
        val offset = file.offset?.inWholeMilliseconds ?: 0L
        val lines = file.lines.entries.sortedBy { it.key }.map { (it.key - offset) to it.value }
        // Leave out the credit lines lyrics sites put at the top
        return app.exmusic.providers.wordsync.LyricsCredits.strip(lines) { it.second }.takeIf { it.isNotEmpty() }
    }
}
