#!/data/data/com.termux/files/usr/bin/sh
# Build/sign Server Supervisor on the phone itself (no gradle).
set -e
SDK="$HOME/android-sdk"
ANDROID_JAR="$(ls "$SDK"/platforms/*/android.jar 2>/dev/null | sort -V | tail -1)"
AAPT2="$(command -v aapt2 || echo "$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/aapt2")"
D8="$(command -v d8 || echo "$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/d8")"
APKSIGNER="$(command -v apksigner || echo "$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/apksigner")"
[ -n "$ANDROID_JAR" ] || { echo "android.jar missing"; exit 1; }

cd "$(dirname "$0")"
rm -rf out
mkdir -p out/classes

"$AAPT2" link -o out/base.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml

javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
      -d out/classes $(find src -name "*.java") 2>&1 | grep -v "^warning:" || true
find out/classes -name "*.class" | head

"$D8" --lib "$ANDROID_JAR" --min-api 24 --output out $(find out/classes -name "*.class")

( cd out && jar uf base.apk classes.dex )

KEYSTORE="$(pwd)/keystore.jks"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias supervisor \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass supervisorpass -keypass supervisorpass \
    -dname "CN=Server Supervisor, O=local" 2>&1 | tail -2
fi
"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass pass:supervisorpass \
      --key-pass pass:supervisorpass --out out/supervisor.apk out/base.apk
"$APKSIGNER" verify out/supervisor.apk && echo "SIGNED_OK"
ls -l "$(pwd)/out/supervisor.apk"
