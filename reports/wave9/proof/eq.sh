#!/usr/bin/env bash
# eq.sh BASE NEW [SCENE...]: same pixels on every driver? The drivers run side by side.
W=/home/atur/Workspace/openhub-tmp/w9; a=$1; b=$2; shift 2; S="${*:-$(ls $W/scene/*.scene | awk 'NR%5==1')}"
for g in ${GPUS:-0 1 2}; do ( t=$(mktemp -d); $W/gpu/$a $g hash x $S 2>/dev/null > $t/a & $W/gpu/$b $g hash x $S 2>/dev/null > $t/b; wait
  n=$(wc -l < $t/b); m=$(paste -d' ' $t/a $t/b | awk '$2!=$4{print $1}' | tr '\n' ' '); [[ $n -eq $(wc -w <<< "$S") && -z $m ]] && echo "gpu $g ${ROT:+rot $ROT }${ENC:+enc $ENC }: $n frames equal" || echo "gpu $g ${ROT:+rot $ROT }${ENC:+enc $ENC }: of $n DIFFERENT: $m"; rm -r $t ) & done; wait
