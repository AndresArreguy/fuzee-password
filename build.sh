#!/usr/bin/env bash
# Compila y firma build/fuzee.apk. Requiere ANDROID_HOME, Rust y un JDK.
set -euo pipefail
cd "$(dirname "$0")"

: "${ANDROID_HOME:?Define ANDROID_HOME con la ruta del SDK de Android}"
PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
TOOLS="$ANDROID_HOME/build-tools/35.0.0"
NDK="${ANDROID_NDK_ROOT:-$ANDROID_HOME/ndk/27.2.12479018}"
LLVM="$(echo "$NDK"/toolchains/llvm/prebuilt/*/bin)"
MIN_API=26
OUT=build

rm -rf "$OUT/stage" "$OUT/classes" "$OUT/gen"
mkdir -p "$OUT/stage/lib" "$OUT/classes" "$OUT/gen"

# Librería de Rust, alineada a 16 KB como piden los Android nuevos.
# Quita del binario las rutas de la máquina donde se compila.
REMAP="--remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=/cargo --remap-path-prefix=$PWD=/fuzee"
build_lib() { # destino de Rust, prefijo de clang, ABI de Android
  local env_name
  env_name="$(echo "$1" | tr 'a-z-' 'A-Z_')"
  env "CARGO_TARGET_${env_name}_LINKER=$LLVM/$2$MIN_API-clang" \
      "CARGO_TARGET_${env_name}_RUSTFLAGS=-Clink-arg=-Wl,-z,max-page-size=16384 $REMAP" \
      cargo build --release --lib --target "$1"
  install -D "target/$1/release/libfuzee.so" "$OUT/stage/lib/$3/libfuzee.so"
}
build_lib aarch64-linux-android aarch64-linux-android arm64-v8a
build_lib armv7-linux-androideabi armv7a-linux-androideabi armeabi-v7a
build_lib x86_64-linux-android x86_64-linux-android x86_64

# Recursos, Java y empaquetado.
"$TOOLS/aapt2" compile --dir android/res -o "$OUT/res.zip"
"$TOOLS/aapt2" link -I "$PLATFORM" --manifest android/AndroidManifest.xml \
  -A android/assets --java "$OUT/gen" -o "$OUT/unsigned.apk" "$OUT/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath "$PLATFORM" \
  -d "$OUT/classes" $(find android/java "$OUT/gen" -name '*.java')
"$TOOLS/d8" --release --lib "$PLATFORM" --min-api $MIN_API --output "$OUT/stage" \
  $(find "$OUT/classes" -name '*.class')
(cd "$OUT/stage" && zip -qr ../unsigned.apk classes.dex lib)
"$TOOLS/zipalign" -f -P 16 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Firma. Android solo acepta una actualización firmada con la misma clave.
# Sin FUZEE_KEYSTORE se usa una clave de desarrollo, que no sirve para publicar.
if [ -n "${FUZEE_KEYSTORE:-}" ]; then
  KEY="$FUZEE_KEYSTORE"
  : "${FUZEE_KEYSTORE_PASS:?Define FUZEE_KEYSTORE_PASS con la contraseña de la clave}"
else
  KEY="$OUT/dev.keystore"
  FUZEE_KEYSTORE_PASS=android
  if [ ! -f "$KEY" ]; then
    keytool -genkeypair -keystore "$KEY" -storepass "$FUZEE_KEYSTORE_PASS" -alias fuzee \
      -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Fuzee dev"
  fi
fi
export FUZEE_KEYSTORE_PASS
"$TOOLS/apksigner" sign --ks "$KEY" --ks-pass env:FUZEE_KEYSTORE_PASS --out "$OUT/fuzee.apk" "$OUT/aligned.apk"
echo "Listo: $OUT/fuzee.apk"
