#!/usr/bin/env bash
# rt.sh PKG: upstream renderer and text tests, plain (clang -Werror) and with sanitizers (gcc), side by side
W=/home/atur/Workspace/openhub-tmp; bash $W/w6-patch/runtests.sh $1 2>&1 | sed 's/^/plain: /' & CC=gcc bash $W/w6-patch/runtests.sh $1 -w -Wno-error -fsanitize=address,undefined -fno-sanitize-recover 2>&1 | sed 's/^/asan+ubsan: /' & wait
