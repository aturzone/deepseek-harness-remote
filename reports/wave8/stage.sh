#!/usr/bin/env bash
# Stages the app tests as tools/check check_app does, with a sample case of choice and the benches of this folder.
#   stage.sh STAGE [CASE] [VENDOR_PKG]      from the repository root; prints nothing
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd -P)"; cd "$ROOT"
stage="$1"; case="${2:-session_1000}"; pkg="${3:-vendor/blood/pkg}"
rm -rf "$stage"; mkdir -p "$stage/vendor/blood" "$stage/core/test/app"
cp -R core/{model,adapter,port,store,state,ui,text,screen,surface,app} "$stage/core/"
cp core/test/app/*.blood "$stage/core/test/app/"
for f in reports/wave8/bench/*.blood; do [[ -e "$f" ]] && cp "$f" "$stage/core/test/app/"; done
cp -R "$pkg" "$stage/vendor/blood/pkg"
eval "$(sed -n '/^strip_test_metadata/,/^}/p' tools/check)"
strip_test_metadata "$stage/vendor/blood/pkg"
python3 -B tools/demo_data.py data > "$stage/core/adapter/demo/data.blood"
sed -i "s/name = \"needs_you\" \/\/ demo only/name = \"$case\" \/\/ demo only/" "$stage/core/adapter/registry.blood"
awk '/cat > "\$stage\/core\/host_stand_in.c"/{on=1;next} on&&/^EOF$/{exit} on' tools/check > "$stage/core/host_stand_in.c"
printf 'Workspace {\n    members: ["core", "vendor/blood/pkg/**"]\n}\n' > "$stage/workspace.blood"
awk '/^check_app/{a=1} a&&/package.blood" <</{on=1;next} on&&/^EOF$/{exit} on' tools/check > "$stage/core/package.blood"
cat >> "$stage/core/host_stand_in.c" <<'C'
#include <time.h>
#include <stdio.h>
void openhub_bench_say(const uint8_t *t, size_t n) { fprintf(stderr, "BENCH %.*s\n", (int)n, (const char *)t); }
uint64_t openhub_bench_ns(void) { struct timespec t; timespec_get(&t, TIME_UTC); return (uint64_t)t.tv_sec * 1000000000u + (uint64_t)t.tv_nsec; }
C
