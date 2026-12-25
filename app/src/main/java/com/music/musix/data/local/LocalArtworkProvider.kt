package com.music.musix.data.local

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File

/**
 * The full-size cover of a song on the device, served as a content address.
 *
 * Android's `content://media/external/audio/albumart/<id>` is not the cover: it
 * is the album-art *thumbnail* cache, and it answers with a small recompressed
 * picture — 320px on this phone, visibly soft in the 500px player. The real
 * picture is embedded in the file, and nothing in MediaStore exposes it.
 *
 * A custom `localart:` scheme would be the obvious answer for the image loader,
 * and it is wrong: the artwork address travels in the media metadata, so the
 * player, the media notification and the lock screen all read it too — and each
 * of them rejects an unknown scheme (`unknown protocol: localart`) and draws
 * nothing. Everything on this platform already knows how to read `content://`,
 * so that is what this returns.
 *
 * The bytes are produced on demand and cached as a file, so a 3000px scan is
 * read once, not once per row.
 */
class LocalArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val context = context ?: return null
        val track = uri.lastPathSegment?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
        val file = cachedFile(context, track) ?: return null
        return runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull()
    }

    /**
     * Name and size of the cached picture, without making one.
     *
     * `query` is answered on the caller's thread, and the media session asks it
     * on the app's main thread. Producing the picture here (a full decode of a
     * 3000px scan) froze the UI during playback, so that work stays in
     * [openFile], where the image loader runs it on a background thread.
     */
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val context = context ?: return MatrixCursor(emptyArray())
        val track = uri.lastPathSegment?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val name = track?.let { LocalArtwork.cacheName(it) }
        val file = name?.let { File(LocalArtwork.cacheDir(context), it) }?.takeIf { it.isFile && it.length() > 0 }
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            if (name != null) {
                addRow(columns.map { column ->
                    when (column) {
                        OpenableColumns.DISPLAY_NAME -> name
                        OpenableColumns.SIZE -> file?.length() ?: 0L
                        else -> null
                    }
                })
            }
        }
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun cachedFile(context: Context, track: Uri): File? {
        val dir = LocalArtwork.cacheDir(context)
        val file = File(dir, LocalArtwork.cacheName(track))
        if (file.isFile && file.length() > 0) return file
        val picture = LocalArtwork.readPicture(context, track) ?: return null
        // Bounded once, here, so every reader afterwards decodes a picture sized
        // for the screen instead of a 3000px scan per row and per playback.
        val bytes = LocalArtwork.bounded(picture)
        return runCatching {
            dir.mkdirs()
            // Written beside and renamed, so a half-written file is never served.
            val partial = File(dir, file.name + ".part")
            partial.writeBytes(bytes)
            if (!partial.renameTo(file)) {
                partial.delete()
                return null
            }
            LocalArtwork.prune(dir)
            file
        }.getOrNull()
    }
}

/**
 * Where the library points a local song's artwork, and how those bytes are read.
 */
object LocalArtwork {

    /** The authority this app declares for [LocalArtworkProvider]. */
    fun authority(context: Context): String = context.packageName + ".localart"

    /**
     * The artwork address for [localUri] — the song's own URI, encoded as the
     * one path segment of a content address this app serves.
     */
    fun urlFor(context: Context, localUri: String): String =
        "content://${authority(context)}/${Uri.encode(localUri)}"

    internal fun cacheDir(context: Context): File = File(context.cacheDir, "artcache")

    internal fun cacheName(track: Uri): String {
        val digest = java.security.MessageDigest.getInstance("SHA-1")
            .digest(track.toString().toByteArray())
        // The suffix names the size rule that produced the file: untagged files
        // were full scans, and reusing one would serve the old cost forever.
        return digest.joinToString("") { "%02x".format(it) } + "-$MAX_SIDE_PX.img"
    }

    /**
     * The picture, in the order a desktop player would look: the one embedded
     * in the file, then a cover image stored beside it, then what the media
     * scanner kept, and Android's thumbnail last — a small cover beats a blank
     * square, which is what a song with no readable picture used to get.
     */
    internal fun readPicture(context: Context, track: Uri): ByteArray? =
        embeddedPicture(context, track)
            ?: folderCover(context, track)
            ?: scannerCover(context, track)
            ?: thumbnail(context, track)

    /** The picture the file carries, at its own size. */
    private fun embeddedPicture(context: Context, track: Uri): ByteArray? {
        // A content row is opened by descriptor first: some providers answer
        // `setDataSource(context, uri)` with nothing and hand the same bytes
        // over happily through an fd.
        runCatching {
            context.contentResolver.openFileDescriptor(track, "r")?.use { fd ->
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(fd.fileDescriptor)
                    retriever.embeddedPicture
                } finally {
                    retriever.release()
                }
            }
        }.getOrNull()?.let { if (it.isNotEmpty()) return it }
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, track)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * A cover image stored beside the audio file, which is how album folders
     * are usually kept.
     */
    private fun folderCover(context: Context, track: Uri): ByteArray? {
        val path = when (track.scheme) {
            "file" -> track.path
            else -> filePathOf(context, track)
        } ?: return null
        val dir = File(path).parentFile ?: return null
        val names = listOf("cover", "folder", "front", "album", "albumart", "artwork")
            .flatMap { name -> listOf("$name.jpg", "$name.jpeg", "$name.png", "$name.webp") }
        for (name in names) {
            val file = File(dir, name)
            if (file.isFile && file.length() > 0) return runCatching { file.readBytes() }.getOrNull()
        }
        return null
    }

    /**
     * The file behind a `content://` audio row. `DATA` is deprecated but still
     * answered by every provider that indexes a real file.
     */
    private fun filePathOf(context: Context, track: Uri): String? = runCatching {
        context.contentResolver.query(track, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** The path of the picture the media scanner saved for this album. */
    private fun scannerCover(context: Context, track: Uri): ByteArray? {
        val albumId = albumIdOf(context, track) ?: return null
        return runCatching {
            context.contentResolver.query(
                ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId),
                arrayOf(MediaStore.Audio.Albums.ALBUM_ART),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.let { path ->
                    File(path).takeIf { it.isFile && it.length() > 0 }?.readBytes()
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** Android's own thumbnail: small, but better than a blank square. */
    private fun thumbnail(context: Context, track: Uri): ByteArray? {
        val albumId = albumIdOf(context, track) ?: return null
        val artUri = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId,
        )
        return runCatching {
            context.contentResolver.openInputStream(artUri)?.use { it.readBytes() }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** The album the track belongs to, read from MediaStore. */
    private fun albumIdOf(context: Context, track: Uri): Long? = runCatching {
        context.contentResolver.query(
            track,
            arrayOf(MediaStore.Audio.Media.ALBUM_ID),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0).takeIf { it > 0 } else null
        }
    }.getOrNull()

    /**
     * [bytes] re-encoded no larger than [MAX_SIDE_PX] on its longest side.
     *
     * Keeps the detail the player shows (it draws the cover at about 500px on
     * this phone) while removing the cost a full scan carries: a multi-megabyte
     * decode and a 3000px texture upload on every appearance of the row. A
     * picture already inside the bound is passed through unchanged.
     */
    internal fun bounded(bytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= MAX_SIDE_PX) return bytes
        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit(longest / MAX_SIDE_PX).coerceAtLeast(1)
        }
        val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }.getOrNull()
            ?: return bytes
        val scale = MAX_SIDE_PX.toFloat() / maxOf(decoded.width, decoded.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        val out = java.io.ByteArrayOutputStream()
        val wrote = runCatching { scaled.compress(Bitmap.CompressFormat.JPEG, 92, out) }.getOrDefault(false)
        scaled.recycle()
        return if (wrote && out.size() > 0) out.toByteArray() else bytes
    }

    /**
     * Old entries are dropped once the folder grows: a cover is worth keeping
     * between runs, and not worth keeping for every file ever played.
     */
    internal fun prune(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_CACHED) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED)
            .forEach { it.delete() }
    }

    private const val MAX_CACHED = 400

    /** Longest side of a cached cover. The player draws it at about 500px; 1440 leaves room for a tablet. */
    private const val MAX_SIDE_PX = 1440
}
