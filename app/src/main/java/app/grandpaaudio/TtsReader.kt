package app.grandpaaudio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Basic text-to-speech fallback: reads one ASV chapter verse by verse with the
 * phone's built-in voice, then moves on to the next chapter. Runs in the activity
 * (not the media service), so it is meant for listening with the app open.
 */
class TtsReader(context: Context, private val onChange: () -> Unit) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val tts = TextToSpeech(app, this)
    private val lib = LibraryRepo.get(app)
    private val store = PositionStore(app)

    var ready = false; private set
    var failed = false; private set
    var bookIndex = store.ttsBook().coerceAtLeast(0); private set
    var chapter = store.ttsChapter(); private set
    var line = 0; private set
    var speaking = false; private set
    private var lines: List<String> = emptyList()
    private var pendingPlay = false

    val label: String get() = lib.books.getOrNull(bookIndex)?.let { Labels.rangeTitle(it, chapter, chapter) } ?: ""
    val lineCount: Int get() = lines.size

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { failed = true; main.post(onChange); return }
        tts.language = Locale.US
        tts.setSpeechRate(0.85f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) { main.post { line = id.removePrefix("L").toIntOrNull() ?: line; onChange() } }
            override fun onDone(id: String) {
                main.post {
                    val i = id.removePrefix("L").toIntOrNull() ?: return@post
                    if (speaking && i == lines.size - 1) next(autoPlay = true)
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) { main.post { speaking = false; onChange() } }
        })
        ready = true
        if (pendingPlay) { pendingPlay = false; play() }
        main.post(onChange)
    }

    fun load(book: Int, ch: Int) {
        tts.stop()
        bookIndex = book; chapter = ch; line = 0
        lines = AsvText.chapter(app, book, ch)
        store.saveTts(book, ch)
        onChange()
    }

    fun play() {
        if (lines.isEmpty()) load(bookIndex, chapter)
        if (!ready) { pendingPlay = true; return }
        speaking = true
        tts.stop()
        for (j in line until lines.size) {
            tts.speak(lines[j], if (j == line) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "L$j")
        }
        onChange()
    }

    fun pause() { speaking = false; pendingPlay = false; tts.stop(); onChange() }

    fun toggle() = if (speaking) pause() else play()

    fun next(autoPlay: Boolean = speaking): Boolean {
        val n = Nav.nextChapter(lib.books, bookIndex, chapter) ?: run { pause(); return false }
        load(n.first, n.second); if (autoPlay) play()
        return true
    }

    fun previous(): Boolean {
        val wasSpeaking = speaking
        val p = Nav.previousChapter(lib.books, bookIndex, chapter) ?: return false
        load(p.first, p.second); if (wasSpeaking) play()
        return true
    }

    /** Back up five verses (the TTS version of "back 30 seconds"). */
    fun back() { line = (line - 5).coerceAtLeast(0); if (speaking) play() else onChange() }

    fun shutdown() { speaking = false; tts.stop(); tts.shutdown() }
}
