#!/usr/bin/env bash
# app_tests.sh STAGE [blood test flags...]: app tests with the usual sample case, staged like tools/check.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd -P)"; st="$1"; shift
"$here/stage.sh" "$st" needs_you; rm -f "$st"/core/test/app/*_bench.blood
cd "$st" && timeout "${LIMIT:-115}" "${BLOOD:-$HOME/.blood/bin/blood}" test core/test/app "$@" 2>&1 | tail -${LINES_OUT:-60}
