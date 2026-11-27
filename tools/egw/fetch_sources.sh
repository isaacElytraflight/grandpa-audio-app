#!/bin/bash
# Downloads the public-domain source texts into $EGW_DIR/src (default: tools/egw/data/src).
# Every source is a pre-1927 US publication (public domain in the US); see README.md.
set -e
D="${EGW_DIR:-$(dirname "$0")/data}/src"; mkdir -p "$D"; cd "$D"
CCEL=https://ccel.org/ccel/white
for p in desire:desire acts:acts prophets:prophets steps:steps; do   # Desire of Ages 1898, Acts 1911, Prophets and Kings 1917, Steps to Christ 1892
  curl -fL --retry 3 --retry-delay 5 --max-time 300 -o "${p%%:*}.txt" "$CCEL/${p##*:}/cache/${p##*:}.txt" & done
GUT=https://gutenberg.pglaf.org                                                 # Project Gutenberg mirror
curl -fL --retry 3 --retry-delay 5 --max-time 300 -o patriarchs.txt $GUT/7/9/4/9/79498/79498-0.txt &      # Patriarchs and Prophets 1890
curl -fL --retry 3 --retry-delay 5 --max-time 300 -o gc.txt $GUT/2/5/8/3/25833/25833-0.txt &             # The Great Controversy 1911
IA=https://archive.org/download
curl -fL --retry 3 --retry-delay 5 --max-time 900 -o sop1.txt $IA/SpiritOfProphecyVolume1/SpiritOfProphecyVolume1_djvu.txt &          # 1870
curl -fL --retry 3 --retry-delay 5 --max-time 900 -o sop2.txt "$IA/SpiritOfProphecyVolumeII/Spirit%20OfProphecyVolumeII_djvu.txt" &   # 1877
curl -fL --retry 3 --retry-delay 5 --max-time 900 -o sop3.txt $IA/SpiritOfProphecyVolumeIII/SpiritOfProphecyVolumeIII_djvu.txt &      # 1878
curl -fL --retry 3 --retry-delay 5 --max-time 900 -o sop4.txt $IA/SpiritOfProphecyVolumeIV/SpiritOfProphecyVolumeIV_djvu.txt &        # 1884
curl -fL --retry 3 --retry-delay 5 --max-time 900 -o ew93.txt $IA/earlywritingsofm00whit/earlywritingsofm00whit_djvu.txt &            # Early Writings, 1893 edition
wait
for f in desire acts prophets steps patriarchs gc sop1 sop2 sop3 sop4 ew93; do [ -s "$f.txt" ] || { echo "MISSING $f.txt" >&2; exit 1; }; done; ls -l
