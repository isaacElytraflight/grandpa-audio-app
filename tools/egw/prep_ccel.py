#!/usr/bin/env python3
"""CCEL plain text of PD EGW books (desire, acts, prophets, steps)."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from prep_common import *
BOOKS = {
 "desire": ("desire_of_ages_kokoro", "The Desire of Ages", 1898, "PREFACE"),
 "acts": ("acts_of_the_apostles", "The Acts of the Apostles", 1911, "PREFACE"),
 "prophets": ("prophets_and_kings", "Prophets and Kings", 1917, "FOREWORD"),
 "steps": ("steps_to_christ_kokoro", "Steps to Christ", 1892, "FOREWORD"),
}
for key, (wid, title, year, pre) in BOOKS.items():
    L = open(f"{ROOT}/src/{key}.txt", encoding="utf8", errors="replace").read().split("\n")
    end = next(i for i, l in enumerate(L) if re.match(r"^\s*Indexes\s*$", l))
    heads = []
    for i, l in enumerate(L[:end]):
        m = re.match(r"^\s*Chapter (\d+)\b", l)
        if m: heads.append((int(m.group(1)), i))
    # drop duplicates (keep ascending sequence)
    seq = []; exp = 1
    for n, i in heads:
        if n == exp: seq.append((n, i)); exp += 1
    chapters = []
    # front matter: from preface heading to first chapter
    pi = next((i for i, l in enumerate(L[:seq[0][1]]) if l.strip().upper() == pre), None)
    if False and pi is not None:   # publishers' modern front matter is not included
        paras = paragraphs_from_blank_separated(L[pi + 1: seq[0][1]])
        paras = [p for p in paras if not re.match(r"^_{3,}$", p)]
        chapters.append({"number": 0, "title": pre.capitalize(), "paras": paras})
    for k, (n, i) in enumerate(seq):
        stop = seq[k + 1][1] if k + 1 < len(seq) else end
        body = L[i + 1: stop]
        same = re.search(r'/(?:&gt;|>)\s*(\S.*)$', L[i])      # garbled heading: 'Chapter 62" />The Feast...'
        if same:
            ctitle = clean_para(same.group(1)).strip('"')
        else:
            j = 0
            while j < len(body) and not body[j].strip(): j += 1
            ctitle = clean_para(body[j]).strip('"') if j < len(body) else f"Chapter {n}"
            body = body[j + 1:]
        body = [l for l in body if not re.match(r"^\s*_{10,}\s*$", l)]
        paras = paragraphs_from_blank_separated(body)
        chapters.append({"number": n, "title": ctitle, "paras": paras})
    nums = [c["number"] for c in chapters]
    print(key, "chapters", len(seq), "last", seq[-1][0])
    write_work(wid, title, chapters, {"year": year})
