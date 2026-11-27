package app.grandpaaudio

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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

/** Offline copies live in app-specific storage: <external files>/audio/<localPath>. */
class AudioStore(context: Context) {
    private val app = context.applicationContext
    private val root: File = File(app.getExternalFilesDir(null) ?: app.filesDir, "audio")

    fun localFile(t: Track) = File(root, t.localPath)

    /**
     * A local copy counts only when complete: the byte size matches the Internet Archive
     * metadata, or (Bible chapters, size unknown) the download finished and was renamed
     * from ".part" to its final name.
     */
    fun isDownloaded(t: Track): Boolean {
        val f = localFile(t)
        return f.isFile && if (t.size > 0) f.length() == t.size else f.length() > 0
    }

    /** Bible chapters always go through asv:// so the player can fall back to the phone voice. */
    fun uriFor(t: Track): Uri = t.playUri?.let(Uri::parse)
        ?: if (isDownloaded(t)) Uri.fromFile(localFile(t)) else Uri.parse(t.remoteUrl)

    fun downloadedCount(tracks: List<Track>) = tracks.count { isDownloaded(it) }

    /**
     * Queues missing files with the system DownloadManager (shows its own progress
     * notification, survives app restarts). Returns how many files were queued.
     */
    fun download(tracks: List<Track>): Int {
        if (app.getExternalFilesDir(null) == null) return 0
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
        for (t in tracks) {
            if (isDownloaded(t) || t.remoteUrl in inFlight) continue
            val f = localFile(t)
            f.parentFile?.mkdirs()
            if (f.exists()) f.delete() // stale partial copy
            // Unknown-size files download under a temporary name and are renamed when complete.
            val dest = if (t.size > 0) t.localPath else t.localPath + PART
            File(root, dest).delete()
            val req = DownloadManager.Request(Uri.parse(t.remoteUrl))
                .setTitle("Grandpa Audio: ${t.title}")
                .setDescription("Saving for offline listening")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(app, null, "audio/$dest")
            dm.enqueue(req)
            queued++
        }
        return queued
    }

    /** Rename finished ".part" downloads into place and clear failed ones (e.g. chapters not recorded yet). */
    fun finalizeCompleted() {
        val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return
        runCatching {
            dm.query(
                DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL or DownloadManager.STATUS_FAILED)
            )?.use { c ->
                val idCol = c.getColumnIndex(DownloadManager.COLUMN_ID)
                val stCol = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val locCol = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val failed = ArrayList<Long>()
                while (c.moveToNext()) {
                    val status = c.getInt(stCol)
                    if (status == DownloadManager.STATUS_FAILED) { failed += c.getLong(idCol); continue }
                    val path = c.getString(locCol)?.let { Uri.parse(it).path } ?: continue
                    if (!path.endsWith(PART)) continue
                    val part = File(path)
                    if (part.isFile && part.length() > 0) part.renameTo(File(path.removeSuffix(PART)))
                }
                if (failed.isNotEmpty()) dm.remove(*failed.toLongArray())
            }
        }
    }

    /** v1.0.0 kept the old multi-chapter LibriVox Bible here; it is no longer used. */
    fun deleteLegacyBible() {
        File(root, "bible_asv_complete_2112_librivox").takeIf { it.exists() }?.deleteRecursively()
    }

    companion object { const val PART = ".part" }
}

/** Finishes Bible downloads (rename .part -> .mp3) as soon as Android reports them done. */
class DownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val pending = goAsync()
        Thread {
            try { AudioStore(context).finalizeCompleted() } finally { pending.finish() }
        }.start()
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

    /** Saved Bible chapter index, carrying over a v1.0.0 place in the old LibriVox Bible ("asv"). */
    fun bibleIndex(lib: Library): Int {
        val now = index(lib.bible.id)
        if (now >= 0) return now
        val old = index("asv")
        return if (old >= 0) lib.legacyAsvToChapterIndex(old) else -1
    }

    /** Where to resume on launch / headset play: (work, index, positionMs). */
    fun resumeTarget(lib: Library): Triple<Work, Int, Long> {
        val last = lastWork()
        if (last == "asv") return Triple(lib.bible, bibleIndex(lib).coerceAtLeast(0), 0L)
        val work = last?.let { lib.work(it) } ?: lib.bible
        val idx = (if (work === lib.bible) bibleIndex(lib) else index(work.id)).coerceIn(0, work.tracks.size - 1)
        return Triple(work, idx, if (index(work.id) >= 0) position(work.id) else 0L)
    }
}

/** Builds Media3 items. Shared by the activity and the playback service. */
object Playlists {
    fun item(lib: Library, t: Track, store: AudioStore): MediaItem {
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
        val b = MediaItem.Builder()
            .setMediaId(t.mediaId)
            .setUri(store.uriFor(t))
            .setMediaMetadata(meta)
        if (t.playUri == null) b.setMimeType("audio/mpeg") // Bible and Kokoro books may be MP3 or a phone-voice WAV
        return b.build()
    }

    fun items(context: Context, lib: Library, work: Work): List<MediaItem> {
        val store = AudioStore(context)
        return work.tracks.map { item(lib, it, store) }
    }

    fun resolve(context: Context, mediaId: String?): MediaItem? {
        val lib = LibraryRepo.get(context)
        val t = lib.track(mediaId) ?: return null
        return item(lib, t, AudioStore(context))
    }
}

/** A text bundle in assets, copied once to app storage so it can be read as a zip. */
class TextBundle(private val asset: String, private val version: Int) {
    @Synchronized
    private fun zipFile(context: Context): File {
        val base = asset.removeSuffix(".zip")
        val f = File(context.filesDir, "${base}_v$version.zip")
        if (!f.isFile || f.length() == 0L) {
            val tmp = File(context.filesDir, "$base.tmp")
            context.assets.open(asset).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(f)
            // remove copies from older versions
            context.filesDir.listFiles { x -> x.name.startsWith("${base}_v") && x != f }?.forEach { it.delete() }
        }
        return f
    }

    /** Non-empty trimmed lines of one entry, or empty when the entry is missing. */
    fun lines(context: Context, entry: String): List<String> =
        ZipFile(zipFile(context)).use { z ->
            val e = z.getEntry(entry) ?: return emptyList()
            z.getInputStream(e).bufferedReader().readLines()
                .map { it.replace("\uFEFF", "").trim() }.filter { it.isNotEmpty() }
        }
}

/**
 * Text for the phone-voice fallback: eBible.org's public-domain ASV text, repacked as
 * assets/asv_text.zip with entries "<bookIndex>_<chapter>.txt".
 */
object AsvText {
    private val bundle = TextBundle("asv_text.zip", 1)

    /** Lines to speak (book heading, "Chapter N.", then one verse per line). */
    fun chapter(context: Context, bookIndex: Int, chapter: Int): List<String> =
        bundle.lines(context, "${bookIndex}_$chapter.txt")
}

/**
 * Text of the public-domain Ellen White books, for the phone-voice fallback: assets/egw_text.zip,
 * entries "<workId>/<chapter index>.txt", one paragraph per line.
 */
object EgwText {
    private val bundle = TextBundle("egw_text.zip", 1)

    fun chapter(context: Context, workId: String, index: Int): List<String> =
        bundle.lines(context, "$workId/$index.txt")
}
