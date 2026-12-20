#!/bin/sh
set -eu
cd "$(dirname "$0")"
tools=$(cd "${RELAY_TOOLS:-../../work/dev}" && pwd)
assets="$tools/phonebuild"
sdk=${ANDROID_JAR:-"$assets/android-36/android.jar"}
bt=${BUILD_TOOLS:-"$assets/android-16"}
xp=${XPOSED_API:-"$assets/api-82.jar"}
jbin=${JRE_BIN:-"$tools/jre/Contents/Home/bin"}
build=../build/apk
mkdir -p "$build/classes" "$build/dex" ../../outputs
"$jbin/java" -jar "$tools/ecj.jar" -source 1.8 -target 1.8 -encoding UTF-8 -proc:none -cp "$xp:$sdk" -d "$build/classes" src/zak/relay/*.java ../shared/zak/relay/*.java
"$jbin/java" -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 36 --lib "$sdk" --classpath "$xp" --output "$build/dex" "$build"/classes/zak/relay/*.class
"$bt/aapt2" compile --dir res -o "$build/drawable.zip"
"$bt/aapt2" link -I "$sdk" --manifest AndroidManifest.xml -A assets -o "$build/base.apk" "$build/drawable.zip"
zip -X -j -q "$build/base.apk" "$build/dex/classes.dex"
"$bt/zipalign" -f 4 "$build/base.apk" "$build/aligned.apk"
out=../../outputs/Mi-iPhone-Linkenhance-LSPosed-v0.4.2-beta.apk
if [ -z "${ZAK_KEYSTORE:-}" ] || [ -z "${ZAK_PASSWORD_FILE:-}" ]; then
    echo "Unsigned build created in $build. Set ZAK_KEYSTORE and ZAK_PASSWORD_FILE to sign."
    exit 0
fi
"$jbin/java" -jar "$bt/lib/apksigner.jar" sign --ks "$ZAK_KEYSTORE" --ks-pass "file:$ZAK_PASSWORD_FILE" --v4-signing-enabled false --out "$out" "$build/aligned.apk"
"$jbin/java" -jar "$bt/lib/apksigner.jar" verify --verbose "$out"
"$bt/aapt2" dump badging "$out" | head -10
