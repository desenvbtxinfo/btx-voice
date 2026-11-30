package org.pockettts.android.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

/** Tela principal do BTX Voice. Usa o motor TTS offline incluido neste mesmo app. */
class BtxActivity : Activity() {
    private enum class Tab(val title: String) {
        STUDIO("Estúdio"), SCRIPTS("Scripts"), VOICES("Voices"), PACKS("Pacotes")
    }

    private lateinit var store: BtxStore
    private lateinit var page: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private lateinit var statusView: TextView

    private var tab = Tab.STUDIO
    private var status = ""
    private var draft = ""
    private var draftTitle = ""
    private var tts: TextToSpeech? = null
    private var ready = false
    private var busy = false
    private var activeId: String? = null
    private var pending: SavedAudio? = null
    private var chunks: List<String> = emptyList()
    private var chunkIndex = 0
    private val chunkFiles = mutableListOf<File>()
    private var joining = false
    private var player: MediaPlayer? = null
    private var playingId: String? = null
    private var exporting: String? = null
    private var voiceName = ""
    @Volatile private var recording = false
    @Volatile private var discardRecording = false
    @Volatile private var cancelDownload = false
    private var downloading: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = BtxStore(this)
        val prefs = getPreferences(Context.MODE_PRIVATE)
        draft = prefs.getString("draft", "").orEmpty()
        draftTitle = prefs.getString("draft_title", "").orEmpty()

        val root = column().apply { setBackgroundColor(Palette.background) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        val header = column().apply { setPadding(dp(20), dp(12), dp(20), dp(6)) }
        header.add(label("BTX Voice", 26f, Palette.accent, true), 0)
        statusView = label("", 13f, Palette.muted)
        header.add(statusView, 0)
        root.addView(header)
        page = column().apply { setPadding(dp(16), 0, dp(16), dp(20)) }
        scroll = ScrollView(this).apply { addView(page) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        nav = LinearLayout(this).apply {
            setBackgroundColor(Palette.card)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        root.addView(nav)
        setContentView(root)
        startTts()
        render()
        removeLeftovers()
        installBundledPortuguese(false)
    }

    /** Apaga sobras de uma instalacao interrompida (cada uma pode ocupar centenas de MB). */
    private fun removeLeftovers() {
        ModelPackRepository.packsRoot(this).listFiles().orEmpty()
            .filter { it.name.startsWith(".import-") }
            .forEach { it.deleteRecursively() }
        cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("pacote-") || it.name.startsWith("parte-") }
            .forEach { it.delete() }
    }

    @Deprecated("Mantido porque a tela usa Activity simples")
    override fun onBackPressed() {
        // Durante uma instalacao, apenas minimiza para nao iniciar outra em paralelo.
        if (busy) moveTaskToBack(true) else @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------------------------------------------------------------- estrutura

    private fun render() {
        statusView.text = status
        nav.removeAllViews()
        Tab.values().forEach { item ->
            val style = if (item == tab) Style.PRIMARY else Style.SECONDARY
            nav.addView(button(item.title, style) {
                if (tab != item) {
                    tab = item
                    render()
                    scroll.scrollTo(0, 0)
                }
            }.apply { textSize = 13f; setPadding(dp(2), 0, dp(2), 0) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        val y = scroll.scrollY
        page.removeAllViews()
        when (tab) {
            Tab.STUDIO -> studio()
            Tab.SCRIPTS -> scriptsTab()
            Tab.VOICES -> voicesTab()
            Tab.PACKS -> packsTab()
        }
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun say(message: String) {
        status = message
        statusView.text = message
    }

    private val idle get() = !busy && !recording && !joining && activeId == null && downloading == null

    // ---------------------------------------------------------------- estudio

    private fun studio() {
        val packs = ModelPackRepository.list(this)
        val pack = ModelPackRepository.selectedPack(this)
        val voices = pack?.voices.orEmpty()
        val selectedId = pack?.let { ModelPackRepository.selectedVoiceId(this, it) }
        page.card {
            add(label("Voz", 18f, bold = true), 0)
            if (pack == null) {
                add(label("Nenhum pacote instalado. Abra a aba Pacotes.", color = Palette.muted))
                return@card
            }
            add(label("Idioma", 12f, Palette.muted))
            add(spinner(packs.map { languageName(it) }, packs.indexOfFirst { it.id == pack.id }) {
                val chosen = packs[it]
                if (chosen.id != pack.id) {
                    ModelPackRepository.selectPack(this@BtxActivity, chosen.id)
                    render()
                }
            }, 2)
            add(label("Voz da leitura", 12f, Palette.muted))
            add(spinner(voices.map { it.displayName }, voices.indexOfFirst { it.id == selectedId }) {
                val chosen = voices[it]
                if (chosen.id != ModelPackRepository.selectedVoiceId(this@BtxActivity, pack)) {
                    ModelPackRepository.selectVoice(this@BtxActivity, pack.id, chosen.id)
                    render()
                }
            }, 2)
            val own = voices.firstOrNull { it.id == selectedId }?.takeIf { isOwnVoice(it) }
            row(button("+ Clonar nova voz", Style.PRIMARY, idle) { newVoiceDialog() },
                button("Apagar voz", Style.DANGER, idle && own != null) {
                    own?.let { voice ->
                        confirm("Apagar a voz \"${voice.displayName}\"?") {
                            ModelPackRepository.deleteVoice(this@BtxActivity, pack, voice)
                            say("Voz apagada.")
                            render()
                        }
                    }
                }, top = 12)
        }

        page.card {
            add(label("Texto", 18f, bold = true), 0)
            if (draftTitle.isNotBlank()) add(label("Script: $draftTitle", 12f, Palette.accent))
            val counter = label("", 12f, Palette.muted).apply { gravity = Gravity.END }
            val limit = LongText.MAX_CHARS
            val input = field("Digite o que a voz deve falar", draft, 6, limit)
            scrollInside(input, 12)
            counter.text = "${draft.length} / $limit"
            input.addTextChangedListener(watcher {
                draft = it
                counter.text = "${it.length} / $limit"
            })
            add(input)
            add(counter, 2)
            row(button("Salvar script") { saveDraftAsScript() },
                button("Limpar") {
                    draft = ""
                    draftTitle = ""
                    render()
                }, top = 4)
        }

        val canSpeak = idle && ready && voices.isNotEmpty()
        page.add(button("Gerar e guardar em Voices", Style.PRIMARY, canSpeak) { speak(true) }, 16)
        page.row(button("Ouvir sem guardar", enabled = canSpeak) { speak(false) },
            button("Parar", enabled = activeId != null) { stopSpeech() })
        page.add(label("O áudio é gerado por inteligência artificial. Avise quem for ouvir.", 12f, Palette.muted), 12)
    }

    private fun languageName(pack: ModelPack) =
        CatalogPack.all.firstOrNull { it.id == pack.id }?.language ?: pack.displayName

    /** Vozes gravadas ou importadas pela pessoa tem um carimbo de data no nome do arquivo. */
    private fun isOwnVoice(voice: PackVoice) = Regex(".*-\\d{10,}\\.wav").matches(voice.fileName)

    // ---------------------------------------------------------------- scripts

    private fun scriptsTab() {
        page.add(button("+ Novo script", Style.PRIMARY) { scriptDialog(null) }, 4)
        val scripts = store.scripts()
        if (scripts.isEmpty()) {
            page.add(label("Nenhum script salvo. Crie um aqui ou use \"Salvar script\" no Estúdio.",
                color = Palette.muted), 16)
        }
        scripts.forEach { script ->
            page.card {
                add(label(script.title, 17f, bold = true), 0)
                add(label(date(script.updated), 12f, Palette.muted), 0)
                add(label(script.text.take(300), 14f, Palette.muted).apply { maxLines = 3 })
                add(label("${script.text.length} caracteres", 12f, Palette.muted), 0)
                row(button("Usar", Style.PRIMARY, activeId == null && !joining) {
                    draft = script.text
                    draftTitle = script.title
                    tab = Tab.STUDIO
                    render()
                    scroll.scrollTo(0, 0)
                }, button("Editar") { scriptDialog(script) },
                    button("Apagar", Style.DANGER) {
                        confirm("Apagar o script \"${script.title}\"?") {
                            store.deleteScript(script.id)
                            render()
                        }
                    })
            }
        }
    }

    private fun saveDraftAsScript() {
        if (draft.isBlank()) {
            toast("Digite um texto primeiro.")
            return
        }
        scriptDialog(null, draftTitle, draft)
    }

    private fun scriptDialog(script: Script?, title: String = "", text: String = "") {
        val box = dialogBox()
        val name = field("Título", script?.title ?: title, 1, 80)
        val body = field("Texto", script?.text ?: text, 6, LongText.MAX_CHARS)
        scrollInside(body, 10)
        val counter = label("${body.length()} / ${LongText.MAX_CHARS}", 12f, Palette.muted)
            .apply { gravity = Gravity.END }
        body.addTextChangedListener(watcher { counter.text = "${it.length} / ${LongText.MAX_CHARS}" })
        box.add(name)
        box.add(body)
        box.add(counter, 2)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (script == null) "Novo script" else "Editar script")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Salvar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val content = body.text.toString().trim()
            if (content.isEmpty()) {
                body.error = "Digite o texto"
                return@setOnClickListener
            }
            val heading = name.text.toString().trim().ifEmpty { shortTitle(content) }
            attempt("Script salvo.") {
                store.saveScript(Script(script?.id ?: UUID.randomUUID().toString(), heading, content,
                    System.currentTimeMillis()))
                dialog.dismiss()
            }
            render()
        }
    }

    // ---------------------------------------------------------------- voices (audios gerados)

    private fun voicesTab() {
        val audios = store.audios()
        if (audios.isEmpty()) {
            page.add(label("Os áudios criados com \"Gerar e guardar em Voices\" aparecem aqui.",
                color = Palette.muted), 12)
        }
        audios.forEach { audio ->
            page.card {
                add(label(audio.title, 17f, bold = true), 0)
                add(label("${audio.voice} · ${audio.language} · ${duration(store.file(audio))} · ${date(audio.created)}",
                    12f, Palette.muted), 0)
                add(label(audio.text.take(200), 14f, Palette.muted).apply { maxLines = 2 })
                val playing = playingId == audio.id
                row(button(if (playing) "Parar" else "Tocar", Style.PRIMARY, activeId == null) {
                    if (playing) stopPlayer() else play(audio)
                    render()
                }, button("Compartilhar") { share(audio) })
                row(button("Baixar") { export(audio) },
                    button("Renomear") { renameDialog(audio) },
                    button("Apagar", Style.DANGER) {
                        confirm("Apagar o áudio \"${audio.title}\"?") {
                            if (playingId == audio.id) stopPlayer()
                            attempt("Áudio apagado.") { store.deleteAudio(audio) }
                            render()
                        }
                    })
            }
        }
    }

    private fun play(audio: SavedAudio) {
        stopPlayer()
        val next = MediaPlayer()
        runCatching {
            next.setDataSource(store.file(audio).absolutePath)
            next.setOnCompletionListener {
                stopPlayer()
                render()
            }
            next.prepare()
            next.start()
            player = next
            playingId = audio.id
        }.onFailure {
            next.release()
            toast("Não foi possível tocar o áudio.")
        }
    }

    private fun stopPlayer() {
        player?.release()
        player = null
        playingId = null
    }

    private fun share(audio: SavedAudio) {
        attempt(null) {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", store.file(audio))
            val send = Intent(Intent.ACTION_SEND).setType("audio/wav")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(audio.title, uri)
            startActivity(Intent.createChooser(send, "Compartilhar áudio"))
        }
    }

    private fun export(audio: SavedAudio) {
        exporting = audio.fileName
        val clean = audio.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "btx-voice" }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/wav").putExtra(Intent.EXTRA_TITLE, "$clean.wav")
        runCatching { startActivityForResult(intent, REQUEST_SAVE) }
            .onFailure { toast("Nenhum app disponível para salvar o arquivo.") }
    }

    private fun renameDialog(audio: SavedAudio) {
        val box = dialogBox()
        val name = field("Nome do áudio", audio.title, 1, 80)
        box.add(name)
        AlertDialog.Builder(this).setTitle("Renomear").setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                val value = name.text.toString().trim()
                if (value.isNotEmpty()) attempt(null) { store.renameAudio(audio.id, value) }
                render()
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun duration(file: File): String {
        // WAV PCM 16 bits mono 24 kHz: 48.000 bytes por segundo.
        val seconds = ((file.length() - 44).coerceAtLeast(0) / (RATE * 2)).toInt()
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    // ---------------------------------------------------------------- pacotes

    private fun packsTab() {
        val installed = ModelPackRepository.list(this)
        val selected = ModelPackRepository.selectedPack(this)?.id
        page.add(label("Cada pacote de idioma traz uma voz pronta e permite clonar outras. " +
            "Download de cerca de 208 MB; deixe pelo menos 700 MB livres.", 13f, Palette.muted), 4)
        CatalogPack.all.forEach { item ->
            val pack = installed.firstOrNull { it.id == item.id }
            page.card {
                add(label(item.language, 17f, bold = true), 0)
                add(label("Voz incluída: ${item.voice}" + if (pack != null) " · Instalado" else "",
                    13f, if (pack != null) Palette.accent else Palette.muted), 0)
                when {
                    pack != null -> row(
                        button(if (selected == pack.id) "Em uso" else "Usar", Style.PRIMARY,
                            idle && selected != pack.id) {
                            ModelPackRepository.selectPack(this@BtxActivity, pack.id)
                            render()
                        },
                        button("Remover", Style.DANGER, idle) { removePack(pack) })
                    downloading == item.id -> add(button("Cancelar download", Style.DANGER) { cancelDownload = true })
                    item.asset == "portuguese" -> add(button("Reinstalar (já vem no app)", Style.PRIMARY, idle) {
                        installBundledPortuguese(true)
                    })
                    else -> add(button("Baixar e instalar", Style.PRIMARY, idle) { downloadPack(item) })
                }
            }
        }
        installed.filter { pack -> CatalogPack.all.none { it.id == pack.id } }.forEach { pack ->
            page.card {
                add(label(pack.displayName, 17f, bold = true), 0)
                add(label("Pacote importado", 13f, Palette.accent), 0)
                row(button("Usar", Style.PRIMARY, idle && selected != pack.id) {
                    ModelPackRepository.selectPack(this@BtxActivity, pack.id)
                    render()
                }, button("Remover", Style.DANGER, idle) { removePack(pack) })
            }
        }
        page.add(button("Importar outro pacote (.zip)", enabled = idle) {
            confirm("Importe somente pacotes de fontes em que você confia. Continuar?") {
                pick(REQUEST_PACK, "application/zip")
            }
        }, 16)
        page.add(button("Ajustes avançados do motor", enabled = idle) {
            startActivity(Intent(this, MainActivity::class.java))
        })
        page.add(label("Créditos: Pocket TTS e vozes incluídas, da Kyutai (CC BY 4.0, " +
            "creativecommons.org/licenses/by/4.0); modelos convertidos para ONNX. " +
            "PocketTTS.cpp (MIT) e Pocket TTS Android Engine (MIT).", 11f, Palette.muted), 16)
    }

    private fun removePack(pack: ModelPack) {
        confirm("Remover ${languageName(pack)}? As vozes que você clonou nesse pacote também serão apagadas. " +
            "Scripts e áudios gerados continuam salvos.") {
            work("Removendo pacote…", "Pacote removido.") { ModelPackRepository.deletePack(this, pack) }
        }
    }

    private fun installBundledPortuguese(requested: Boolean) {
        val prefs = getPreferences(Context.MODE_PRIVATE)
        if (ModelPackRepository.list(this).any { it.id == "portuguese-fp32" }) {
            if (status.isEmpty()) say("Pronto para usar.")
            return
        }
        // Se a pessoa removeu o pacote, ele so volta quando ela pedir.
        if (!requested && prefs.getBoolean("bundled_installed", false)) return
        work("Preparando o português (só na primeira vez). Não feche o app…", "Português instalado.") {
            requireSpace(MIN_FREE_INSTALL)
            assets.open(CatalogPack.BUNDLED_ASSET).use { ModelPackRepository.importPackStream(this, it) }
            prefs.edit().putBoolean("bundled_installed", true).apply()
        }
    }

    private fun downloadPack(item: CatalogPack) {
        confirm("Baixar ${item.language} (cerca de 208 MB)? Prefira usar Wi-Fi.") {
            downloading = item.id
            cancelDownload = false
            val previous = ModelPackRepository.selectedPack(this)?.id
            work("Conectando…", "${item.language} instalado.") {
                val target = File(cacheDir, "pacote-${item.asset}.zip")
                try {
                    requireSpace(MIN_FREE_DOWNLOAD)
                    PackDownloader.download(item, target, { cancelDownload }) { percent ->
                        runOnUiThread { say("Baixando ${item.language}: $percent%") }
                    }
                    runOnUiThread { say("Instalando ${item.language}…") }
                    target.inputStream().use { ModelPackRepository.importPackStream(this, it) }
                    previous?.let { ModelPackRepository.selectPack(this, it) }
                } finally {
                    target.delete()
                }
            }
        }
    }

    private fun requireSpace(bytes: Long) {
        check(filesDir.usableSpace >= bytes) {
            "Espaço insuficiente. Libere pelo menos ${bytes / 1_000_000} MB."
        }
    }

    /** Executa uma tarefa demorada fora da tela, uma por vez. */
    private fun work(running: String, done: String, task: () -> Unit) {
        if (busy) return
        busy = true
        keepScreenOn(true)
        say(running)
        render()
        thread {
            val result = runCatching(task)
            runOnUiThread {
                busy = false
                downloading = null
                keepScreenOn(false)
                say(if (result.isSuccess) done
                    else "Erro: ${result.exceptionOrNull()?.message ?: "falha desconhecida"}")
                if (!isDestroyed) render()
            }
        }
    }

    // ---------------------------------------------------------------- clonagem de voz

    private fun newVoiceDialog() {
        val box = dialogBox()
        val name = field("Nome da voz (ex.: Minha voz)", "", 1, 40)
        val consent = CheckBox(this).apply {
            text = "Esta voz é minha, ou tenho autorização da pessoa para cloná-la."
            setTextColor(Palette.text)
        }
        box.add(name)
        box.add(consent, 12)
        box.add(label("Grave de 5 a 15 segundos em um lugar silencioso, falando naturalmente.",
            13f, Palette.muted))
        var dialog: AlertDialog? = null
        fun proceed(action: () -> Unit) {
            if (!consent.isChecked) {
                toast("Marque a autorização para continuar.")
                return
            }
            voiceName = name.text.toString().trim()
            dialog?.dismiss()
            action()
        }
        box.add(button("Gravar agora", Style.PRIMARY) { proceed { startRecording() } }, 12)
        box.add(button("Importar áudio WAV") { proceed { pick(REQUEST_WAV, "audio/*") } })
        dialog = AlertDialog.Builder(this).setTitle("Clonar nova voz")
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton("Cancelar", null).show()
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        capture()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MIC) return
        say(if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Microfone liberado. Toque em Clonar nova voz outra vez."
            else "Sem permissão para o microfone.")
    }

    @SuppressLint("MissingPermission")
    private fun capture() {
        val current = ModelPackRepository.selectedPack(this) ?: return
        stopPlayer()
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 8192))
        }.getOrNull()
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            say("Não foi possível abrir o microfone.")
            return
        }
        recording = true
        discardRecording = false
        keepScreenOn(true)
        say("Gravando…")
        render()
        val clock = label("0 s de $MAX_SECONDS s", 28f, Palette.accent, true).apply { gravity = Gravity.CENTER }
        val box = dialogBox()
        box.add(label("Fale naturalmente. Grave pelo menos $MIN_SECONDS segundos.", color = Palette.muted))
        box.add(clock, 16)
        val dialog = AlertDialog.Builder(this).setTitle("Gravando").setView(box).setCancelable(false)
            .setPositiveButton("Concluir") { _, _ -> recording = false }
            .setNegativeButton("Descartar") { _, _ ->
                discardRecording = true
                recording = false
            }.show()
        val name = voiceName.ifEmpty { "Minha voz ${current.voices.size}" }
        thread {
            val result = runCatching {
                val pcm = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var shown = -1
                try {
                    recorder.startRecording()
                    while (recording && pcm.size() < RATE * 2 * MAX_SECONDS) {
                        val read = recorder.read(buffer, 0, buffer.size)
                        check(read >= 0) { "falha no microfone" }
                        pcm.write(buffer, 0, read)
                        val seconds = pcm.size() / (RATE * 2)
                        if (seconds != shown) {
                            shown = seconds
                            runOnUiThread { clock.text = "$seconds s de $MAX_SECONDS s" }
                        }
                    }
                } finally {
                    runCatching { recorder.stop() }
                    recorder.release()
                }
                if (!discardRecording) {
                    require(pcm.size() >= RATE * 2 * MIN_SECONDS) { "grave pelo menos $MIN_SECONDS segundos" }
                    val file = File(cacheDir, "gravacao.wav")
                    try {
                        file.writeBytes(wav(pcm.toByteArray()))
                        ModelPackRepository.addRecordedVoice(this, current, file, name)
                    } finally {
                        file.delete()
                    }
                }
            }
            runOnUiThread {
                recording = false
                keepScreenOn(false)
                if (dialog.isShowing) dialog.dismiss()
                say(when {
                    result.isFailure -> "Erro: ${result.exceptionOrNull()?.message}"
                    discardRecording -> "Gravação descartada."
                    else -> "Voz \"$name\" criada."
                })
                if (!isDestroyed) render()
            }
        }
    }

    private fun wav(pcm: ByteArray): ByteArray =
        ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()

    // ---------------------------------------------------------------- sintese

    private fun startTts() {
        val handler = Handler(Looper.getMainLooper())
        tts = TextToSpeech(this, { result -> handler.post {
            if (!isDestroyed) {
                ready = result == TextToSpeech.SUCCESS
                if (!ready) say("Não foi possível iniciar o motor de voz.")
                render()
            }
        } }, packageName)
        tts?.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished(utteranceId, true)
            @Deprecated("Exigido pela interface do Android")
            override fun onError(utteranceId: String?) = finished(utteranceId, false)
            override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId, false)
        })
    }

    private fun speak(keep: Boolean) {
        val client = tts ?: return
        val text = draft.trim()
        if (text.isEmpty()) {
            toast("Digite um texto.")
            return
        }
        val pack = ModelPackRepository.selectedPack(this) ?: return
        val voiceId = ModelPackRepository.selectedVoiceId(this, pack)
        val voice = pack.voices.firstOrNull { it.id == voiceId } ?: return
        val selected = client.voices?.firstOrNull { it.name == ModelPackRepository.voiceName(pack, voice) }
        if (selected == null || client.setVoice(selected) != TextToSpeech.SUCCESS) {
            say("Não foi possível usar essa voz.")
            return
        }
        stopPlayer()
        clearParts()
        chunks = LongText.split(text, minOf(LongText.CHUNK_CHARS, TextToSpeech.getMaxSpeechInputLength()))
        chunkIndex = 0
        val id = UUID.randomUUID().toString()
        activeId = id
        pending = if (!keep) null else SavedAudio(id, draftTitle.ifBlank { shortTitle(text) }, text,
            voice.displayName, languageName(pack), System.currentTimeMillis(), "$id.wav")
        keepScreenOn(true)
        say(progressMessage())
        render()
        sendChunk()
    }

    private fun progressMessage() =
        if (chunks.size <= 1) "Gerando voz… a primeira vez pode demorar."
        else "Gerando parte ${chunkIndex + 1} de ${chunks.size}. Mantenha o app aberto."

    private fun utterance(run: String, index: Int) = "$run:$index"

    /** Pede ao motor a parte atual. A proxima so e enviada quando esta terminar. */
    private fun sendChunk() {
        val client = tts ?: return
        val run = activeId ?: return
        val id = utterance(run, chunkIndex)
        val result = if (pending == null) {
            client.speak(chunks[chunkIndex], TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        } else {
            val file = File(cacheDir, "parte-$run-$chunkIndex.wav")
            chunkFiles.add(file)
            client.synthesizeToFile(chunks[chunkIndex], Bundle(), file, id)
        }
        if (result != TextToSpeech.SUCCESS) finished(id, false)
    }

    private fun finished(id: String?, ok: Boolean) = runOnUiThread {
        val run = activeId
        // Ignora avisos atrasados de uma geracao parada ou de uma parte anterior.
        if (isDestroyed || run == null || id != utterance(run, chunkIndex)) return@runOnUiThread
        val audio = pending
        val partOk = ok && (audio == null || chunkFiles.last().length() > 44)
        if (partOk && chunkIndex + 1 < chunks.size) {
            chunkIndex++
            say(progressMessage())
            sendChunk()
            return@runOnUiThread
        }
        activeId = null
        pending = null
        keepScreenOn(false)
        if (!partOk) {
            clearParts()
            say("Falha ao gerar a voz" +
                if (chunks.size > 1) " na parte ${chunkIndex + 1} de ${chunks.size}." else ".")
            render()
        } else if (audio == null) {
            say("Pronto.")
            render()
        } else {
            saveAudio(audio)
        }
    }

    private fun saveAudio(audio: SavedAudio) {
        val files = chunkFiles.toList()
        chunkFiles.clear()
        joining = true
        say("Juntando o áudio…")
        render()
        thread {
            val joined = runCatching { WavJoiner.join(files, store.file(audio)) }
            files.forEach { it.delete() }
            runOnUiThread {
                joining = false
                val saved = joined.mapCatching { store.addAudio(audio) }
                if (saved.isFailure) store.file(audio).delete()
                say(if (saved.isSuccess) "Áudio guardado na aba Voices."
                    else "Erro ao guardar o áudio: ${saved.exceptionOrNull()?.message}")
                if (!isDestroyed) render()
            }
        }
    }

    private fun clearParts() {
        chunkFiles.forEach { it.delete() }
        chunkFiles.clear()
    }

    private fun stopSpeech() {
        activeId = null
        tts?.stop()
        pending = null
        clearParts()
        keepScreenOn(false)
        say("Parado.")
        render()
    }

    // ---------------------------------------------------------------- arquivos

    private fun pick(request: Int, type: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
        runCatching { startActivityForResult(intent, request) }
            .onFailure { toast("Nenhum seletor de arquivos disponível.") }
    }

    @Deprecated("Mantido porque a tela usa Activity simples")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQUEST_SAVE -> {
                val source = File(store.audioDir, exporting ?: return)
                work("Salvando…", "Áudio salvo no celular.") {
                    requireNotNull(contentResolver.openOutputStream(uri)).use { out ->
                        source.inputStream().use { it.copyTo(out) }
                    }
                }
            }
            REQUEST_PACK -> work("Importando pacote, aguarde…", "Pacote importado.") {
                ModelPackRepository.importPack(this, uri)
            }
            REQUEST_WAV -> {
                val current = ModelPackRepository.selectedPack(this) ?: return
                val name = voiceName
                work("Importando voz…", "Voz adicionada.") {
                    val updated = ModelPackRepository.importVoice(this, current, uri)
                    if (name.isNotEmpty()) ModelPackRepository.renameLastVoice(this, updated, name)
                }
            }
        }
    }

    // ---------------------------------------------------------------- utilidades

    private fun spinner(items: List<String>, selected: Int, onPick: (Int) -> Unit) = Spinner(this).apply {
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items)
        background = context.shape(Palette.field, 12, Palette.line)
        setPopupBackgroundDrawable(context.shape(Palette.field, 12, Palette.line))
        minimumHeight = dp(48)
        setSelection(selected.coerceAtLeast(0))
        isEnabled = idle
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position in items.indices && position != selected.coerceAtLeast(0)) onPick(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    /** Limita a altura do campo e deixa o texto longo rolar dentro dele. */
    @SuppressLint("ClickableViewAccessibility")
    private fun scrollInside(input: EditText, lines: Int) {
        input.maxLines = lines
        input.isVerticalScrollBarEnabled = true
        input.setOnTouchListener { view, event ->
            val canScroll = view.canScrollVertically(1) || view.canScrollVertically(-1)
            view.parent.requestDisallowInterceptTouchEvent(
                canScroll && event.actionMasked != MotionEvent.ACTION_UP)
            false
        }
    }

    private fun field(hintText: String, value: String, lines: Int, limit: Int) = EditText(this).apply {
        hint = hintText
        setHintTextColor(Palette.muted)
        setTextColor(Palette.text)
        textSize = 16f
        background = context.shape(Palette.field, 12, Palette.line)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            (if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (lines > 1) {
            minLines = lines
            gravity = Gravity.TOP
        }
        filters = arrayOf(InputFilter.LengthFilter(limit))
        setText(value)
    }

    private fun watcher(changed: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = changed(s?.toString().orEmpty())
    }

    private fun dialogBox() = column().apply { setPadding(dp(20), dp(8), dp(20), dp(8)) }

    private fun confirm(message: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(message)
            .setPositiveButton("Confirmar") { _, _ -> action() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun attempt(success: String?, task: () -> Unit) {
        runCatching(task)
            .onSuccess { if (success != null) toast(success) }
            .onFailure { toast("Erro: ${it.message}") }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun shortTitle(text: String): String {
        val line = text.trim().replace(Regex("\\s+"), " ")
        return if (line.length <= 40) line else line.take(40).trimEnd() + "…"
    }

    private fun date(time: Long) = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(time))

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        getPreferences(Context.MODE_PRIVATE).edit()
            .putString("draft", draft).putString("draft_title", draftTitle).apply()
        super.onPause()
    }

    override fun onStop() {
        if (recording) {
            discardRecording = true
            recording = false
        }
        stopPlayer()
        super.onStop()
    }

    override fun onDestroy() {
        cancelDownload = true
        clearParts()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_PACK = 1
        const val REQUEST_WAV = 2
        const val REQUEST_SAVE = 3
        const val REQUEST_MIC = 4
        const val RATE = 24_000
        const val MIN_SECONDS = 5
        const val MAX_SECONDS = 15
        const val MIN_FREE_INSTALL = 500_000_000L
        const val MIN_FREE_DOWNLOAD = 700_000_000L
    }
}
