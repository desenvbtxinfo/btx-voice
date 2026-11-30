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


shutil.copy(here / "BtxActivity.kt", pkg / "BtxActivity.kt")

replace(pkg / "ModelPackRepository.kt", "    fun deletePack(", '''    fun addRecordedVoice(context: Context, pack: ModelPack, source: File, name: String) {
        val id = "gravacao-${System.currentTimeMillis()}"
        source.copyTo(File(pack.voicesDir.apply { mkdirs() }, "$id.wav"))
        writeManifest(pack.copy(voices = pack.voices + PackVoice(id, name, "$id.wav")))
        selectVoice(context, pack.id, id)
    }

    fun deletePack(''')

gradle = root / "app/build.gradle.kts"
replace(gradle, 'applicationId = "org.pockettts.android.engine"', 'applicationId = "com.btxvoice.app"')
replace(gradle, 'versionName = "0.5.6-rc2"', 'versionName = "1.0.0"')

manifest = main / "AndroidManifest.xml"
replace(manifest, "    <application", '    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n    <application')
# BtxActivity vira a tela inicial; a original fica como "Ajustes avancados".
replace(manifest, '''            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
''', "")
replace(manifest, '        <activity android:name=".MainActivity"', '''        <activity android:name=".BtxActivity" android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <activity android:name=".MainActivity"''')
replace(manifest, "@drawable/pocket_voice_hero", "@drawable/btx_icon", 2)
shutil.copy(here / "btx_icon.xml", main / "res/drawable-nodpi/btx_icon.xml")

for strings in main.glob("res/values*/strings.xml"):
    text = strings.read_text(encoding="utf-8")
    text = re.sub(r'(<string name="app_name"[^>]*>).*?(</string>)', r"\1BTX Voice\2", text)
    strings.write_text(text, encoding="utf-8")
print("BTX Voice aplicado.")
