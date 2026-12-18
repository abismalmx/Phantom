#!/usr/bin/env bash
set -Eeuo pipefail

project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$project_dir"
version=1.0.6
case "${1:-}" in
  '') check_only=false ;;
  --check) check_only=true ;;
  *) echo "Uso: $0 [--check]" >&2; exit 2 ;;
esac

# Reuse the local JDK, SDK, Gradle caches and debug signing identity.
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.jdks/temurin-17" ]]; then
  export JAVA_HOME="$HOME/.jdks/temurin-17"
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
command -v java >/dev/null || { echo 'Falta JDK 17 (JAVA_HOME).' >&2; exit 1; }
command -v python3 >/dev/null || { echo 'Falta python3.' >&2; exit 1; }
command -v sha256sum >/dev/null || { echo 'Falta sha256sum.' >&2; exit 1; }
java_major="$(java -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p')"
if [[ ! "$java_major" =~ ^[0-9]+$ ]] || (( java_major < 17 || java_major > 21 )); then
  echo 'Gradle 8.7 requiere un JDK compatible: usa JDK 17 a 21 mediante JAVA_HOME.' >&2
  exit 1
fi
sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk_dir" && -f local.properties ]]; then
  sdk_dir="$(sed -n 's/^sdk.dir=//p' local.properties | head -n 1)"
fi
sdk_dir="${sdk_dir:-$HOME/Android/Sdk}"
export ANDROID_HOME="$sdk_dir"
tools_dir="$sdk_dir/build-tools/35.0.0"
for tool in aapt apksigner; do
  [[ -x "$tools_dir/$tool" ]] || { echo "Falta $tools_dir/$tool" >&2; exit 1; }
done
[[ -f "$sdk_dir/platforms/android-35/android.jar" ]] || { echo 'Falta Android SDK Platform 35.' >&2; exit 1; }
[[ -x ./gradlew ]] || { echo 'Falta el ejecutable gradlew.' >&2; exit 1; }
python3 - "$version" <<'PY'
from pathlib import Path
import re, sys
text = Path('app/build.gradle').read_text()
assert re.search(r'versionName\s+"' + re.escape(sys.argv[1]) + '"', text), 'La versión del proyecto no coincide'
PY
if "$check_only"; then
  echo "Configuración válida para Phantom $version. No se ha compilado ningún APK."
  exit 0
fi

run_dir="$(mktemp -d "$project_dir/.apk-build-${version}-XXXXXX")"
log_file="$run_dir/build.log"
trap 'echo "Error. Revisa el log: $log_file" >&2' ERR
exec > >(tee -a "$log_file") 2>&1
echo "Compilando Phantom $version (debug firmado). Log: $log_file"
./gradlew --no-daemon --console=plain --max-workers=2 \
  -Dorg.gradle.jvmargs=-Xmx1024m -Pkotlin.compiler.execution.strategy=in-process \
  assembleDebug

# Verify the actual output and metadata, then expose a versioned copy.
source_apk="$project_dir/app/build/outputs/apk/debug/app-debug.apk"
metadata="$project_dir/app/build/outputs/apk/debug/output-metadata.json"
python3 - "$metadata" "$source_apk" "$version" <<'PY'
import json, pathlib, sys, zipfile
metadata = json.loads(pathlib.Path(sys.argv[1]).read_text())
assert metadata['applicationId'] == 'dev.phantom.app'
assert metadata['elements'][0]['versionName'] == sys.argv[3]
with zipfile.ZipFile(sys.argv[2]) as apk:
    assert apk.testzip() is None
    assert 'AndroidManifest.xml' in apk.namelist()
PY
"$tools_dir/apksigner" verify --verbose --print-certs "$source_apk"
badging="$("$tools_dir/aapt" dump badging "$source_apk")"
[[ "$badging" == *"package: name='dev.phantom.app'"* ]]
[[ "$badging" == *"versionName='$version'"* ]]
final_apk="$run_dir/Phantom-${version}-debug.apk"
cp -- "$source_apk" "$final_apk"
cp -- "$metadata" "$run_dir/output-metadata.json"
sha256sum "$final_apk" > "$final_apk.sha256"
echo "APK verificado: $final_apk"
echo "Checksum: $final_apk.sha256"
