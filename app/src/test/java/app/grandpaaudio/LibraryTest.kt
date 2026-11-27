package app.grandpaaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/** Tests run against the real bundled index (app/src/main/assets/library.json). */
class LibraryTest {
    companion object {
        lateinit var lib: Library

        @BeforeClass @JvmStatic
        fun load() {
            val f = listOf("src/main/assets/library.json", "app/src/main/assets/library.json")
                .map(::File).first { it.isFile }
            lib = Library.parse(f.readText())
        }
    }

    private fun book(name: String) = lib.books.first { it.name == name }.index

    @Test fun has66BooksAnd1189Chapters() {
        assertEquals(66, lib.books.size)
        assertEquals(1189, lib.books.sumOf { it.chapters })
        assertEquals(129, lib.bible.tracks.size)
    }

    @Test fun everyBibleChapterMapsToExactlyOneFile() {
        for (b in lib.books) for (ch in 1..b.chapters) {
            val hits = lib.ranges.count { it.contains(b.index, ch) }
            assertEquals("${b.name} $ch", 1, hits)
        }
    }

    @Test fun rangesAreInOrderAndContiguous() {
        var prev: AsvRange? = null
        for (r in lib.ranges) {
            val p = prev
            if (p == null) { assertEquals(0, r.bookIndex); assertEquals(1, r.start) }
            else if (p.bookIndex == r.bookIndex) assertEquals(p.end + 1, r.start)
            else { assertEquals(p.bookIndex + 1, r.bookIndex); assertEquals(lib.books[p.bookIndex].chapters, p.end); assertEquals(1, r.start) }
            prev = r
        }
        assertEquals(22, prev!!.end)
    }

    @Test fun knownFileMappingsMatchArchiveTitles() {
        // From archive.org titles: "001 - Genesis 1-14", "044 - Ezra", "099 - John 1-8", "100 - John 9-18"
        assertEquals("bible_001_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("Genesis"), 3)].file)
        assertEquals("bible_002_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("Genesis"), 15)].file)
        assertEquals("bible_044_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("Ezra"), 10)].file)
        assertEquals("bible_099_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("John"), 3)].file)
        assertEquals("bible_100_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("John"), 9)].file)
        assertEquals("bible_056_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("Psalms"), 150)].file)
        assertEquals("bible_129_asv_64kb.mp3", lib.bible.tracks[lib.trackForChapter(book("Revelation"), 22)].file)
        assertEquals(-1, lib.trackForChapter(book("Jude"), 2))
    }

    @Test fun labels() {
        assertEquals("Genesis 1–14", lib.bible.tracks[0].title)
        assertEquals("Genesis, chapters 1 to 14", lib.bible.tracks[0].spoken)
        assertEquals("Obadiah", lib.bible.tracks[81].title)
        assertEquals("1:08:04", Labels.duration(4084))
        assertEquals("5:07", Labels.duration(307))
        assertEquals("1 hour 8 minutes", Labels.spokenDuration(4084))
    }

    @Test fun egwBooksHaveExpectedChapterCounts() {
        val counts = lib.egw.associate { it.id to it.tracks.size }
        assertEquals(13, counts["steps_to_christ"])
        assertEquals(87, counts["desire_of_ages"])
        assertEquals(45, counts["great_controversy"])
        assertEquals(32, counts["christs_object_lessons"])
        assertEquals(35, counts["education"])
        val stc = lib.work("steps_to_christ")!!
        assertEquals("https://archive.org/download/steps_to_christ_1001_librivox/stepstochrist_01_white_64kb.mp3", stc.tracks[0].remoteUrl)
        assertEquals("Preface", lib.work("christs_object_lessons")!!.tracks[0].title)
        assertTrue(lib.works.all { w -> w.tracks.all { it.file.endsWith("_64kb.mp3") && it.size > 0 } })
    }

    @Test fun mediaIdRoundTrip() {
        for (w in lib.works) for (t in w.tracks) assertEquals(t, lib.track(t.mediaId))
        assertNull(lib.track("nope:1"))
        assertNull(lib.track("asv:999"))
        assertNull(lib.track(null))
    }

    @Test fun navigation() {
        assertEquals(1, Nav.next(0, 129))
        assertNull(Nav.next(128, 129))
        assertNull(Nav.previous(0))
        assertEquals(4, Nav.previous(5))
        val gen = book("Genesis"); val exo = book("Exodus"); val rev = book("Revelation")
        assertEquals(exo to 1, Nav.nextChapter(lib.books, gen, 50))
        assertEquals(gen to 50, Nav.previousChapter(lib.books, exo, 1))
        assertNull(Nav.nextChapter(lib.books, rev, 22))
        assertNull(Nav.previousChapter(lib.books, gen, 1))
    }

    @Test fun ttsTextCoversEveryChapter() {
        val f = listOf("src/main/assets/asv_text.zip", "app/src/main/assets/asv_text.zip").map(::File).first { it.isFile }
        java.util.zip.ZipFile(f).use { z ->
            for (b in lib.books) for (ch in 1..b.chapters) assertTrue("${b.name} $ch", z.getEntry("${b.index}_$ch.txt") != null)
        }
    }
}
