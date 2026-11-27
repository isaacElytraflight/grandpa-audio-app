#!/usr/bin/env python3
"""Project Gutenberg texts: Patriarchs and Prophets (#79498, 1890/1913) and The Great Controversy (#25833, 1911)."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from prep_common import *

def titlecase(s):
    small = {"of","the","and","in","to","a","an","at","by","for","on","from","with"}
    w = s.lower().replace("’", "’").split()
    return " ".join(x if (i and x in small) else x[:1].upper() + x[1:] for i, x in enumerate(w))

def strip_footnotes(lines):
    out = []
    for l in lines:
        if re.match(r"^Footnote \d+:", l): break
        out.append(l)
    return out

# ---- Patriarchs and Prophets
L = open(f"{ROOT}/src/patriarchs.txt", encoding="utf8").read().split("\n")
start = next(i for i, l in enumerate(L) if l.strip() == "WHY WAS SIN PERMITTED?—1")
end = next(i for i, l in enumerate(L) if l.strip() == "APPENDIX" and i > start)
heads = []; exp = 1
for i in range(start, end):
    m = re.match(r"^ {8,}([A-Z][^a-z]+?)\s*[—-]\s*(\d+)\s*$", L[i])
    if m and int(m.group(2)) == exp:
        heads.append((exp, titlecase(m.group(1)), i)); exp += 1
assert exp == 74, exp
chapters = []
for k, (n, t, i) in enumerate(heads):
    stop = heads[k + 1][2] if k + 1 < len(heads) else end
    body = strip_footnotes(L[i + 1: stop])
    chapters.append({"number": n, "title": t, "paras": paragraphs_from_blank_separated(body)})
write_work("patriarchs_and_prophets", "Patriarchs and Prophets", chapters, {"year": 1890})

# ---- The Great Controversy (1911 edition)
L = open(f"{ROOT}/src/gc.txt", encoding="utf8").read().split("\n")
start = next(i for i, l in enumerate(L) if l.strip() == "1. THE DESTRUCTION OF JERUSALEM.")
end = next(i for i, l in enumerate(L) if l.strip() == "APPENDIX." and i > start)
heads = []; exp = 1
for i in range(start, end):
    m = re.match(r"^\s*(\d+)\. ([“\"A-Z][^a-z]*)$", L[i])
    if m and int(m.group(1)) == exp:
        heads.append((exp, titlecase(m.group(2).strip().rstrip(".").strip("“”\"")), i)); exp += 1
assert exp == 43, exp
chapters = []
for k, (n, t, i) in enumerate(heads):
    stop = heads[k + 1][2] if k + 1 < len(heads) else end
    chapters.append({"number": n, "title": t, "paras": paragraphs_from_blank_separated(L[i + 1: stop])})
write_work("great_controversy_kokoro", "The Great Controversy", chapters, {"year": 1911})
