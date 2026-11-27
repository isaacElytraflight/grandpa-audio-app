#!/bin/bash
# Uploads finished chapter MP3s (out/<workId>-NNN.mp3) to the per-book pre-release egw-<workId>-v1 until all are up.
# Pre-releases are invisible to Obtainium (which only follows the latest full release), so app updates stay clean.
# Usage: EGW_DIR=/path/to/data ./upload_egw.sh      (needs `gh` logged in with write access to the repo)
set -u
D="${EGW_DIR:-$(dirname "$0")/data}"; cd "$D"
REPO=isaacElytraflight/grandpa-audio-app
TOTAL=$(python3 - <<'P'
import json,glob
print(sum(len(json.load(open(f))["chapters"]) for f in glob.glob("work/*/chapters.json")))
P
)
touch uploaded.txt
create_release() {  # $1 = work id
  local id="$1" title
  title=$(python3 -c "import json;print(json.load(open('work/$id/chapters.json'))['title'])")
  gh release view "egw-$id-v1" --repo $REPO >/dev/null 2>&1 || gh release create "egw-$id-v1" --repo $REPO --target main --prerelease --latest=false \
    --title "Audio: $title (Kokoro voice)" \
    --notes "Chapter-by-chapter audio of \"$title\" by Ellen G. White (public-domain edition), read by the Kokoro-82M open-source voice (af_heart, 0.9x), 48 kbps MP3. Files are named $id-NNN.mp3. These are data files for the Grandpa Audio app, not an app release." >/dev/null
}
while true; do
  for f in out/*.mp3; do
    [ -e "$f" ] || continue
    n=$(basename "$f"); grep -qx "$n" uploaded.txt && continue
    id=${n%-[0-9][0-9][0-9].mp3}
    if gh release upload "egw-$id-v1" "$f" --repo $REPO --clobber >/dev/null 2>>upload_err.log; then
      echo "$n" >> uploaded.txt
    else
      create_release "$id" 2>>upload_err.log; echo "$(date +%T) retry $n" >> upload_err.log; sleep 10
    fi
  done
  c=$(wc -l < uploaded.txt); echo "$(date +%T) uploaded $c/$TOTAL"
  [ "$c" -ge "$TOTAL" ] && { echo ALL UPLOADED; exit 0; }
  sleep 120
done
