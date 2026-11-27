package app.grandpaaudio

import org.json.JSONObject

/** One playable item: a Bible chapter, or one Ellen White chapter recording. */
data class Track(
    val workId: String,
    val index: Int,
    /** Short label shown on screen, e.g. "John 3" or "3. Repentance". */
    val title: String,
    /** Label for TalkBack / announcements, e.g. "John, chapter 3". */
    val spoken: String,
    /** Where the MP3 lives online. */
    val remoteUrl: String,
    /** Offline copy path, relative to the app's audio folder. */
    val localPath: String,
    /** Expected byte size (0 = unknown). */
    val size: Long = 0,
    val seconds: Int = 0,
    /** Bible only: 0-based book index and 1-based chapter; -1 / 0 otherwise. */
    val bookIndex: Int = -1,
    val chapter: Int = 0,
    /** Kokoro-read Ellen White chapter with bundled text, so the phone voice can read it if the MP3 is unavailable. */
    val hasText: Boolean = false,
) {
    val mediaId: String get() = "$workId:$index"
    val isBible: Boolean get() = bookIndex >= 0
    /** URI handed to the player. Bible chapters use asv://book/chapter so the app can fall back to the phone voice. */
    val playUri: String? get() = when {
        isBible -> "asv://$bookIndex/$chapter"
        hasText -> "egw://work/$workId/$index"
        else -> null
    }
}

/** A collection played as one playlist: the whole Bible, or one Ellen White book. */
data class Work(
    val id: String,
    val title: String,
    val credit: String,
    val tracks: List<Track>,
    /** Earlier LibriVox recording of a book that now has a chapter-by-chapter Kokoro edition (kept under "Older recordings"). */
    val older: Boolean = false,
) {
    val totalBytes: Long get() = tracks.sumOf { Labels.estimatedBytes(it) ?: 0L }
}

data class BibleBook(val index: Int, val name: String, val chapters: Int)

class Library(
    val bible: Work,
    val books: List<BibleBook>,
    /** Public-domain Ellen White books read chapter by chapter with the Kokoro voice (hosted on GitHub). */
    val egwTts: List<Work>,
    /** LibriVox recordings (Internet Archive). */
    val egw: List<Work>,
    /** v1.0.0 LibriVox file index -> (bookIndex, first chapter), to carry over a saved place. */
    private val legacyAsvStarts: List<Pair<Int, Int>> = emptyList(),
) {
    val works: List<Work> = listOf(bible) + egwTts + egw
    /** Ellen White books to list: Kokoro editions first, then LibriVox books that have no Kokoro edition. */
    val egwShown: List<Work> get() = egwTts + egw.filterNot { it.older }
    val egwOlder: List<Work> get() = egw.filter { it.older }
    private val firstIndexOfBook: IntArray = IntArray(books.size).also { arr ->
        var acc = 0
        books.forEachIndexed { i, b -> arr[i] = acc; acc += b.chapters }
    }

    fun work(id: String): Work? = works.firstOrNull { it.id == id }

    /** Index into [bible].tracks of a chapter, or -1. */
    fun trackForChapter(bookIndex: Int, chapter: Int): Int {
        val b = books.getOrNull(bookIndex) ?: return -1
        if (chapter !in 1..b.chapters) return -1
        return firstIndexOfBook[bookIndex] + chapter - 1
    }

    fun tracksForBook(bookIndex: Int): List<Track> {
        val b = books.getOrNull(bookIndex) ?: return emptyList()
        val start = firstIndexOfBook[bookIndex]
        return bible.tracks.subList(start, start + b.chapters)
    }

    /** Bible index for a saved v1.0.0 LibriVox file index, or -1. */
    fun legacyAsvToChapterIndex(fileIndex: Int): Int =
        legacyAsvStarts.getOrNull(fileIndex)?.let { trackForChapter(it.first, it.second) } ?: -1

    /** Resolve "workId:index" media ids. */
    fun track(mediaId: String?): Track? {
        if (mediaId == null) return null
        val sep = mediaId.lastIndexOf(':')
        if (sep <= 0) return null
        val w = work(mediaId.substring(0, sep)) ?: return null
        val i = mediaId.substring(sep + 1).toIntOrNull() ?: return null
        return w.tracks.getOrNull(i)
    }

    companion object {
        const val NT_FIRST_BOOK = 39 // Matthew

        fun bibleFileName(bookIndex: Int, chapter: Int) = "asv-%02d-%03d.mp3".format(bookIndex + 1, chapter)

        fun parse(json: String): Library {
            val root = JSONObject(json)
            val b = root.getJSONObject("bible")
            val bibleId = b.getString("id")
            val ot = b.getString("otBaseUrl")
            val nt = b.getString("ntBaseUrl")
            val booksJson = b.getJSONArray("books")
            val books = (0 until booksJson.length()).map {
                val o = booksJson.getJSONObject(it)
                BibleBook(it, o.getString("name"), o.getInt("chapters"))
            }
            val tracks = ArrayList<Track>(1189)
            for (book in books) for (ch in 1..book.chapters) {
                val file = bibleFileName(book.index, ch)
                tracks += Track(
                    workId = bibleId, index = tracks.size,
                    title = Labels.chapterOfBook(book, ch), spoken = Labels.chapterOfBookSpoken(book, ch),
                    remoteUrl = (if (book.index < NT_FIRST_BOOK) ot else nt) + file,
                    localPath = "asv-kokoro/$file",
                    bookIndex = book.index, chapter = ch,
                )
            }
            val bible = Work(bibleId, b.getString("title"), b.optString("credit"), tracks)
            val legacy = b.optJSONArray("legacyAsvStarts")?.let { arr ->
                (0 until arr.length()).map { arr.getJSONArray(it).let { p -> p.getInt(0) to p.getInt(1) } }
            } ?: emptyList()

            val base = root.optString("baseUrl", "https://archive.org/download/")
            val ej = root.getJSONArray("egw")
            val egw = (0 until ej.length()).map { wi ->
                val w = ej.getJSONObject(wi)
                val id = w.getString("id")
                val ia = w.getString("iaId")
                val cj = w.getJSONArray("chapters")
                val ch = (0 until cj.length()).map { ci ->
                    val c = cj.getJSONObject(ci)
                    val n = c.optInt("number", ci + 1)
                    val t = c.getString("title")
                    val file = c.getString("file")
                    Track(
                        workId = id, index = ci,
                        title = Labels.chapterTitle(n, t), spoken = Labels.chapterSpoken(n, t),
                        remoteUrl = "$base$ia/$file", localPath = "$ia/$file",
                        size = c.optLong("size"), seconds = c.optInt("seconds"),
                    )
                }
                Work(id, w.getString("title"), w.optString("credit"), ch, older = w.optBoolean("older"))
            }
            val tj = root.optJSONArray("egwTts")
            val tts = (0 until (tj?.length() ?: 0)).map { wi ->
                val w = tj!!.getJSONObject(wi)
                val id = w.getString("id")
                val dl = w.getString("baseUrl")
                val cj = w.getJSONArray("chapters")
                val ch = (0 until cj.length()).map { ci ->
                    val c = cj.getJSONObject(ci)
                    val n = c.getInt("number")
                    val t = c.getString("title")
                    val file = "$id-%03d.mp3".format(ci)
                    Track(
                        workId = id, index = ci,
                        title = Labels.chapterTitle(n, t), spoken = Labels.chapterSpoken(n, t),
                        remoteUrl = dl + file, localPath = "egw-kokoro/$file",
                        seconds = c.optInt("seconds"), hasText = true,
                    )
                }
                Work(id, w.getString("title"), w.optString("credit"), ch)
            }
            return Library(bible, books, tts, egw, legacy)
        }
    }
}

object Labels {
    fun chapterOfBook(book: BibleBook, chapter: Int) =
        if (book.chapters == 1) book.name else "${book.name} $chapter"

    fun chapterOfBookSpoken(book: BibleBook, chapter: Int) =
        if (book.chapters == 1) book.name else "${book.name}, chapter $chapter"

    /** Known size, else an estimate from the length (48 kbps MP3 = 6,000 bytes a second), else null. */
    fun estimatedBytes(t: Track): Long? = when {
        t.size > 0 -> t.size
        t.seconds > 0 -> t.seconds * 6_000L
        else -> null
    }

    fun chapterTitle(number: Int, title: String) = if (number <= 0) title else "$number. $title"
    fun chapterSpoken(number: Int, title: String) = if (number <= 0) title else "Chapter $number, $title"

    /** "12:03" or "1:08:04". */
    fun duration(totalSeconds: Long): String {
        val s = if (totalSeconds < 0) 0 else totalSeconds
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    /** Words for TalkBack, e.g. "1 hour 8 minutes". */
    fun spokenDuration(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val parts = ArrayList<String>()
        if (h > 0) parts += if (h == 1L) "1 hour" else "$h hours"
        parts += if (m == 1L) "1 minute" else "$m minutes"
        return parts.joinToString(" ")
    }

    fun megabytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "%.0f MB".format(mb)
    }
}

/** Next/previous across a playlist; null means "no more in that direction". */
object Nav {
    fun next(index: Int, size: Int): Int? = if (index + 1 < size) index + 1 else null
    fun previous(index: Int): Int? = if (index > 0) index - 1 else null
}

/** Splits chapter lines into chunks no longer than [maxChars] (for TextToSpeech's input limit). */
object TextChunks {
    fun split(lines: List<String>, maxChars: Int): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() { if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() } }
        for (raw in lines) {
            var line = raw.trim()
            if (line.isEmpty()) continue
            while (line.length > maxChars) { // a single very long verse: cut at a space
                flush()
                val cut = line.lastIndexOf(' ', maxChars).takeIf { it > 0 } ?: maxChars
                out += line.substring(0, cut)
                line = line.substring(cut).trim()
            }
            if (cur.isNotEmpty() && cur.length + 1 + line.length > maxChars) flush()
            if (cur.isNotEmpty()) cur.append('\n')
            cur.append(line)
        }
        flush()
        return out
    }
}
