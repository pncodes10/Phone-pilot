#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."; ROOT=$PWD; mkdir -p out
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
chmod +x android-app/gradlew
key() { keytool -genkeypair -keystore "$1" -storepass android -keypass android -alias pilot -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=$2" >/dev/null 2>&1; }
key /tmp/k1.ks One; key /tmp/k2.ks Two
pilot() {  # name, version, code, own-update-server?, key
  rm -rf /tmp/pp; cp -r android-app /tmp/pp
  sed -i "s/versionCode 31/versionCode $3/; s/versionName '0.27'/versionName '$2'/" /tmp/pp/app/build.gradle
  if [ "$4" = 1 ]; then sed -i 's#https://github.com/pncodes10/Phone-pilot"#http://10.0.2.2:8000"#' /tmp/pp/app/src/main/java/dev/phonepilot/Updater.java
    grep -q 10.0.2.2:8000 /tmp/pp/app/src/main/java/dev/phonepilot/Updater.java; fi
  (cd /tmp/pp && ./gradlew --no-daemon -q assembleRelease)
  "$BT/apksigner" sign --ks "/tmp/$5.ks" --ks-pass pass:android --out "$ROOT/out/$1.apk" /tmp/pp/app/build/outputs/apk/release/app-release-unsigned.apk
}
if [ "${LIVE:-}" = 1 ]; then  # the released app, as users download it
  curl -sSfL -o out/pp27.apk https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk; sha256sum out/pp27.apk
else
pilot pp27 0.27 31 0 k1
pilot upd27 0.27 31 1 k1
pilot upd28 0.28 32 1 k1
pilot upd29other 0.29 33 1 k2
fi
android-app/gradlew --no-daemon -q -p emu assembleDebug
for f in host1 host2 bubble driver newa newb; do cp emu/helper/build/outputs/apk/$f/debug/*.apk out/$f.apk; done
curl -sSfL -o out/pp26.apk https://github.com/pncodes10/Phone-pilot/releases/download/v0.26/PhonePilot.apk
ls -l out
