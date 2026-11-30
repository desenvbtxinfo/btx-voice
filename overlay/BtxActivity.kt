package org.pockettts.android.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.concurrent.thread

/** Tela principal do BTX Voice. Usa o motor TTS offline incluido neste mesmo app. */
class BtxActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var consent: CheckBox
    private lateinit var record: Button
    private lateinit var importWav: Button
    private lateinit var importModel: Button
    private lateinit var voices: Spinner
    private lateinit var input: EditText
    private lateinit var play: Button
    private lateinit var save: Button
    private lateinit var stop: Button

    private var pack: ModelPack? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var busy = false
    private var activeId: String? = null
    private var pendingFile: File? = null
    private var finishedFile: File? = null
    @Volatile private var recording = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(20), bars.top + dp(20), dp(20), bars.bottom + dp(20))
            insets
        }
        fun label(value: String, size: Float = 15f) = TextView(this).apply {
            text = value
            textSize = size
            setPadding(0, dp(10), 0, dp(4))
        }.also { content.addView(it) }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            setOnClickListener { action() }
        }.also { content.addView(it) }

        label("BTX Voice", 30f)
        status = label("")

        label("1. Modelo de voz em português", 20f)
        button("Baixar modelo (abre o navegador)") { openDownloads() }
        importModel = button("Importar o ZIP do modelo") { pick(REQUEST_MODEL, "application/zip") }

        label("2. Sua voz", 20f)
        consent = CheckBox(this).apply {
            text = "Esta voz é minha, ou tenho autorização da pessoa para cloná-la."
            setOnCheckedChangeListener { _, _ -> refreshButtons() }
        }
        content.addView(consent)
        label("Grave de 5 a 15 segundos em um lugar silencioso, falando naturalmente.")
        record = button("Gravar minha voz") { if (recording) recording = false else startRecording() }
        importWav = button("Importar áudio WAV") { pick(REQUEST_WAV, "audio/*") }
        label("Voz usada na leitura:")
        voices = Spinner(this)
        content.addView(voices)

        label("3. Texto", 20f)
        input = EditText(this).apply {
            hint = "Digite o que a voz deve falar"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 4
            filters = arrayOf(InputFilter.LengthFilter(TextToSpeech.getMaxSpeechInputLength()))
        }
        content.addView(input, LinearLayout.LayoutParams(-1, -2))
        play = button("Ouvir") { speak(false) }
        save = button("Salvar áudio (WAV)") { speak(true) }
        stop = button("Parar") { stopSpeech() }
        label("O áudio é gerado por inteligência artificial. Avise quem for ouvir.")
        button("Ajustes avançados") { startActivity(Intent(this, MainActivity::class.java)) }
        label("Motor: Pocket TTS (Kyutai, CC BY 4.0), PocketTTS.cpp (MIT) e Pocket TTS Android Engine (MIT).", 12f)

        voices.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val current = pack ?: return
                val voice = current.voices.getOrNull(position) ?: return
                ModelPackRepository.selectVoice(this@BtxActivity, current.id, voice.id)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        setContentView(ScrollView(this).apply { addView(content) })
        startTts()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun startTts() {
        val handler = Handler(Looper.getMainLooper())
        tts = TextToSpeech(this, { result -> handler.post {
            ready = result == TextToSpeech.SUCCESS
            if (!ready) status.text = "Não foi possível iniciar o motor de voz."
            refreshButtons()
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

    private fun reload() {
        val portuguese = ModelPackRepository.list(this).filter { it.locale.language == "pt" }
        val selected = ModelPackRepository.selectedPack(this)
        pack = portuguese.firstOrNull { it.id == selected?.id } ?: portuguese.firstOrNull()
        pack?.let { ModelPackRepository.selectPack(this, it.id) }
        val list = pack?.voices.orEmpty()
        voices.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            list.map { it.displayName })
        pack?.let { current ->
            val id = ModelPackRepository.selectedVoiceId(this, current)
            voices.setSelection(list.indexOfFirst { it.id == id }.coerceAtLeast(0))
        }
        if (!busy) status.text = if (pack == null) "Comece pelo passo 1." else "Modelo em português pronto."
        refreshButtons()
    }

    private fun refreshButtons() {
        val idle = !busy && !recording && activeId == null
        val hasVoice = !pack?.voices.isNullOrEmpty()
        importModel.isEnabled = idle
        record.isEnabled = recording || (idle && pack != null && consent.isChecked)
        importWav.isEnabled = idle && pack != null && consent.isChecked
        voices.isEnabled = idle
        play.isEnabled = idle && ready && hasVoice
        save.isEnabled = idle && ready && hasVoice
        stop.isEnabled = activeId != null
    }

    private fun openDownloads() {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MODEL_URL))) }
            .onFailure { status.text = "Abra no navegador: $MODEL_URL" }
    }

    private fun pick(request: Int, type: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
        runCatching { startActivityForResult(intent, request) }
            .onFailure { status.text = "Nenhum seletor de arquivos disponível." }
    }

    @Deprecated("Mantido porque a tela usa Activity simples")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SAVE) {
            val source = finishedFile
            val target = data?.data
            if (resultCode == RESULT_OK && source != null && target != null) {
                work("Salvando…", "Áudio salvo.") {
                    requireNotNull(contentResolver.openOutputStream(target)).use { out ->
                        source.inputStream().use { it.copyTo(out) }
                    }
                    source.delete()
                }
            }
            return
        }
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_MODEL) {
            work("Importando modelo, aguarde…", "Modelo importado.") {
                ModelPackRepository.importPack(this, uri)
            }
        } else if (requestCode == REQUEST_WAV) {
            val current = pack ?: return
            work("Importando voz…", "Voz adicionada.") { ModelPackRepository.importVoice(this, current, uri) }
        }
    }

    private fun work(running: String, done: String, task: () -> Unit) {
        busy = true
        status.text = running
        refreshButtons()
        thread {
            val result = runCatching(task)
            runOnUiThread {
                busy = false
                reload()
                status.text = if (result.isSuccess) done
                    else "Erro: ${result.exceptionOrNull()?.message ?: "falha desconhecida"}"
            }
        }
    }

    private fun startRecording() {
        if (!consent.isChecked) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        capture()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MIC) return
        status.text = if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Microfone liberado. Toque em Gravar." else "Sem permissão para o microfone."
    }

    @SuppressLint("MissingPermission")
    private fun capture() {
        val current = pack ?: return
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 8192))
        }.getOrNull()
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            status.text = "Não foi possível abrir o microfone."
            return
        }
        recording = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        record.text = "Parar gravação"
        status.text = "Gravando… (para sozinho em 15 segundos)"
        refreshButtons()
        thread {
            val result = runCatching {
                val pcm = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                try {
                    recorder.startRecording()
                    while (recording && pcm.size() < RATE * 2 * MAX_SECONDS) {
                        val read = recorder.read(buffer, 0, buffer.size)
                        check(read >= 0) { "falha no microfone" }
                        pcm.write(buffer, 0, read)
                    }
                } finally {
                    runCatching { recorder.stop() }
                    recorder.release()
                }
                require(pcm.size() >= RATE * 2 * MIN_SECONDS) { "grave pelo menos $MIN_SECONDS segundos" }
                val file = File(cacheDir, "gravacao.wav")
                try {
                    file.writeBytes(wav(pcm.toByteArray()))
                    val name = "Minha voz ${current.voices.size + 1}"
                    ModelPackRepository.addRecordedVoice(this, current, file, name)
                } finally {
                    file.delete()
                }
            }
            runOnUiThread {
                recording = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                record.text = "Gravar minha voz"
                reload()
                status.text = if (result.isSuccess) "Voz gravada. Agora digite o texto."
                    else "Erro: ${result.exceptionOrNull()?.message}"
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

    private fun speak(toFile: Boolean) {
        val client = tts ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) {
            status.text = "Digite um texto."
            return
        }
        val current = pack ?: return
        val voice = current.voices.getOrNull(voices.selectedItemPosition) ?: return
        val selected = client.voices?.firstOrNull { it.name == ModelPackRepository.voiceName(current, voice) }
        if (selected == null || client.setVoice(selected) != TextToSpeech.SUCCESS) {
            status.text = "Não foi possível usar essa voz."
            return
        }
        val id = UUID.randomUUID().toString()
        activeId = id
        pendingFile = if (toFile) File(cacheDir, "btx-voice.wav") else null
        status.text = "Gerando voz… a primeira vez pode demorar."
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        refreshButtons()
        val file = pendingFile
        val result = if (file == null) client.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
            else client.synthesizeToFile(text, Bundle(), file, id)
        if (result != TextToSpeech.SUCCESS) finished(id, false)
    }

    private fun finished(id: String?, ok: Boolean) = runOnUiThread {
        if (id != null && id == activeId) {
            activeId = null
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val file = pendingFile
            pendingFile = null
            status.text = if (ok) "Pronto." else "Falha ao gerar a voz."
            refreshButtons()
            if (ok && file != null) {
                finishedFile = file
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/wav").putExtra(Intent.EXTRA_TITLE, "btx-voice.wav")
                runCatching { startActivityForResult(intent, REQUEST_SAVE) }
                    .onFailure { status.text = "Nenhum app disponível para salvar o arquivo." }
            }
        }
    }

    private fun stopSpeech() {
        activeId = null
        pendingFile = null
        tts?.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Parado."
        refreshButtons()
    }

    override fun onStop() {
        recording = false
        super.onStop()
    }

    override fun onDestroy() {
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val MODEL_URL = "https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine/releases/latest/download/PocketTTS-portuguese-FP32.zip"
        const val REQUEST_MODEL = 1
        const val REQUEST_WAV = 2
        const val REQUEST_SAVE = 3
        const val REQUEST_MIC = 4
        const val RATE = 24_000
        const val MIN_SECONDS = 5
        const val MAX_SECONDS = 15
    }
}
