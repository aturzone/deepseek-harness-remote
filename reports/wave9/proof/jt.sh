#!/usr/bin/env bash
# jt.sh PKG: the rule's test on a plain JVM
set -e; o=$(mktemp -d); trap 'rm -rf $o' EXIT; cd "$1/pkg/ui/android/tests"
javac -Xlint:all --release 11 -d $o ../java/org/bloodlang/ui/FrameBacklog.java FrameBacklogTest.java; java -cp $o org.bloodlang.ui.FrameBacklogTest
