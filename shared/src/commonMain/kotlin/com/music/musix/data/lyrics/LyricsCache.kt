package com.music.musix.data.lyrics

import com.music.musix.platform.currentTimeMillis
import com.music.musix.platform.ioDispatcher
import com.music.musix.platform.sha256
import com.music.musix.platform.touchFile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.GzipSink
import okio.GzipSource
import okio.Path
import okio.buffer
import okio.use
import kotlin.concurrent.Volatile

/**
 * Bounded, persistent on-device cache for fetched lyrics.
 *
 * Keeps full word/syllable timing, background vocals, duet alignment, and
 * source identity in gzipped JSON under the app's persistent `filesDir`, so
 * previously played tracks load instantaneously and offline — and any saved
 * romanization/translation in [LyricsTranslation] stays usable offline too.
 */
object LyricsCache {
    private const val CACHE_VERSION = 1
    private const val CACHE_DIRECTORY = "lyrics_cache_v1"
    private const val MAX_CACHE_BYTES = 16L * 1024L * 1024L
    private const val MAX_MEMORY_ENTRIES = 32

    private val json = Json { ignoreUnknownKeys = true }
    private val diskMutex = Mutex()
    private val fs get() = FileSystem.SYSTEM

    /** Root directory (app `filesDir`). Null keeps entries in memory only. */
    @Volatile
    var cacheDir: Path? = null

    data class Entry(
        val result: LyricsRepository.Result,
        val explicitPick: Boolean,
    )

    @Serializable
    private data class CachedLyrics(
        val version: Int = CACHE_VERSION,
        val source: String,
        val lines: List<CachedLine>,
        val explicitPick: Boolean = false,
        val savedAtMs: Long = 0L,
    )

    @Serializable
    private data class CachedLine(
        val timeMs: Long,
        val text: String,
        val words: List<CachedWord> = emptyList(),
        val sungUntilMs: Long? = null,
        val background: CachedLine? = null,
        val alignment: String = LyricAlignment.Start.name,
    )

    @Serializable
    private data class CachedWord(
        val startMs: Long,
        val endMs: Long,
        val text: String,
        val syllables: List<CachedSyllable> = emptyList(),
    )

    @Serializable
    private data class CachedSyllable(
        val startMs: Long,
        val endMs: Long,
        val startChar: Int,
        val endChar: Int,
    )

    private val memory = object {
        private val lock = SynchronizedObject()
        private val entries = LinkedHashMap<String, Entry>()

        fun get(key: String): Entry? = synchronized(lock) {
            entries.remove(key)?.also { entries[key] = it }
        }

        fun put(key: String, value: Entry) = synchronized(lock) {
            entries.remove(key)
            entries[key] = value
            if (entries.size > MAX_MEMORY_ENTRIES) entries.remove(entries.keys.first())
        }
    }

    /** Fast in-memory check only (safe on main thread without disk I/O). */
    fun peek(videoId: String): Entry? {
        if (videoId.isBlank()) return null
        return memory.get(keyFor(videoId))
    }

    /** Reads cached lyrics from memory or persistent device storage. */
    suspend fun get(videoId: String): Entry? {
        if (videoId.isBlank()) return null
        val key = keyFor(videoId)
        memory.get(key)?.let { return it }
        val loaded = readDisk(key) ?: return null
        memory.put(key, loaded)
        return loaded
    }

    /** Persists non-empty lyrics to memory and persistent device storage. */
    suspend fun put(
        videoId: String,
        result: LyricsRepository.Result,
        explicitPick: Boolean = false,
    ) {
        if (videoId.isBlank() || result.lines.isEmpty()) return
        val key = keyFor(videoId)
        val entry = Entry(result = result, explicitPick = explicitPick)
        memory.put(key, entry)
        val dto = CachedLyrics(
            source = result.source.name,
            lines = result.lines.map { it.toCached() },
            explicitPick = explicitPick,
            savedAtMs = currentTimeMillis(),
        )
        writeDisk(key, dto)
    }

    private fun keyFor(videoId: String): String =
        sha256(videoId.encodeToByteArray())
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private suspend fun readDisk(key: String): Entry? = withContext(ioDispatcher) {
        diskMutex.withLock {
            val root = cacheDir ?: return@withLock null
            val file = root / CACHE_DIRECTORY / "$key.json.gz"
            if (!fs.exists(file)) return@withLock null
            runCatching {
                val dto = GzipSource(fs.source(file)).buffer().use {
                    json.decodeFromString<CachedLyrics>(it.readUtf8())
                }
                if (dto.version != CACHE_VERSION || dto.lines.isEmpty()) {
                    runCatching { fs.delete(file) }
                    return@withLock null
                }
                val source = runCatching { LyricsSource.valueOf(dto.source) }.getOrNull()
                    ?: run {
                        runCatching { fs.delete(file) }
                        return@withLock null
                    }
                touchFile(file)
                Entry(
                    result = LyricsRepository.Result(
                        source = source,
                        lines = dto.lines.map { it.toLine() },
                    ),
                    explicitPick = dto.explicitPick,
                )
            }.onFailure {
                runCatching { fs.delete(file) }
            }.getOrNull()
        }
    }

    private suspend fun writeDisk(key: String, value: CachedLyrics) =
        withContext(ioDispatcher + NonCancellable) {
            diskMutex.withLock {
                val root = cacheDir ?: return@withLock
                val directory = root / CACHE_DIRECTORY
                val destination = directory / "$key.json.gz"
                val temporary = directory / "$key.tmp"
                runCatching {
                    fs.createDirectories(directory)
                    GzipSink(fs.sink(temporary)).buffer().use {
                        it.writeUtf8(json.encodeToString(value))
                    }
                    fs.atomicMove(temporary, destination)
                    trimCache(directory)
                }.onFailure {
                    runCatching { fs.delete(temporary) }
                }
            }
        }

    private fun trimCache(directory: Path) {
        val files = fs.list(directory)
            .filter { it.name.endsWith(".gz") }
            .mapNotNull { file -> fs.metadataOrNull(file)?.let { file to it } }
            .sortedByDescending { it.second.lastModifiedAtMillis ?: 0L }
        var kept = 0L
        files.forEach { (file, meta) ->
            kept += meta.size ?: 0L
            if (kept > MAX_CACHE_BYTES) runCatching { fs.delete(file) }
        }
    }

    private fun LyricLine.toCached(): CachedLine = CachedLine(
        timeMs = timeMs,
        text = text,
        words = words.map { w ->
            CachedWord(
                startMs = w.startMs,
                endMs = w.endMs,
                text = w.text,
                syllables = w.syllables.map { s ->
                    CachedSyllable(
                        startMs = s.startMs,
                        endMs = s.endMs,
                        startChar = s.startChar,
                        endChar = s.endChar,
                    )
                },
            )
        },
        sungUntilMs = sungUntilMs,
        background = background?.toCached(),
        alignment = alignment.name,
    )

    private fun CachedLine.toLine(): LyricLine = LyricLine(
        timeMs = timeMs,
        text = text,
        words = words.map { w ->
            LyricWord(
                startMs = w.startMs,
                endMs = w.endMs,
                text = w.text,
                syllables = w.syllables.map { s ->
                    LyricSyllable(
                        startMs = s.startMs,
                        endMs = s.endMs,
                        startChar = s.startChar,
                        endChar = s.endChar,
                    )
                },
            )
        },
        sungUntilMs = sungUntilMs,
        background = background?.toLine(),
        alignment = if (alignment == LyricAlignment.End.name) LyricAlignment.End else LyricAlignment.Start,
    )
}
