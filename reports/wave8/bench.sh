#!/usr/bin/env bash
# bench.sh [NAME-OF-TEST] [CASE]: stages and runs a bench of this folder on the host, release build.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd -P)"; stage="${STAGE:-$here/../../build/wave8/base}"
"$here/stage.sh" "$stage" "${2:-session_1000}" ${PKG:-}
cd "$stage" && timeout "${LIMIT:-300}" "${BLOOD:-$HOME/.blood/bin/blood}" test core/test/app --release --show-output -k "${1:-wave8 bench}" 2>&1 | tail -${LINES_OUT:-40}
