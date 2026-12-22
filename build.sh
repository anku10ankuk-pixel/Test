#!/usr/bin/env bash
set -euo pipefail

# Zero-dependency Android APK build script using standard Android SDK Build-Tools.
# Works identically locally and inside GitHub Actions.

APP_NAME="${APP_NAME:-TurboLane-v1.0.0}"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
COMPILE_SDK="${COMPILE_SDK:-35}"
BUILD_TOOLS="${BUILD_TOOLS:-35.0.0}"

ANDROID_JAR="${SDK_ROOT}/platforms/android-${COMPILE_SDK}/android.jar"
BT_DIR="${SDK_ROOT}/build-tools/${BUILD_TOOLS}"
AAPT2="${BT_DIR}/aapt2"
D8="${BT_DIR}/d8"
ZIPALIGN="${BT_DIR}/zipalign"
APKSIGNER="${BT_DIR}/apksigner"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SRC_DIR="${ROOT_DIR}/app/src/main"
BUILD_DIR="${ROOT_DIR}/build"
DIST_DIR="${ROOT_DIR}/dist"
GEN_DIR="${BUILD_DIR}/gen"
RES_DIR="${BUILD_DIR}/res"
CLASSES_DIR="${BUILD_DIR}/classes"
DEX_DIR="${BUILD_DIR}/dex"

rm -rf "${BUILD_DIR}"
mkdir -p "${GEN_DIR}" "${RES_DIR}" "${CLASSES_DIR}" "${DEX_DIR}" "${DIST_DIR}"

for tool in "${AAPT2}" "${D8}" "${ZIPALIGN}" "${APKSIGNER}" javac keytool; do
  if [[ ! -x "${tool}" ]] && ! command -v "${tool}" >/dev/null 2>&1; then
    echo "ERROR: Missing required tool: ${tool}" >&2
    exit 1
  fi
done

if [[ ! -f "${ANDROID_JAR}" ]]; then
  echo "ERROR: Missing Android platform jar: ${ANDROID_JAR}" >&2
  exit 1
fi

echo "==> [1/6] Compiling resources with aapt2..."
"${AAPT2}" compile --dir "${SRC_DIR}/res" -o "${RES_DIR}/resources.zip"

echo "==> [2/6] Linking resources and generating R.java..."
"${AAPT2}" link \
  -o "${BUILD_DIR}/unsigned.apk" \
  -I "${ANDROID_JAR}" \
  --manifest "${SRC_DIR}/AndroidManifest.xml" \
  --java "${GEN_DIR}" \
  --auto-add-overlay \
  "${RES_DIR}/resources.zip"

echo "==> [3/6] Compiling Java sources..."
mapfile -t JAVA_FILES < <(find "${SRC_DIR}/java" "${GEN_DIR}" -name '*.java' | sort)
javac \
  --release 11 \
  -encoding UTF-8 \
  -classpath "${ANDROID_JAR}" \
  -d "${CLASSES_DIR}" \
  "${JAVA_FILES[@]}"

echo "==> [4/6] Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "${CLASSES_DIR}" -name '*.class' | sort)
"${D8}" \
  --release \
  --min-api 24 \
  --lib "${ANDROID_JAR}" \
  --output "${DEX_DIR}" \
  "${CLASS_FILES[@]}"

echo "==> [5/6] Packaging DEX and aligning APK..."
cp "${BUILD_DIR}/unsigned.apk" "${BUILD_DIR}/packaged.apk"
(
  cd "${DEX_DIR}"
  zip -q -u "${BUILD_DIR}/packaged.apk" classes*.dex
)
"${ZIPALIGN}" -f -p 4 "${BUILD_DIR}/packaged.apk" "${BUILD_DIR}/aligned.apk"

echo "==> [6/6] Signing APK..."
KEYSTORE="${KEYSTORE_PATH:-${BUILD_DIR}/turbolane-release.keystore}"
KS_PASS="${KEYSTORE_PASS:-turbolane123}"
KEY_ALIAS="${KEY_ALIAS:-turbolane}"
KEY_PASS="${KEY_PASS:-turbolane123}"

if [[ ! -f "${KEYSTORE}" ]]; then
  keytool -genkeypair -v \
    -keystore "${KEYSTORE}" \
    -storetype PKCS12 \
    -storepass "${KS_PASS}" \
    -alias "${KEY_ALIAS}" \
    -keypass "${KEY_PASS}" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Turbo Lane, O=TurboLane, C=UA" >/dev/null 2>&1
fi

OUT_APK="${DIST_DIR}/${APP_NAME}.apk"
"${APKSIGNER}" sign \
  --ks "${KEYSTORE}" \
  --ks-pass "pass:${KS_PASS}" \
  --ks-key-alias "${KEY_ALIAS}" \
  --key-pass "pass:${KEY_PASS}" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "${OUT_APK}" \
  "${BUILD_DIR}/aligned.apk"

echo "==> Verifying signature..."
"${APKSIGNER}" verify --print-certs "${OUT_APK}"

echo "==> Done! APK built at: ${OUT_APK}"
ls -lh "${OUT_APK}"
