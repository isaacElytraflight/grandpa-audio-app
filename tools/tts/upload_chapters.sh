#!/bin/bash
# Uploads finished chapter MP3s to the OT/NT audio pre-releases until all 1,189 are up.
cd "${TTS_DIR:-$(dirname "$0")}"
touch uploaded.txt
REPO=isaacElytraflight/grandpa-audio-app
while true; do
  for f in out/asv-*.mp3; do
    [ -e "$f" ] || continue
    n=$(basename "$f")
    grep -qx "$n" uploaded.txt && continue
    b=$((10#$(echo "$n" | cut -d- -f2)))
    if [ $b -le 39 ]; then tag=bible-audio-ot-v1; else tag=bible-audio-nt-v1; fi
    if gh release upload "$tag" "$f" --repo $REPO --clobber >/dev/null 2>>upload_err.log; then
      echo "$n" >> uploaded.txt
    else
      echo "$(date +%T) failed $n" >> upload_err.log; sleep 20
    fi
  done
  c=$(wc -l < uploaded.txt)
  echo "$(date +%T) uploaded $c/1189"
  [ "$c" -ge 1189 ] && { echo ALL UPLOADED; exit 0; }
  sleep 120
done
