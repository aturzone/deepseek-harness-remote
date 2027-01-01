#!/bin/bash
# usage: runtests.sh <pkg dir> [extra cflags]
CCX=$CC; cd "$1/ui/android/host"; shift; CC=${CCX:-$(command -v clang-23 || command -v clang || echo gcc)}
H=test_stubs; O=$(mktemp -d)
$CC -std=c23 -Wall -Wextra -Werror "$@" -DTEST_VK_RENDERER -I$H vulkan_android_test.c -lm -ldl -pthread -o $O/r && $O/r &
$CC -std=c23 -Wall -Wextra -Werror "$@" -DTEST_VK_TEXT -idirafter $H vulkan_android_test.c -lm -o $O/t && $O/t & wait; rm -rf $O
