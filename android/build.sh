#!/usr/bin/env bash
# Usage (Git Bash): android/build.sh <Liner.apk>   -> android/build/Liner-Mod.apk
set -euo pipefail
[ $# -eq 1 ] && [ -f "$1" ] || { echo "Usage : android/build.sh <Liner.apk>" >&2; exit 1; }
original="$(realpath "$1")"
cd "$(dirname "$0")"

sdk="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
tools="$sdk/build-tools/35.0.0"
platform="$(cygpath -w "$sdk/platforms/android-35/android.jar")"
apktool="$(ls "$sdk"/apktool/apktool_*.jar | tail -1)"
java_home="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.home = //p' | tr -d '\r')"
key=.local/liner-mod.keystore
pass=.local/password

rm -rf build && mkdir -p build/classes build/test build/dex .local

if [ ! -f "$key" ]; then
  # losing this key means uninstalling the mod before the next version
  openssl rand -hex 24 > "$pass"
  "$(cygpath "$java_home")/bin/keytool" -genkeypair -keystore "$key" -storetype PKCS12 -alias mod -keyalg RSA -keysize 3072 \
    -validity 10000 -dname "CN=Liner Mod" -storepass:file "$pass"
fi

echo "1/5 Code vidéo"
javac -nowarn -encoding UTF-8 -d build/test src/linermod/videos/Names.java test/NamesTest.java
java -cp build/test linermod.videos.NamesTest
javac -nowarn -Xlint:-options -encoding UTF-8 --release 11 -cp "$platform" -d build/classes src/linermod/videos/*.java
"$tools/d8.bat" --release --min-api 24 --lib "$platform" --output build/dex $(find build/classes -name '*.class')

echo "2/5 Décodage de l'APK"
java -jar "$apktool" d -q -s -f -o build/decoded "$original"
[ ! -e build/decoded/classes2.dex ] || { echo "L'APK contient déjà classes2.dex" >&2; exit 1; }

echo "3/5 Manifeste et icône"
python patch_manifest.py build/decoded/AndroidManifest.xml
cp res/drawable/linermod_videos.xml build/decoded/res/drawable/
cp build/dex/classes.dex build/decoded/classes2.dex

echo "4/5 Assemblage"
java -jar "$apktool" b -q -o build/unsigned.apk build/decoded
"$tools/zipalign.exe" -f -P 16 4 build/unsigned.apk build/aligned.apk

echo "5/5 Signature"
"$tools/apksigner.bat" sign --ks "$key" --ks-key-alias mod --ks-pass "file:$pass" --out build/Liner-Mod.apk build/aligned.apk
"$tools/apksigner.bat" verify --min-sdk-version 24 build/Liner-Mod.apk
"$tools/zipalign.exe" -c -P 16 4 build/Liner-Mod.apk
rm -rf build/unsigned.apk build/aligned.apk build/Liner-Mod.apk.idsig
echo "OK : android/build/Liner-Mod.apk"
