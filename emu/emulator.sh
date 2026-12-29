#!/usr/bin/env bash
set -uo pipefail
cd "$(dirname "$0")/.."
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_AVD_HOME="$HOME/avd"; mkdir -p "$ANDROID_AVD_HOME"
IMG="system-images;android-$API;google_apis;x86_64"
yes | sdkmanager --install "$IMG" emulator platform-tools > /tmp/sdk.log 2>&1 || tail -5 /tmp/sdk.log
echo no | avdmanager create avd -n t -k "$IMG" -d pixel_5 --force > /dev/null
sed -i '/^hw.keyboard/d' "$ANDROID_AVD_HOME/t.avd/config.ini"; echo "hw.keyboard=no" >> "$ANDROID_AVD_HOME/t.avd/config.ini"
emulator -avd t -no-window -gpu swiftshader_indirect -no-snapshot -no-audio -no-boot-anim -memory 4096 -cores 4 > /tmp/emu.log 2>&1 &
sleep 15; kill -0 $! || { cat /tmp/emu.log; exit 1; }
timeout 420 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { tail -30 /tmp/emu.log; exit 1; }
python3 -m pip install -q pillow
python3 emu/run.py
