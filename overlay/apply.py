"""Transforma o codigo-base (commit fixo) no BTX Voice."""
import re
import shutil
import sys
from pathlib import Path

root = Path(sys.argv[1])
here = Path(__file__).resolve().parent
main = root / "app/src/main"
pkg = main / "java/org/pockettts/android/engine"


def replace(path, old, new, count=1):
    text = path.read_text(encoding="utf-8")
    if text.count(old) < 1:
        sys.exit(f"Trecho nao encontrado em {path.name}: {old!r}")
    path.write_text(text.replace(old, new, count), encoding="utf-8")


for name in ("BtxActivity.kt", "BtxData.kt", "BtxUi.kt", "BtxLongText.kt"):
    shutil.copy(here / name, pkg / name)

repo = pkg / "ModelPackRepository.kt"
# Permite instalar pacotes que vem dentro do APK ou que o proprio app baixou.
replace(repo, "    fun importPack(context: Context, uri: Uri): ModelPack {\n",
        """    fun importPack(context: Context, uri: Uri): ModelPack =
        openSelectedDocument(context, uri, R.string.error_open_pack).use { importPackStream(context, it) }

    fun importPackStream(context: Context, source: InputStream): ModelPack {
""")
replace(repo, "openSelectedDocument(context, uri, R.string.error_open_pack).use { input ->\n                ZipInputStream",
        "source.let { input ->\n                ZipInputStream")
# Reinstalar um pacote nao pode apagar as vozes que a pessoa clonou nele.
replace(repo, "            if (destination.exists()) require(",
        "            keepUserVoices(destination, pack)\n            if (destination.exists()) require(")
# Nome de arquivo unico: o motor guarda cache de voz pelo nome do arquivo.
replace(repo, 'val targetName = "$id.wav"', 'val targetName = "$id-${System.currentTimeMillis()}.wav"')
replace(repo, "    fun deletePack(", '''    private fun keepUserVoices(installed: File, incoming: ModelPack) {
        if (!File(installed, "manifest.json").isFile) return
        val old = readManifest(installed)
        val extra = old.voices.filter { voice -> incoming.voices.none { it.id == voice.id } }
        extra.forEach {
            File(old.voicesDir, it.fileName)
                .copyTo(File(incoming.voicesDir.apply { mkdirs() }, it.fileName), overwrite = true)
        }
        writeManifest(incoming.copy(voices = incoming.voices + extra))
    }

    fun addRecordedVoice(context: Context, pack: ModelPack, source: File, name: String) {
        val current = requireNotNull(find(context, pack.id))
        val id = "gravacao-${System.currentTimeMillis()}"
        source.copyTo(File(current.voicesDir.apply { mkdirs() }, "$id.wav"))
        writeManifest(current.copy(voices = current.voices + PackVoice(id, name, "$id.wav")))
        selectVoice(context, current.id, id)
    }

    fun renameLastVoice(context: Context, pack: ModelPack, name: String) {
        val last = pack.voices.lastOrNull() ?: return
        writeManifest(pack.copy(voices = pack.voices.dropLast(1) + last.copy(displayName = name)))
        selectVoice(context, pack.id, last.id)
    }

    fun deleteVoice(context: Context, pack: ModelPack, voice: PackVoice) {
        val current = find(context, pack.id) ?: return
        writeManifest(current.copy(voices = current.voices.filter { it.id != voice.id }))
        File(current.voicesDir, voice.fileName).delete()
        val stem = voice.fileName.substringBeforeLast('.')
        File(current.voicesDir, ".cache").listFiles().orEmpty()
            .filter { it.name.startsWith("$stem.") }
            .forEach { it.delete() }
    }

    fun deletePack(''')

gradle = root / "app/build.gradle.kts"
replace(gradle, 'applicationId = "org.pockettts.android.engine"', 'applicationId = "com.btxvoice.app"')
replace(gradle, 'versionCode = 27', 'versionCode = 29')
replace(gradle, 'versionName = "0.5.6-rc2"', 'versionName = "1.2.0"')
# O ZIP do portugues ja e comprimido; guardar sem recomprimir acelera a instalacao.
replace(gradle, "    buildFeatures { buildConfig = true }\n",
        '    buildFeatures { buildConfig = true }\n    androidResources { noCompress += "zip" }\n')

manifest = main / "AndroidManifest.xml"
replace(manifest, "    <application", '    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n    <uses-permission android:name="android.permission.INTERNET" />\n    <application')
# BtxActivity vira a tela inicial; a original fica como "Ajustes avancados".
replace(manifest, '''            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
''', "")
replace(manifest, '        <activity android:name=".MainActivity"', '''        <activity android:name=".BtxActivity" android:exported="true"
            android:theme="@style/BtxTheme"
            android:enableOnBackInvokedCallback="false"
            android:screenOrientation="portrait"
            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboard|keyboardHidden|uiMode|density|fontScale"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <provider android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.files" android:exported="false"
            android:grantUriPermissions="true">
            <meta-data android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/btx_paths" />
        </provider>
        <activity android:name=".MainActivity"''')
replace(manifest, "@drawable/pocket_voice_hero", "@drawable/btx_icon", 2)
shutil.copy(here / "btx_icon.xml", main / "res/drawable-nodpi/btx_icon.xml")

for strings in main.glob("res/values*/strings.xml"):
    text = strings.read_text(encoding="utf-8")
    text = re.sub(r'(<string name="app_name"[^>]*>).*?(</string>)', r"\1BTX Voice\2", text)
    strings.write_text(text, encoding="utf-8")
shutil.copy(here / "btx_styles.xml", main / "res/values/btx_styles.xml")
shutil.copy(here / "btx_paths.xml", main / "res/xml/btx_paths.xml")
print("BTX Voice aplicado.")
