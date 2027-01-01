#!/usr/bin/env bash
set -euo pipefail; W=/home/atur/Workspace/openhub-tmp/w9; H=$W/up/$1/pkg/ui/android/host
clang -std=c23 -O2 -g -Wall -Wextra -Werror -Wno-unused-function -Wno-macro-redefined ${CFLAGS:-} -I$H -I$W/gpu/inc -I$W/gpu/stub -idirafter $H/test_stubs $W/gpu/host.c -lm -ldl -pthread -o $W/gpu/$1
