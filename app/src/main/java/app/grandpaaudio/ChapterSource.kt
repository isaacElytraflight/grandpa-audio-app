package app.grandpaaudio

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Opens "asv://<book>/<chapter>" (Bible) and "egw://work/<workId>/<index>" (Ellen White, Kokoro edition) for the player, trying in order:
 *  1. the saved offline MP3,
 *  2. the Kokoro-voice MP3 on GitHub (404 until that chapter has been generated),
 *  3. the phone's own text-to-speech voice, rendered to a WAV file.
 * Once a chapter opens from one source it sticks to it, so seeking never mixes formats.
 * Every other URI goes straight to [upstream].
 */
@OptIn(UnstableApi::class)
class ChapterDataSource(
    private val context: Context,
    private val upstream: DataSource,
    private val tts: DeviceTts,
    private val chosen: MutableMap<String, Uri>,
) : DataSource {
    private var uri: Uri? = null
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val u = dataSpec.uri
        if (u.scheme != "asv" && u.scheme != "egw") return openUpstream(dataSpec, u)
        val key = u.toString()

        chosen[key]?.let { prev ->
            try {
                return openUpstream(dataSpec, prev)
            } catch (e: IOException) {
                closeQuietly()
                // Mid-file (a seek or a retry): switching source would feed the wrong format, so fail
                // and let the player retry. From the very start it is safe to pick a source again.
                if (dataSpec.position != 0L) throw e
                chosen.remove(key)
            }
        }
        val lib = LibraryRepo.get(context)
        val t: Track
        val phoneVoice: () -> File
        if (u.scheme == "asv") {
            val book = u.host?.toIntOrNull() ?: throw IOException("bad uri $u")
            val ch = u.lastPathSegment?.toIntOrNull() ?: throw IOException("bad uri $u")
            t = lib.bible.tracks.getOrNull(lib.trackForChapter(book, ch)) ?: throw IOException("no chapter $u")
            phoneVoice = { tts.chapterWav(book, ch) }
        } else {
            // egw://work/<workId>/<index>  (work ids contain underscores, so they go in the path, not the host)
            val seg = u.pathSegments
            val idx = seg.getOrNull(1)?.toIntOrNull() ?: throw IOException("bad uri $u")
            val w = seg.getOrNull(0)?.let { lib.work(it) } ?: throw IOException("bad uri $u")
            t = w.tracks.getOrNull(idx) ?: throw IOException("no chapter $u")
            phoneVoice = { tts.egwWav(t) }
        }
        val store = AudioStore(context)
        var last: IOException? = null
        val candidates = buildList<() -> Uri> {
            if (store.isDownloaded(t)) add { Uri.fromFile(store.localFile(t)) }
            add { Uri.parse(t.remoteUrl) }
            add { Uri.fromFile(phoneVoice()) }
        }
        for (make in candidates) {
            try {
                val target = make()
                val n = openUpstream(dataSpec, target)
                chosen[key] = target
                return n
            } catch (e: IOException) {
                last = e
                closeQuietly()
            }
        }
        throw last ?: IOException("cannot open $u")
    }

    private fun openUpstream(spec: DataSpec, target: Uri): Long {
        val n = upstream.open(spec.buildUpon().setUri(target).build())
        uri = target
        opened = true
        return n
    }

    private fun closeQuietly() {
        runCatching { upstream.close() }
        opened = false
        uri = null
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = upstream.read(buffer, offset, length)
    override fun getUri(): Uri? = uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun close() { if (opened) { opened = false; uri = null; upstream.close() } }

    class Factory(
        private val context: Context,
        private val upstream: DataSource.Factory,
        private val tts: DeviceTts,
    ) : DataSource.Factory {
        private val chosen = ConcurrentHashMap<String, Uri>()
        override fun createDataSource(): DataSource =
            ChapterDataSource(context, upstream.createDataSource(), tts, chosen)
    }
}

/** The phone's built-in text-to-speech, used to render a Bible or Ellen White chapter to a WAV file. */
class DeviceTts(context: Context) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    private val ready = CountDownLatch(1)
    @Volatile private var ok = false
    private val waiting = ConcurrentHashMap<String, CountDownLatch>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val tts = TextToSpeech(app, this)
    private val dir = File(app.cacheDir, "tts")

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            runCatching {
                tts.voices
                    ?.filter {
                        it.locale.language == "en" && it.locale.country == "US" && !it.isNetworkConnectionRequired &&
                            !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                    }
                    ?.maxByOrNull { it.quality }
                    ?.let { tts.voice = it }
            }
            tts.setSpeechRate(0.9f)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) {}
                override fun onDone(utteranceId: String) { waiting.remove(utteranceId)?.countDown() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) { failed += utteranceId; waiting.remove(utteranceId)?.countDown() }
                override fun onError(utteranceId: String, errorCode: Int) { onError(utteranceId) }
            })
            ok = true
        }
        ready.countDown()
    }

    /** Blocking; called on the player's loading thread, never the main thread. */
    @Throws(IOException::class)
    fun chapterWav(book: Int, chapter: Int): File =
        render("asv-$book-$chapter") { AsvText.chapter(app, book, chapter) }

    /** An Ellen White chapter: heading, then its paragraphs from the bundled text. */
    @Throws(IOException::class)
    fun egwWav(t: Track): File = render("egw-${t.workId}-${t.index}") {
        val body = EgwText.chapter(app, t.workId, t.index)
        if (body.isEmpty()) body else listOf(t.spoken + ".") + body
    }

    @Synchronized
    private fun render(name: String, lines: () -> List<String>): File {
        dir.mkdirs()
        val dest = File(dir, "$name.wav")
        if (dest.isFile && dest.length() > 44) return dest.also { it.setLastModified(System.currentTimeMillis()) }
        if (!ready.await(20, TimeUnit.SECONDS) || !ok) throw IOException("No text-to-speech engine on this device")
        val text = lines()
        if (text.isEmpty()) throw IOException("No text for $name")
        val max = (TextToSpeech.getMaxSpeechInputLength() - 100).coerceIn(500, 3000)
        val parts = TextChunks.split(text, max).mapIndexed { i, chunk ->
            val f = File(dir, "part-$i.wav").also { it.delete() }
            val id = "c-$name-$i-${System.nanoTime()}"
            val latch = CountDownLatch(1)
            waiting[id] = latch
            if (tts.synthesizeToFile(chunk, Bundle(), f, id) != TextToSpeech.SUCCESS) {
                waiting.remove(id); throw IOException("Text-to-speech refused the text")
            }
            if (!latch.await(180, TimeUnit.SECONDS) || failed.remove(id) || !f.isFile || f.length() <= 44) {
                throw IOException("Text-to-speech failed")
            }
            f
        }
        try { Wav.joinFiles(parts, dest) } catch (e: Exception) { throw IOException("Could not join audio", e) }
        parts.forEach { it.delete() }
        // keep the cache small: newest 5 chapters (Ellen White chapters can be long)
        dir.listFiles { f -> f.name.endsWith(".wav") && !f.name.startsWith("part-") }
            ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        return dest
    }

    fun shutdown() = runCatching { tts.stop(); tts.shutdown() }
}
