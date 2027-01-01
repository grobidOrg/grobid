#!/usr/bin/env bash

# Build and install JEP, which GROBID runs its Deep Learning models with, in the current Python
# environment, then copy its native library where GROBID looks for it (grobid-home/lib).
#
# The version is the one of the black.ninia:jep dependency in build.gradle: the native library and
# the Java part of JEP must have the same version.
#
# Run it after DeLFT is installed (JEP builds its numpy support against the installed numpy), with
# the Python environment activated and JAVA_HOME pointing to a JDK:
#
#   ./grobid-home/scripts/install_jep_lib.sh
#
# Supported platforms: Linux x86_64 and macOS.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." >/dev/null 2>&1 && pwd)"

JEP_VERSION="$(grep -oE 'black\.ninia:jep:[0-9][0-9.]*' "${REPO_ROOT}/build.gradle" | head -n 1 | cut -d: -f3 || true)"
if [ -z "${JEP_VERSION}" ]; then
  echo "Error: no black.ninia:jep dependency found in ${REPO_ROOT}/build.gradle" >&2
  exit 1
fi

case "$(uname -s)-$(uname -m)" in
  Linux-x86_64) TARGET="${REPO_ROOT}/grobid-home/lib/lin-64/jep/libjep.so" ;;
  Darwin-x86_64) TARGET="${REPO_ROOT}/grobid-home/lib/mac-64/libjep.dylib" ;;
  Darwin-arm64) TARGET="${REPO_ROOT}/grobid-home/lib/mac_arm-64/libjep.dylib" ;;
  *)
    echo "Error: unsupported platform $(uname -s) $(uname -m). Install JEP in a Python environment with" >&2
    echo "       'pip install jep==${JEP_VERSION}' and start GROBID with this environment activated." >&2
    exit 1
    ;;
esac

echo "Installing JEP ${JEP_VERSION} with $(command -v python3)..."
python3 -m pip install --no-cache-dir "jep==${JEP_VERSION}"

# the extension module of the installed package, e.g. jep.cpython-311-x86_64-linux-gnu.so
# (find_spec does not import it: it can only be loaded from a JVM)
JEP_LIB="$(python3 - <<'PYTHON'
import glob, importlib.util, os, sys
directory = os.path.dirname(importlib.util.find_spec("jep").origin)
libraries = glob.glob(os.path.join(directory, "jep.*.so"))
if len(libraries) != 1:
    sys.exit(f"Error: expected one native library jep.*.so in {directory}, found {libraries}")
print(libraries[0])
PYTHON
)"

mkdir -p "$(dirname "${TARGET}")"
cp "${JEP_LIB}" "${TARGET}"
echo "${JEP_LIB} copied to ${TARGET}"
