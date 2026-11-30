package org.pockettts.android.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Textos longos: o Android aceita cerca de 4.000 caracteres por pedido, entao dividimos em partes. */
internal object LongText {
    const val MAX_CHARS = 50_000
    const val CHUNK_CHARS = 1_500

    /** Corta de preferencia no fim de uma frase; depois em virgula; depois em espaco. */
    fun split(text: String, limit: Int = CHUNK_CHARS): List<String> {
        val parts = mutableListOf<String>()
        var rest = text.trim()
        while (rest.length > limit) {
            val window = rest.substring(0, limit)
            var cut = lastBreak(window, ".!?…\n")
            if (cut < limit / 3) cut = lastBreak(window, ",;:")
            if (cut < limit / 3) cut = window.indexOfLast { it.isWhitespace() } + 1
            if (cut <= 0) {
                cut = limit
                // Nao separa um emoji (par substituto) ao meio.
                if (cut > 1 && Character.isHighSurrogate(rest[cut - 1])) cut--
            }
            rest.substring(0, cut).trim().takeIf { it.isNotEmpty() }?.let { parts.add(it) }
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) parts.add(rest)
        return parts
    }

    /** Posicao logo apos o ultimo sinal seguido de espaco (evita cortar 3.14). */
    private fun lastBreak(window: String, marks: String): Int {
        for (i in window.length - 1 downTo 0) {
            if (window[i] == '\n' && '\n' in marks) return i + 1
            if (window[i] in marks && i + 1 < window.length && window[i + 1].isWhitespace()) return i + 1
        }
        return 0
    }
}

internal object WavJoiner {
    private class Part(val file: File, val format: ByteArray, val offset: Long, val length: Long)

    /** Junta arquivos WAV PCM de mesmo formato, com uma pequena pausa entre eles. */
    fun join(files: List<File>, target: File, pauseMs: Int = 250) {
        require(files.isNotEmpty()) { "Nenhum áudio para juntar." }
        val parts = files.map { read(it) }
        val format = parts.first().format
        require(parts.all { it.format.contentEquals(format) }) { "Partes com formatos diferentes." }
        val info = ByteBuffer.wrap(format).order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSecond = info.getInt(8)
        val align = info.getShort(12).toInt()
        val pause = ByteArray(bytesPerSecond * pauseMs / 1000 / align * align)
        val data = parts.sumOf { it.length } + pause.size.toLong() * (parts.size - 1)
        require(data < Int.MAX_VALUE - 64) { "Áudio longo demais." }

        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            temp.outputStream().buffered().use { out ->
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                header.put("RIFF".toByteArray()).putInt((36 + data).toInt()).put("WAVE".toByteArray())
                header.put("fmt ".toByteArray()).putInt(16).put(format)
                header.put("data".toByteArray()).putInt(data.toInt())
                out.write(header.array())
                val buffer = ByteArray(64 * 1024)
                parts.forEachIndexed { index, part ->
                    if (index > 0) out.write(pause)
                    RandomAccessFile(part.file, "r").use { input ->
                        input.seek(part.offset)
                        var left = part.length
                        while (left > 0) {
                            val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            check(count > 0) { "Parte de áudio incompleta." }
                            out.write(buffer, 0, count)
                            left -= count
                        }
                    }
                }
            }
            check(temp.renameTo(target)) { "Não foi possível salvar o áudio." }
        } finally {
            temp.delete()
        }
    }

    private fun read(file: File): Part = RandomAccessFile(file, "r").use { input ->
        fun tag() = ByteArray(4).also { input.readFully(it) }.toString(Charsets.US_ASCII)
        fun int() = Integer.reverseBytes(input.readInt())
        require(tag() == "RIFF") { "Áudio inválido." }
        int()
        require(tag() == "WAVE") { "Áudio inválido." }
        var format: ByteArray? = null
        while (input.filePointer + 8 <= input.length()) {
            val name = tag()
            val size = int().toLong() and 0xFFFFFFFFL
            val start = input.filePointer
            if (name == "data") {
                val length = minOf(size, input.length() - start)
                require(length > 0) { "Parte de áudio vazia." }
                return Part(file, requireNotNull(format) { "Áudio inválido." }, start, length)
            }
            if (name == "fmt ") {
                require(size >= 16) { "Áudio inválido." }
                format = ByteArray(16).also { input.readFully(it) }
            }
            input.seek(start + size + (size and 1))
        }
        throw IllegalArgumentException("Áudio sem dados.")
    }
}
