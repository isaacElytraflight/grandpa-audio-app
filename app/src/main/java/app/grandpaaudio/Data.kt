package app.grandpaaudio

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import java.util.zip.ZipFile

/** Loads the bundled index (assets/library.json) once per process. */
object LibraryRepo {
    @Volatile private var cached: Library? = null

    fun get(context: Context): Library = cached ?: synchronized(this) {
        cached ?: Library.parse(
            context.applicationContext.assets.open("library.json").bufferedReader().use { it.readText() }
        ).also { cached = it }
    }
}

/** Offline copies live in app-specific storage: <external files>/audio/<iaId>/<file>. */
class AudioStore(context: Context) {
    private val app = context.applicationContext
    private val root: File = File(app.getExternalFilesDir(null) ?: app.filesDir, "audio")

    fun localFile(t: Track) = File(root, "${t.iaId}/${t.file}")

    /** A local copy counts only when complete (byte size matches Internet Archive metadata). */
    fun isDownloaded(t: Track): Boolean {
        val f = localFile(t)
        return f.isFile && (t.size <= 0 || f.length() == t.size)
    }

    fun uriFor(t: Track): Uri = if (isDownloaded(t)) Uri.fromFile(localFile(t)) else Uri.parse(t.remoteUrl)

    fun downloadedCount(tracks: List<Track>) = tracks.count { isDownloaded(it) }

    /**
     * Queues missing files with the system DownloadManager (shows its own progress
     * notification, survives app restarts). Returns how many files were queued.
     */
    fun download(tracks: List<Track>): Int {
        val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val inFlight = HashSet<String>()
        dm.query(
            DownloadManager.Query().setFilterByStatus(
                DownloadManager.STATUS_PENDING or DownloadManager.STATUS_RUNNING or DownloadManager.STATUS_PAUSED
            )
        )?.use { c ->
            val col = c.getColumnIndex(DownloadManager.COLUMN_URI)
            while (c.moveToNext()) if (col >= 0) c.getString(col)?.let { inFlight += it }
        }
        var queued = 0
        val canUseExternal = app.getExternalFilesDir(null) != null
        if (!canUseExternal) return 0
        for (t in tracks) {
            if (isDownloaded(t) || t.remoteUrl in inFlight) continue
            val f = localFile(t)
            f.parentFile?.mkdirs()
            if (f.exists()) f.delete() // stale partial copy
            val req = DownloadManager.Request(Uri.parse(t.remoteUrl))
                .setTitle("Grandpa Audio: ${t.title}")
                .setDescription("Saving for offline listening")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(app, null, "audio/${t.iaId}/${t.file}")
            dm.enqueue(req)
            queued++
        }
        return queued
    }
}

/** Remembers the last place in every work, plus which work was playing last. */
class PositionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("positions", Context.MODE_PRIVATE)

    fun save(mediaId: String, positionMs: Long) {
        val sep = mediaId.lastIndexOf(':')
        if (sep <= 0) return
        val work = mediaId.substring(0, sep)
        val idx = mediaId.substring(sep + 1).toIntOrNull() ?: return
        prefs.edit()
            .putString("last_work", work)
            .putInt("idx_$work", idx)
            .putLong("pos_$work", positionMs.coerceAtLeast(0))
            .apply()
    }

    fun lastWork(): String? = prefs.getString("last_work", null)
    fun index(work: String): Int = prefs.getInt("idx_$work", -1)
    fun position(work: String): Long = prefs.getLong("pos_$work", 0)

    fun saveTts(book: Int, chapter: Int) =
        prefs.edit().putInt("tts_book", book).putInt("tts_ch", chapter).apply()
    fun ttsBook() = prefs.getInt("tts_book", -1)
    fun ttsChapter() = prefs.getInt("tts_ch", 1)
}

/** Builds Media3 items. Shared by the activity and the playback service. */
object Playlists {
    fun item(context: Context, lib: Library, t: Track, store: AudioStore = AudioStore(context)): MediaItem {
        val work = lib.work(t.workId)
        val meta = MediaMetadata.Builder()
            .setTitle(t.title)
            .setArtist(work?.title)
            .setAlbumTitle(work?.title)
            .setTrackNumber(t.index + 1)
            .setTotalTrackCount(work?.tracks?.size)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
        return MediaItem.Builder()
            .setMediaId(t.mediaId)
            .setUri(store.uriFor(t))
            .setMimeType("audio/mpeg")
            .setMediaMetadata(meta)
            .build()
    }

    fun items(context: Context, lib: Library, work: Work): List<MediaItem> {
        val store = AudioStore(context)
        return work.tracks.map { item(context, lib, it, store) }
    }

    fun resolve(context: Context, mediaId: String?): MediaItem? {
        val lib = LibraryRepo.get(context)
        val t = lib.track(mediaId) ?: return null
        return item(context, lib, t)
    }
}

/**
 * Optional text source for the text-to-speech fallback: eBible.org's public-domain
 * ASV text, repacked as assets/asv_text.zip with entries "<bookIndex>_<chapter>.txt".
 */
object AsvText {
    private const val ASSET = "asv_text.zip"
    private const val VERSION = 1

    @Synchronized
    private fun zipFile(context: Context): File {
        val f = File(context.filesDir, "asv_text_v$VERSION.zip")
        if (!f.isFile || f.length() == 0L) {
            val tmp = File(context.filesDir, "asv_text.tmp")
            context.assets.open(ASSET).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(f)
        }
        return f
    }

    /** Lines to speak (book heading, "Chapter N.", then one verse per line). */
    fun chapter(context: Context, bookIndex: Int, chapter: Int): List<String> =
        ZipFile(zipFile(context)).use { z ->
            val e = z.getEntry("${bookIndex}_$chapter.txt") ?: return emptyList()
            z.getInputStream(e).bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() }
        }
}
