package app.grandpaaudio

import org.json.JSONObject

/** One playable MP3 (an ASV multi-chapter file, or one Ellen White chapter). */
data class Track(
    val workId: String,
    val index: Int,
    val iaId: String,
    val file: String,
    val size: Long,
    val seconds: Int,
    /** Short label shown on screen, e.g. "Genesis 1–14" or "3. Repentance". */
    val title: String,
    /** Label for TalkBack / announcements, e.g. "Genesis, chapters 1 to 14". */
    val spoken: String,
) {
    val mediaId: String get() = "$workId:$index"
    val remoteUrl: String get() = "https://archive.org/download/$iaId/$file"
}

/** A collection played as one playlist: the whole ASV Bible, or one Ellen White book. */
data class Work(
    val id: String,
    val title: String,
    val iaId: String,
    val credit: String,
    val tracks: List<Track>,
) {
    val totalBytes: Long get() = tracks.sumOf { it.size }
}

data class BibleBook(val index: Int, val name: String, val chapters: Int)

/** Which chapters of which Bible book a given ASV file covers. */
data class AsvRange(val trackIndex: Int, val bookIndex: Int, val start: Int, val end: Int) {
    fun contains(bookIndex: Int, chapter: Int) =
        this.bookIndex == bookIndex && chapter in start..end
}

class Library(
    val bible: Work,
    val books: List<BibleBook>,
    val ranges: List<AsvRange>,
    val egw: List<Work>,
) {
    val works: List<Work> = listOf(bible) + egw

    fun work(id: String): Work? = works.firstOrNull { it.id == id }

    /** Index into [bible].tracks of the file that contains [bookIndex] chapter [chapter], or -1. */
    fun trackForChapter(bookIndex: Int, chapter: Int): Int =
        ranges.firstOrNull { it.contains(bookIndex, chapter) }?.trackIndex ?: -1

    /** All ASV files that cover any part of a book, in order. */
    fun tracksForBook(bookIndex: Int): List<Track> =
        ranges.filter { it.bookIndex == bookIndex }.map { bible.tracks[it.trackIndex] }

    fun rangeOf(trackIndex: Int): AsvRange? = ranges.getOrNull(trackIndex)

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
        fun parse(json: String): Library {
            val root = JSONObject(json)
            val b = root.getJSONObject("bible")
            val booksJson = b.getJSONArray("books")
            val books = (0 until booksJson.length()).map {
                val o = booksJson.getJSONObject(it)
                BibleBook(it, o.getString("name"), o.getInt("chapters"))
            }
            val byName = books.associateBy { it.name }
            val bibleId = b.getString("id")
            val bibleIa = b.getString("iaId")
            val tj = b.getJSONArray("tracks")
            val tracks = ArrayList<Track>()
            val ranges = ArrayList<AsvRange>()
            for (i in 0 until tj.length()) {
                val o = tj.getJSONObject(i)
                val book = byName[o.getString("book")]
                    ?: error("Unknown book ${o.getString("book")}")
                val s = o.getInt("start")
                val e = o.getInt("end")
                ranges += AsvRange(i, book.index, s, e)
                tracks += Track(
                    workId = bibleId, index = i, iaId = bibleIa,
                    file = o.getString("file"), size = o.optLong("size"),
                    seconds = o.optInt("seconds"),
                    title = Labels.rangeTitle(book, s, e),
                    spoken = Labels.rangeSpoken(book, s, e),
                )
            }
            val bible = Work(bibleId, b.getString("title"), bibleIa, b.optString("credit"), tracks)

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
                    Track(
                        workId = id, index = ci, iaId = ia, file = c.getString("file"),
                        size = c.optLong("size"), seconds = c.optInt("seconds"),
                        title = Labels.chapterTitle(n, t), spoken = Labels.chapterSpoken(n, t),
                    )
                }
                Work(id, w.getString("title"), ia, w.optString("credit"), ch)
            }
            return Library(bible, books, ranges, egw)
        }
    }
}

object Labels {
    fun rangeTitle(book: BibleBook, start: Int, end: Int): String = when {
        book.chapters == 1 -> book.name
        start == end -> "${book.name} $start"
        else -> "${book.name} $start–$end"
    }

    fun rangeSpoken(book: BibleBook, start: Int, end: Int): String = when {
        book.chapters == 1 -> book.name
        start == end -> "${book.name}, chapter $start"
        else -> "${book.name}, chapters $start to $end"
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

    /** Next Bible chapter as (bookIndex, chapter), crossing into the next book. */
    fun nextChapter(books: List<BibleBook>, bookIndex: Int, chapter: Int): Pair<Int, Int>? {
        val b = books.getOrNull(bookIndex) ?: return null
        if (chapter < b.chapters) return bookIndex to chapter + 1
        return if (bookIndex + 1 < books.size) (bookIndex + 1) to 1 else null
    }

    fun previousChapter(books: List<BibleBook>, bookIndex: Int, chapter: Int): Pair<Int, Int>? {
        if (chapter > 1) return bookIndex to chapter - 1
        val pb = books.getOrNull(bookIndex - 1) ?: return null
        return pb.index to pb.chapters
    }
}
