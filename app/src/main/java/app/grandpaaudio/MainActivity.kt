package app.grandpaaudio

import android.content.ComponentName
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/**
 * Single-activity UI. The "Now Playing" screen is home; "Choose" opens big-button
 * grids: Library -> Bible book -> chapter number, or Library -> Ellen White book -> chapter.
 */
class MainActivity : AppCompatActivity() {

    private sealed interface Screen {
        data object NowPlaying : Screen
        data object Library : Screen
        data object BibleBooks : Screen
        data object EgwBooks : Screen
        data object OlderBooks : Screen
        data class BibleChapters(val book: Int) : Screen
        data class WorkChapters(val workId: String) : Screen
        data object ConfirmDownloadAll : Screen
    }

    private lateinit var lib: Library
    private lateinit var store: AudioStore
    private lateinit var positions: PositionStore
    private var screen: Screen = Screen.NowPlaying
    private var lastError: String? = null
    private var gridMessage: String? = null

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val ui = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (screen == Screen.NowPlaying) updateNowPlaying()
            ui.postDelayed(this, 1000)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (screen == Screen.NowPlaying) updateNowPlaying()
        }
        override fun onPlayerError(error: PlaybackException) {
            lastError = "Could not play this part. Check the Wi-Fi, or download it for offline listening."
            if (screen == Screen.NowPlaying) updateNowPlaying()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) lastError = null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lib = LibraryRepo.get(this)
        store = AudioStore(this)
        positions = PositionStore(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (screen == Screen.NowPlaying) { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true }
                else goUp()
            }
        })
        Thread { store.deleteLegacyBible(); store.finalizeCompleted() }.start()
        render()
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(playerListener)
            if (c.mediaItemCount == 0) restoreLast()
            render()
        }, MoreExecutors.directExecutor())
        ui.post(ticker)
    }

    override fun onStop() {
        ui.removeCallbacks(ticker)
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render() // re-inflate so the landscape/portrait layout is used
    }

    // ---------------------------------------------------------------- playback

    /** Load the last book and position, paused, so the big Play button resumes it. */
    private fun restoreLast() {
        val (work, idx, pos) = positions.resumeTarget(lib)
        startWork(work, idx, pos, play = false)
    }

    private fun startWork(work: Work, index: Int, positionMs: Long, play: Boolean) {
        val c = controller ?: return
        lastError = null
        c.setMediaItems(Playlists.items(this, lib, work), index.coerceIn(0, work.tracks.size - 1), positionMs)
        c.prepare()
        if (play) c.play()
    }

    private fun playPause() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) restoreLast()
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) {
            c.pause()
        } else {
            when (c.playbackState) {
                Player.STATE_IDLE -> c.prepare()
                Player.STATE_ENDED -> c.seekToDefaultPosition()
                else -> {}
            }
            c.play()
        }
    }

    private fun next() {
        val c = controller ?: return
        if (c.hasNextMediaItem()) c.seekToNextMediaItem() else say("This is the last part.")
    }

    private fun previous() {
        val c = controller ?: return
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem() else { c.seekTo(0); say("This is the first part.") }
    }

    private fun back30() {
        val c = controller ?: return
        c.seekTo((c.currentPosition - 30_000).coerceAtLeast(0))
    }

    private fun currentTrack(): Track? = lib.track(controller?.currentMediaItem?.mediaId)

    // ---------------------------------------------------------------- screens

    private fun goTo(s: Screen) { screen = s; gridMessage = null; render() }

    private fun goUp() = goTo(
        when (val s = screen) {
            is Screen.BibleChapters -> Screen.BibleBooks
            is Screen.WorkChapters -> {
                val w = lib.work(s.workId)
                when {
                    w == null -> Screen.Library
                    w.older -> Screen.OlderBooks
                    else -> Screen.EgwBooks
                }
            }
            Screen.OlderBooks -> Screen.EgwBooks
            Screen.NowPlaying, Screen.Library -> Screen.NowPlaying
            else -> Screen.Library
        }
    )

    private fun render() {
        when (val s = screen) {
            Screen.NowPlaying -> renderNowPlaying()
            Screen.Library -> renderLibrary()
            Screen.BibleBooks -> renderBibleBooks()
            Screen.EgwBooks -> renderEgwBooks(older = false)
            Screen.OlderBooks -> renderEgwBooks(older = true)
            is Screen.BibleChapters -> renderBibleChapters(s.book)
            is Screen.WorkChapters -> renderWorkChapters(s.workId)
            Screen.ConfirmDownloadAll -> renderConfirmAll()
        }
    }

    private fun renderNowPlaying() {
        setContentView(R.layout.now_playing)
        findViewById<Button>(R.id.playPause).setOnClickListener { playPause() }
        findViewById<Button>(R.id.next).apply { setOnClickListener { next() }; contentDescription = "Next" }
        findViewById<Button>(R.id.previous).apply { setOnClickListener { previous() }; contentDescription = "Previous" }
        findViewById<Button>(R.id.back30).apply { setOnClickListener { back30() }; contentDescription = "Go back 30 seconds" }
        findViewById<Button>(R.id.choose).apply {
            setOnClickListener { goTo(Screen.Library) }
            contentDescription = "Choose something else to listen to"
        }
        updateNowPlaying()
    }

    private fun updateNowPlaying() {
        val workTitle = findViewById<TextView>(R.id.workTitle) ?: return
        val trackTitle = findViewById<TextView>(R.id.trackTitle)
        val noteView = findViewById<TextView>(R.id.note)
        val status = findViewById<TextView>(R.id.status)
        val play = findViewById<Button>(R.id.playPause)

        val c = controller
        val t = currentTrack()
        val work = t?.let { lib.work(it.workId) }
        workTitle.text = work?.title ?: getString(R.string.app_name)
        trackTitle.text = t?.title ?: "Press Choose to pick a book"
        trackTitle.contentDescription = t?.spoken
        noteView.visibility = View.GONE

        if (c == null) {
            status.text = "Starting…"
            setPlayButton(play, false)
            return
        }
        val playing = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)
        val pos = c.currentPosition / 1000
        val dur = if (c.duration > 0) c.duration / 1000 else (t?.seconds?.toLong() ?: 0)
        val saved = t != null && store.isDownloaded(t)
        val state = when {
            lastError != null -> lastError!!
            c.playbackState == Player.STATE_BUFFERING && c.playWhenReady -> "Loading…"
            c.playbackState == Player.STATE_ENDED -> "Finished"
            playing -> "Playing"
            else -> "Paused"
        }
        val where = if (saved) "  ·  saved on tablet" else ""
        status.text = if (t == null) state else "$state\n${Labels.duration(pos)} of ${Labels.duration(dur)}$where"
        status.contentDescription = if (t == null) state else
            "$state. ${Labels.spokenDuration(pos)} of ${Labels.spokenDuration(dur)}." + if (saved) " Saved on tablet." else ""
        setPlayButton(play, playing)
    }

    private fun setPlayButton(b: Button, playing: Boolean) {
        val text = getString(if (playing) R.string.pause else R.string.play)
        if (b.text != text) b.text = text
        b.contentDescription = if (playing) "Pause" else "Play"
    }

    /** Shared grid screen: back button, title, optional message, big-button grid. */
    private fun showGrid(title: String, minCellDp: Int, items: List<GridItem>) {
        setContentView(R.layout.grid_screen)
        findViewById<TextView>(R.id.gridTitle).text = title
        findViewById<Button>(R.id.backButton).apply {
            setOnClickListener { goUp() }
            contentDescription = "Back"
        }
        val msg = findViewById<TextView>(R.id.gridMessage)
        msg.text = gridMessage ?: ""
        msg.visibility = if (gridMessage.isNullOrEmpty()) View.GONE else View.VISIBLE
        val rv = findViewById<RecyclerView>(R.id.grid)
        val widthDp = resources.configuration.screenWidthDp
        val spans = (widthDp / minCellDp).coerceIn(1, 8)
        val adapter = GridAdapter(items)
        rv.layoutManager = GridLayoutManager(this, spans).apply { spanSizeLookup = adapter.spanLookup(spans) }
        rv.adapter = adapter
        // Start the list at the currently selected item so the listener does not have to scroll.
        val sel = items.indexOfFirst { it.selected }
        if (sel > 0) rv.scrollToPosition(sel)
    }

    private fun downloadMessage(tracks: List<Track>, what: String): String {
        val done = store.downloadedCount(tracks)
        return if (done == tracks.size) "$what is saved on this tablet. It plays without internet."
        else "$what: $done of ${tracks.size} parts saved for offline."
    }

    private fun startDownload(tracks: List<Track>, what: String) {
        val n = store.download(tracks)
        gridMessage = when {
            n > 0 -> "Downloading $what ($n parts). You can keep listening while it saves."
            store.downloadedCount(tracks) == tracks.size -> "$what is already saved on this tablet."
            else -> "$what is already downloading."
        }
        render()
        say(gridMessage!!)
    }

    private fun renderLibrary() {
        val items = ArrayList<GridItem>()
        items += GridItem("Bible (ASV)", "Bible, American Standard Version", selected = currentTrack()?.workId == lib.bible.id) {
            goTo(Screen.BibleBooks)
        }
        val curWork = currentTrack()?.workId
        items += GridItem("Ellen White books", "Ellen White books, chapter by chapter",
            selected = lib.egwShown.any { it.id == curWork }) { goTo(Screen.EgwBooks) }
        items += GridItem("⬇  Download everything for offline", wide = true) { goTo(Screen.ConfirmDownloadAll) }
        items += GridItem("◀  Back to player", wide = true) { goTo(Screen.NowPlaying) }
        showGrid("Choose what to hear", 380, items)
    }

    /** Ellen White books. [older] = the earlier LibriVox recordings of books that now have a chapter-by-chapter edition. */
    private fun renderEgwBooks(older: Boolean) {
        val cur = currentTrack()?.workId
        val items = ArrayList<GridItem>()
        for (w in if (older) lib.egwOlder else lib.egwShown) {
            val label = if (w.id in lib.egw.map { it.id } && !older) "${w.title} (LibriVox)" else w.title
            items += GridItem(label, "${w.title}, by Ellen White", selected = cur == w.id) {
                goTo(Screen.WorkChapters(w.id))
            }
        }
        if (!older && lib.egwOlder.isNotEmpty()) {
            items += GridItem("Older recordings", "Older recordings of books that are also read chapter by chapter", wide = true) {
                goTo(Screen.OlderBooks)
            }
        }
        showGrid(if (older) "Older recordings" else "Ellen White – pick a book", 440, items)
    }

    private fun renderConfirmAll() {
        val all = lib.works.filterNot { it.older }.flatMap { it.tracks }
        val missing = all.filterNot { store.isDownloaded(it) }
        gridMessage = if (missing.isEmpty()) "Everything is already saved on this tablet."
        else "This saves ${missing.size} files (about ${bigSize(missing)}). Use Wi-Fi. It can take a few hours."
        val items = ArrayList<GridItem>()
        if (missing.isNotEmpty()) {
            items += GridItem("Yes, download everything", wide = true, solid = true) {
                goTo(Screen.Library); startDownload(all, "Everything")
            }
        }
        items += GridItem("No, go back", wide = true) { goTo(Screen.Library) }
        showGrid("Download everything?", 380, items)
    }

    /** LibriVox sizes are known; Kokoro MP3s are about 6 KB per second; Bible chapters average about 1.2 MB. */
    private fun bigSize(tracks: List<Track>): String =
        Labels.megabytes(tracks.sumOf { Labels.estimatedBytes(it) ?: BIBLE_CHAPTER_BYTES })

    private fun renderBibleBooks() {
        val cur = currentTrack()?.takeIf { it.isBible }
        val items = ArrayList<GridItem>()
        val savedIdx = positions.bibleIndex(lib)
        if (savedIdx >= 0 && cur == null) {
            val t = lib.bible.tracks[savedIdx.coerceIn(0, lib.bible.tracks.size - 1)]
            items += GridItem("▶  Continue: ${t.title}", "Continue the Bible at ${t.spoken}", wide = true, solid = true) {
                val pos = if (positions.index(lib.bible.id) == t.index) positions.position(lib.bible.id) else 0L
                startWork(lib.bible, t.index, pos, play = true); goTo(Screen.NowPlaying)
            }
        }
        items += GridItem("⬇  Download whole Bible (about ${bigSize(lib.bible.tracks)})", wide = true) {
            startDownload(lib.bible.tracks, "The whole Bible")
        }
        lib.books.forEach { b ->
            items += GridItem(b.name, selected = b.index == cur?.bookIndex) { goTo(Screen.BibleChapters(b.index)) }
        }
        if (gridMessage == null) gridMessage = downloadMessage(lib.bible.tracks, "The Bible")
        showGrid("Bible – pick a book", 300, items)
    }

    private fun renderBibleChapters(bookIndex: Int) {
        val book = lib.books[bookIndex]
        val cur = currentTrack()?.takeIf { it.isBible }
        val bookTracks = lib.tracksForBook(bookIndex)
        val items = ArrayList<GridItem>()
        items += GridItem("⬇  Download ${book.name} for offline", wide = true) {
            startDownload(bookTracks, book.name)
        }
        for (ch in 1..book.chapters) {
            items += GridItem(
                "$ch", "${book.name} chapter $ch",
                selected = cur?.bookIndex == bookIndex && cur.chapter == ch
            ) { playBibleChapter(bookIndex, ch) }
        }
        if (gridMessage == null) gridMessage = downloadMessage(bookTracks, book.name)
        showGrid("${book.name} – pick a chapter", 150, items)
    }

    private fun playBibleChapter(bookIndex: Int, chapter: Int) {
        val idx = lib.trackForChapter(bookIndex, chapter)
        if (idx < 0) return
        startWork(lib.bible, idx, 0, play = true)
        goTo(Screen.NowPlaying)
    }

    private fun renderWorkChapters(workId: String) {
        val w = lib.work(workId) ?: return goTo(Screen.Library)
        val cur = currentTrack()?.takeIf { it.workId == w.id }
        val items = ArrayList<GridItem>()
        val savedIdx = positions.index(w.id)
        if (savedIdx >= 0 && cur == null) {
            val t = w.tracks[savedIdx.coerceIn(0, w.tracks.size - 1)]
            items += GridItem("▶  Continue: ${t.title}", "Continue at ${t.spoken}", wide = true, solid = true) {
                startWork(w, t.index, positions.position(w.id), play = true); goTo(Screen.NowPlaying)
            }
        }
        items += GridItem("⬇  Download this book (${Labels.megabytes(w.totalBytes)})", wide = true) {
            startDownload(w.tracks, w.title)
        }
        w.tracks.forEach { t ->
            items += GridItem(t.title, t.spoken, selected = cur?.index == t.index) {
                startWork(w, t.index, 0, play = true); goTo(Screen.NowPlaying)
            }
        }
        if (gridMessage == null) gridMessage = downloadMessage(w.tracks, w.title)
        showGrid(w.title, 520, items)
    }

    /** Spoken feedback for TalkBack users (silent when TalkBack is off). */
    private fun say(text: String) {
        window?.decorView?.announceForAccessibility(text)
    }

    companion object {
        private const val BIBLE_CHAPTER_BYTES = 1_250_000L
    }
}
