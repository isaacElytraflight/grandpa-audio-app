package app.grandpaaudio

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Minimal PCM WAV joiner for the phone-voice fallback (TextToSpeech writes one file per chunk). */
object Wav {
    class Parsed(val fmt: ByteArray, val data: ByteArray)

    fun parse(bytes: ByteArray): Parsed {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") { "not a WAV" }
        var pos = 12
        var fmt: ByteArray? = null
        var data: ByteArray? = null
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            var len = bb.getInt(pos + 4).toLong() and 0xffffffffL
            val bodyStart = pos + 8
            // Some engines leave the data length as 0 / 0xFFFFFFFF while streaming; treat as "to end".
            if (bodyStart + len > bytes.size || (id == "data" && len == 0L)) len = (bytes.size - bodyStart).toLong()
            val body = bytes.copyOfRange(bodyStart, bodyStart + len.toInt())
            when (id) {
                "fmt " -> fmt = body
                "data" -> data = body
            }
            pos = bodyStart + len.toInt() + (len.toInt() and 1)
        }
        return Parsed(fmt ?: error("no fmt chunk"), data ?: ByteArray(0))
    }

    fun join(parts: List<ByteArray>): ByteArray {
        require(parts.isNotEmpty())
        val parsed = parts.map { parse(it) }
        val fmt = parsed.first().fmt
        val dataLen = parsed.sumOf { it.data.size }
        val out = ByteArrayOutputStream(44 + dataLen)
        fun int(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        out.write("RIFF".toByteArray()); int(4 + 8 + fmt.size + 8 + dataLen)
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); int(fmt.size); out.write(fmt)
        out.write("data".toByteArray()); int(dataLen)
        parsed.forEach { out.write(it.data) }
        return out.toByteArray()
    }

    fun joinFiles(parts: List<File>, dest: File) {
        val tmp = File(dest.path + ".tmp")
        tmp.writeBytes(join(parts.map { it.readBytes() }))
        if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
    }
}
