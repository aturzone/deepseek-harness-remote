#!/usr/bin/env bash
# mk_up.sh TO PATCH...: upstream pkg at the pin (with tests and shader sources) plus patches
set -euo pipefail; to=$1; shift; rm -rf "$to"; mkdir -p "$to/pkg/ui"; B=/home/atur/Workspace/blood/pkg
cp -r $B/ui/android $B/ui/linux $B/ui/mac "$to/pkg/ui/"; cp $B/ui/*.h "$to/pkg/ui/"
for p in "$@"; do (cd "$to" && patch -s -F0 -p1 < "$p"); done
