"""Gives the decoded APK its own identity and declares the video screen."""
import re
import sys
from pathlib import Path

OLD, NEW = "com.hkamori.liner", "com.hkamori.liner.mod"

SCREEN = """
        <activity android:name="linermod.videos.VideosActivity" android:label="Vidéos" android:icon="@drawable/linermod_videos" android:theme="@android:style/Theme.Material.NoActionBar" android:exported="true" android:launchMode="singleTask" android:taskAffinity="linermod.videos" android:configChanges="orientation|screenLayout|screenSize|smallestScreenSize|keyboard|keyboardHidden|uiMode">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service android:name="linermod.videos.VideoService" android:exported="false" android:foregroundServiceType="mediaPlayback" />
    </application>"""


def once(text, old, new):
    if text.count(old) != 1:
        sys.exit(f"Manifeste inattendu, {text.count(old)} fois : {old}")
    return text.replace(old, new)


path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
# the classes keep their package, only identifiers are renamed
text = re.sub(re.escape(OLD) + r"(?!\.MainActivity)(?![\w])", NEW, text)
text = once(text, '<application android:label="Liner"', '<application android:label="Liner Mod"')
text = once(text, "\n    </application>", SCREEN)
path.write_text(text, encoding="utf-8")
