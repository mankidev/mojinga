#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
ANDROID_JAR="${ANDROID_JAR:-$ROOT/tools/android33.jar}"
R8_JAR="$ROOT/tools/r8.jar"
DEBUG_KEYSTORE="$ROOT/tools/debug.keystore"
SIGNING_ENV="${MOJINGA_SIGNING_ENV:-$HOME/keys/mojinga-release.env}"
OUT="$ROOT/build"
LIBDEX="$ROOT/.libdex"
MIN_SDK=26
TARGET_SDK=33

if [ -z "${JAVA_HOME:-}" ]; then
  for candidate in /data/data/com.termux/files/usr/lib/jvm/java-21-openjdk /usr/lib/jvm/java-21-openjdk; do
    [ -x "$candidate/bin/javac" ] && JAVA_HOME="$candidate" && break
  done
fi
[ -x "${JAVA_HOME:-}/bin/javac" ] || { echo "JDK 21 not found, set JAVA_HOME" >&2; exit 1; }
for tool in aapt2 zipalign apksigner zip; do
  command -v "$tool" >/dev/null || { echo "$tool not found" >&2; exit 1; }
done
[ -f "$R8_JAR" ] || curl -sfL -o "$R8_JAR" https://dl.google.com/android/maven2/com/android/tools/r8/8.13.25/r8-8.13.25.jar

FAST_JVM=(-XX:TieredStopAtLevel=1 -XX:+UseSerialGC)
D8() { "$JAVA_HOME/bin/java" "${FAST_JVM[@]}" -cp "$R8_JAR" com.android.tools.r8.D8 "$@"; }

LIBS=("$ROOT"/app/libs/*.jar)
CLASSPATH="$(printf '%s:' "${LIBS[@]}")"
LIBSUM="$(cat "${LIBS[@]}" | sha256sum | cut -c1-16)"
if [ ! -f "$LIBDEX/$LIBSUM/classes.dex" ]; then
  echo ">> d8 libraries"
  rm -rf "$LIBDEX" && mkdir -p "$LIBDEX/$LIBSUM"
  D8 --release --lib "$ANDROID_JAR" --min-api $MIN_SDK --output "$LIBDEX/$LIBSUM" "${LIBS[@]}"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
DEV_ON=false
[ "${DEV:-0}" = "1" ] && DEV_ON=true && echo ">> developer build"
mkdir -p "$OUT/gen/com/mojinga"
printf 'package com.mojinga;\n\npublic final class Dev {\n    public static final boolean ON = %s;\n\n    private Dev() {\n    }\n}\n' "$DEV_ON" > "$OUT/gen/com/mojinga/Dev.java"

echo ">> aapt2"
RESCACHE="$ROOT/.rescache"
RESSUM="$(command find "$ROOT/app/src/main/res" -type f -print0 | sort -z | xargs -0 sha256sum | sha256sum | cut -c1-16)"
if [ -f "$RESCACHE/$RESSUM.zip" ]; then
  cp "$RESCACHE/$RESSUM.zip" "$OUT/res.zip"
else
  aapt2 compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"
  rm -rf "$RESCACHE" && mkdir -p "$RESCACHE" && cp "$OUT/res.zip" "$RESCACHE/$RESSUM.zip"
fi
ASSETS="$ROOT/app/src/main/assets"
if [ "$DEV_ON" = false ]; then
  cp -r "$ASSETS" "$OUT/assets"
  for page in "$OUT"/assets/*.html; do
    sed -i '/^<script>.*window\.__jank={/d' "$page"
  done
  ASSETS="$OUT/assets"
fi
aapt2 link -o "$OUT/base.apk" -I "$ANDROID_JAR" --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -R "$OUT/res.zip" -A "$ASSETS" --java "$OUT/gen" \
  --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK --auto-add-overlay

echo ">> javac"
command find "$ROOT/app/src/main/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" "${FAST_JVM[@]/#/-J}" --release 11 -encoding UTF-8 -nowarn -Xlint:-options \
  -cp "$ANDROID_JAR:$CLASSPATH" -d "$OUT/classes" "@$OUT/sources.txt" 2>"$OUT/javac.log" \
  || { cat "$OUT/javac.log" >&2; exit 1; }

echo ">> d8 app"
command find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
D8 --release --lib "$ANDROID_JAR" $(printf -- '--classpath %s ' "${LIBS[@]}") \
  --min-api $MIN_SDK --output "$OUT/dex" "@$OUT/classes.txt"

echo ">> package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
n=2
for dex in $(ls "$LIBDEX/$LIBSUM"/classes*.dex | sort -V); do
  cp "$dex" "$OUT/dex/classes$n.dex"
  n=$((n + 1))
done
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes*.dex)
zipalign -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo ">> sign"
if [ -f "$SIGNING_ENV" ]; then
  set -a; . "$SIGNING_ENV"; set +a
  apksigner sign --ks "$MOJINGA_KEYSTORE" --ks-key-alias "${MOJINGA_KEY_ALIAS:-mojinga}" \
    --ks-pass env:MOJINGA_KS_PASS --key-pass env:MOJINGA_KS_PASS --min-sdk-version $MIN_SDK \
    --out "$OUT/mojinga.apk" "$OUT/aligned.apk"
else
  [ -f "$DEBUG_KEYSTORE" ] || keytool -genkeypair -keystore "$DEBUG_KEYSTORE" -storetype PKCS12 -alias debug \
    -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Mojinga Debug" >/dev/null
  apksigner sign --ks "$DEBUG_KEYSTORE" --ks-pass pass:android --key-pass pass:android \
    --min-sdk-version $MIN_SDK --out "$OUT/mojinga.apk" "$OUT/aligned.apk"
fi
[ "$DEV_ON" = true ] || apksigner verify --min-sdk-version $MIN_SDK "$OUT/mojinga.apk"
echo "OK -> $OUT/mojinga.apk ($(du -h "$OUT/mojinga.apk" | cut -f1))"
