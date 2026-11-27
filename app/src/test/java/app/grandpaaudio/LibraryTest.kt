package app.grandpaaudio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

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

    @Test fun bibleIsOneItemPerChapter() {
        assertEquals(66, lib.books.size)
        assertEquals(1189, lib.bible.tracks.size)
        assertEquals(lib.books.sumOf { it.chapters }, lib.bible.tracks.size)
        lib.bible.tracks.forEachIndexed { i, t ->
            assertEquals(i, t.index)
            assertEquals(i, lib.trackForChapter(t.bookIndex, t.chapter))
        }
        assertTrue(lib.bible.tracks.none { "librivox" in it.remoteUrl || "archive.org" in it.remoteUrl })
    }

    @Test fun chapterLookupAndUrls() {
        val j3 = lib.bible.tracks[lib.trackForChapter(book("John"), 3)]
        assertEquals("John 3", j3.title)
        assertEquals("John, chapter 3", j3.spoken)
        assertEquals("asv://42/3", j3.playUri)
        assertEquals("https://github.com/isaacElytraflight/grandpa-audio-app/releases/download/bible-audio-nt-v1/asv-43-003.mp3", j3.remoteUrl)
        assertEquals("asv-kokoro/asv-43-003.mp3", j3.localPath)
        val g1 = lib.bible.tracks[0]
        assertEquals("https://github.com/isaacElytraflight/grandpa-audio-app/releases/download/bible-audio-ot-v1/asv-01-001.mp3", g1.remoteUrl)
        assertEquals("Obadiah", lib.bible.tracks[lib.trackForChapter(book("Obadiah"), 1)].title)
        assertEquals(-1, lib.trackForChapter(book("Jude"), 2))
        assertEquals(-1, lib.trackForChapter(book("Genesis"), 0))
        assertEquals(1188, lib.trackForChapter(book("Revelation"), 22))
        assertEquals(150, lib.tracksForBook(book("Psalms")).size)
    }

    @Test fun nextAndPreviousCrossBooksChapterByChapter() {
        val gen50 = lib.trackForChapter(book("Genesis"), 50)
        val next = lib.bible.tracks[Nav.next(gen50, lib.bible.tracks.size)!!]
        assertEquals("Exodus 1", next.title)
        val mal4 = lib.trackForChapter(book("Malachi"), 4)
        assertEquals("Matthew 1", lib.bible.tracks[mal4 + 1].title)
        assertEquals("Malachi 4", lib.bible.tracks[Nav.previous(mal4 + 1)!!].title)
        assertNull(Nav.next(1188, 1189))
        assertNull(Nav.previous(0))
    }

    @Test fun legacyLibriVoxPositionsMapToFirstChapter() {
        // v1.0.0 file 1 = Genesis 15-25, file 44 = Ezra (whole book), file 99 = John 9-18
        assertEquals("Genesis 1", lib.bible.tracks[lib.legacyAsvToChapterIndex(0)].title)
        assertEquals("Genesis 15", lib.bible.tracks[lib.legacyAsvToChapterIndex(1)].title)
        assertEquals("Ezra 1", lib.bible.tracks[lib.legacyAsvToChapterIndex(43)].title)
        assertEquals("John 9", lib.bible.tracks[lib.legacyAsvToChapterIndex(99)].title)
        assertEquals("Revelation 15", lib.bible.tracks[lib.legacyAsvToChapterIndex(128)].title)
        assertEquals(-1, lib.legacyAsvToChapterIndex(129))
    }

    @Test fun labels() {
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
        // same offline path as v1.0.0, so earlier downloads are kept
        assertEquals("steps_to_christ_1001_librivox/stepstochrist_01_white_64kb.mp3", stc.tracks[0].localPath)
        assertNull(stc.tracks[0].playUri)
        assertEquals("Preface", lib.work("christs_object_lessons")!!.tracks[0].title)
        assertTrue(lib.egw.all { w -> w.tracks.all { it.remoteUrl.endsWith("_64kb.mp3") && it.size > 0 } })
    }

    @Test fun kokoroEllenWhiteBooksAreChapterByChapter() {
        val counts = lib.egwTts.associate { it.id to it.tracks.size }
        assertEquals(
            mapOf(
                "spirit_of_prophecy_1" to 36, "spirit_of_prophecy_2" to 33, "spirit_of_prophecy_3" to 31,
                "spirit_of_prophecy_4" to 37, "early_writings" to 41, "patriarchs_and_prophets" to 73,
                "prophets_and_kings" to 60, "desire_of_ages_kokoro" to 87, "acts_of_the_apostles" to 58,
                "great_controversy_kokoro" to 42, "steps_to_christ_kokoro" to 13,
            ), counts
        )
        // Spirit of Prophecy and Early Writings are listed first
        assertEquals(
            listOf("spirit_of_prophecy_1", "spirit_of_prophecy_2", "spirit_of_prophecy_3", "spirit_of_prophecy_4", "early_writings"),
            lib.egwTts.take(5).map { it.id }
        )
        val t = lib.work("patriarchs_and_prophets")!!.tracks[2]
        assertEquals("3. The Temptation and Fall", t.title)
        assertEquals("Chapter 3, The Temptation and Fall", t.spoken)
        assertEquals("egw://work/patriarchs_and_prophets/2", t.playUri)
        assertEquals("https://github.com/isaacElytraflight/grandpa-audio-app/releases/download/egw-patriarchs_and_prophets-v1/patriarchs_and_prophets-002.mp3", t.remoteUrl)
        assertEquals("egw-kokoro/patriarchs_and_prophets-002.mp3", t.localPath)
        assertTrue(t.hasText && t.seconds > 0)
        assertTrue(lib.egwTts.all { w -> w.tracks.all { it.remoteUrl.endsWith(".mp3") && "archive.org" !in it.remoteUrl } })
        // titles are plain and numbered
        assertTrue(lib.egwTts.all { w -> w.tracks.all { it.title.matches(Regex("^\\d+\\. \\S.*")) && it.title.length < 70 } })
    }

    @Test fun olderLibriVoxRecordingsAreSeparate() {
        assertEquals(setOf("steps_to_christ", "desire_of_ages", "great_controversy"), lib.egwOlder.map { it.id }.toSet())
        val shown = lib.egwShown.map { it.id }
        assertTrue("christs_object_lessons" in shown && "education" in shown)
        assertTrue(lib.egwOlder.none { it.id in shown })
        assertTrue(lib.works.size == 1 + 11 + 5) // still resolvable, so saved places keep working
        assertEquals("desire_of_ages", lib.track("desire_of_ages:3")!!.workId)
    }

    @Test fun mediaIdRoundTrip() {
        for (w in lib.works) for (t in w.tracks) assertEquals(t, lib.track(t.mediaId))
        assertNull(lib.track("nope:1"))
        assertNull(lib.track("bible:1189"))
        assertNull(lib.track("asv:3")) // old v1.0.0 work id is gone
        assertNull(lib.track(null))
    }

    @Test fun ttsTextCoversEveryChapter() {
        val f = listOf("src/main/assets/asv_text.zip", "app/src/main/assets/asv_text.zip").map(::File).first { it.isFile }
        java.util.zip.ZipFile(f).use { z ->
            for (b in lib.books) for (ch in 1..b.chapters) assertTrue("${b.name} $ch", z.getEntry("${b.index}_$ch.txt") != null)
        }
    }

    @Test fun egwTextCoversEveryKokoroChapter() {
        val f = listOf("src/main/assets/egw_text.zip", "app/src/main/assets/egw_text.zip").map(::File).first { it.isFile }
        java.util.zip.ZipFile(f).use { z ->
            for (w in lib.egwTts) for (t in w.tracks) {
                val e = z.getEntry("${w.id}/${t.index}.txt")
                assertTrue("${w.id} ${t.index}", e != null)
                assertTrue("${w.id} ${t.index} has text", e!!.size > 500)
            }
        }
    }

    @Test fun textChunksRespectLimitAndKeepAllWords() {
        val lines = listOf("John.", "Chapter 3.", "a".repeat(30), "word ".repeat(40).trim(), "", "end.")
        val chunks = TextChunks.split(lines, 50)
        assertTrue(chunks.all { it.length <= 50 })
        val words = { s: String -> s.split(Regex("\\s+")).filter { it.isNotEmpty() } }
        assertEquals(lines.flatMap(words), chunks.flatMap(words))
        assertEquals(listOf("one"), TextChunks.split(listOf("one"), 3000))
    }

    private fun wav(samples: ShortArray, rate: Int = 22050): ByteArray {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { samples.forEach { putShort(it) } }.array()
        val out = ByteArrayOutputStream()
        fun i32(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun i16(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
        out.write("RIFF".toByteArray()); i32(36 + data.size); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
        out.write("LIST".toByteArray()); i32(4); out.write("INFO".toByteArray()) // extra chunk some engines add
        out.write("data".toByteArray()); i32(data.size); out.write(data)
        return out.toByteArray()
    }

    @Test fun wavJoinConcatenatesPcm() {
        val joined = Wav.join(listOf(wav(shortArrayOf(1, 2, 3)), wav(shortArrayOf(4, 5))))
        val p = Wav.parse(joined)
        val expect = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply { shortArrayOf(1, 2, 3, 4, 5).forEach { putShort(it) } }.array()
        assertArrayEquals(expect, p.data)
        assertEquals(16, p.fmt.size)
        assertEquals(joined.size - 8, ByteBuffer.wrap(joined, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int)
    }

    @Test fun wavParseToleratesZeroDataLength() {
        val w = wav(shortArrayOf(7, 8))
        // zero out the data length like a streaming writer might
        val idx = String(w, Charsets.ISO_8859_1).indexOf("data") + 4
        for (i in 0 until 4) w[idx + i] = 0
        assertEquals(4, Wav.parse(w).data.size)
    }
}
