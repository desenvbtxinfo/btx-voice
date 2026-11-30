package org.pockettts.android.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal data class Script(val id: String, val title: String, val text: String, val updated: Long)

internal data class SavedAudio(
    val id: String, val title: String, val text: String, val voice: String,
    val language: String, val created: Long, val fileName: String
)

/** Textos salvos e audios gerados, guardados somente no aparelho. */
internal class BtxStore(context: Context) {
    private val root = File(context.filesDir, "btx").apply { mkdirs() }
    val audioDir = File(context.filesDir, "audios").apply { mkdirs() }

    fun scripts(): List<Script> = read("scripts.json") {
        Script(it.getString("id"), it.getString("title"), it.getString("text"), it.getLong("updated"))
    }.sortedByDescending { it.updated }

    fun saveScript(script: Script) = writeScripts(listOf(script) + scripts().filter { it.id != script.id })

    fun deleteScript(id: String) = writeScripts(scripts().filter { it.id != id })

    private fun writeScripts(list: List<Script>) = write("scripts.json", list.map {
        JSONObject().put("id", it.id).put("title", it.title).put("text", it.text).put("updated", it.updated)
    })

    fun audios(): List<SavedAudio> = read("audios.json") {
        SavedAudio(it.getString("id"), it.getString("title"), it.getString("text"), it.getString("voice"),
            it.getString("language"), it.getLong("created"), it.getString("file"))
    }.filter { file(it).isFile }.sortedByDescending { it.created }

    fun file(audio: SavedAudio) = File(audioDir, audio.fileName)

    fun addAudio(audio: SavedAudio) = writeAudios(listOf(audio) + audios())

    fun renameAudio(id: String, title: String) =
        writeAudios(audios().map { if (it.id == id) it.copy(title = title) else it })

    fun deleteAudio(audio: SavedAudio) {
        writeAudios(audios().filter { it.id != audio.id })
        file(audio).delete()
    }

    private fun writeAudios(list: List<SavedAudio>) = write("audios.json", list.map {
        JSONObject().put("id", it.id).put("title", it.title).put("text", it.text).put("voice", it.voice)
            .put("language", it.language).put("created", it.created).put("file", it.fileName)
    })

    private fun <T> read(name: String, parse: (JSONObject) -> T): List<T> {
        val file = File(root, name)
        if (!file.isFile) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { parse(array.getJSONObject(it)) }
        }.getOrElse {
            // Preserva o arquivo com problema em vez de sobrescreve-lo na proxima gravacao.
            file.copyTo(File(root, "$name.corrompido"), overwrite = true)
            emptyList()
        }
    }

    private fun write(name: String, items: List<JSONObject>) {
        val temp = File(root, "$name.tmp")
        temp.writeText(JSONArray(items).toString())
        check(temp.renameTo(File(root, name))) { "Não foi possível salvar." }
    }
}

internal data class CatalogPack(
    val id: String, val language: String, val voice: String, val asset: String, val sha256: String
) {
    val url get() = "$BASE_URL/PocketTTS-$asset-FP32.zip"

    companion object {
        const val BASE_URL = "https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/releases/download/v0.5.5"
        const val BUNDLED_ASSET = "packs/portuguese.zip"

        val all = listOf(
            CatalogPack("portuguese-fp32", "Português", "Rafael", "portuguese",
                "4d1891c5acb5d9ecb6d1a8c3e5f2d57ee730b9408715d66ab1a3d640dedc30e9"),
            CatalogPack("english-fp32", "Inglês", "Alba", "english",
                "f2027032434a8616855c12f505fec8864bcbaccd42de43bdf69bff340fb411c4"),
            CatalogPack("spanish-fp32", "Espanhol", "Lola", "spanish",
                "f83dc41bd0d5c7634d385fdadef496881d398ca99d1886ff25d90cb59e384412"),
            CatalogPack("italian-fp32", "Italiano", "Giovanni", "italian",
                "50ccb4c0fe3f2fdcd00a86b9f31112c8c3bef92cc0fe528c761270e4f8896a8d"),
            CatalogPack("german-fp32", "Alemão", "Jürgen", "german",
                "e45e5d0b70dadc9ab9f86f30ae519d79dbfd8adf013d42826af9205545cfdcb3")
        )
    }
}

internal object PackDownloader {
    /** Baixa para [target] e confere o SHA-256. Apaga o arquivo se algo falhar. */
    fun download(pack: CatalogPack, target: File, cancelled: () -> Boolean, progress: (Int) -> Unit) {
        var connection: HttpURLConnection? = null
        var ok = false
        try {
            val http = (URL(pack.url).openConnection() as HttpURLConnection).also { connection = it }
            http.connectTimeout = 20_000
            http.readTimeout = 30_000
            if (http.responseCode != 200) throw IOException("O servidor respondeu ${http.responseCode}.")
            val total = http.contentLength.toLong()
            val digest = MessageDigest.getInstance("SHA-256")
            http.inputStream.use { input ->
                target.outputStream().use { output -> copy(input, output, digest, total, cancelled, progress) }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (hex != pack.sha256) throw IOException("O download veio incompleto ou alterado. Tente de novo.")
            ok = true
        } finally {
            connection?.disconnect()
            if (!ok) target.delete()
        }
    }

    private fun copy(
        input: InputStream, output: OutputStream, digest: MessageDigest, total: Long,
        cancelled: () -> Boolean, progress: (Int) -> Unit
    ) {
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        var last = -1
        while (true) {
            if (cancelled()) throw IOException("Download cancelado.")
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            done += read
            val percent = if (total > 0) (done * 100 / total).toInt() else 0
            if (percent != last) {
                last = percent
                progress(percent)
            }
        }
    }
}
