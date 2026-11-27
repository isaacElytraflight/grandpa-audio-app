#!/usr/bin/env python3
"""Internet Archive OCR text (public-domain 19th-century printings): Spirit of Prophecy vols 1-4 (1870-84), Early Writings (1893 ed.)."""
import os, re, sys, difflib, collections
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from prep_common import *

def norm(s): return re.sub(r"[^a-z]", "", s.lower().replace("¬", ""))

def toc_titles(kind, L, a, b):
    seg = L[a:b]
    titles = []
    if kind == "dots":      # "CHAPTER I." then "Title,. 17"
        i = 0
        while i < len(seg):
            if re.match(r"^\W*CHAP\w{2,4}\b", seg[i], re.I):
                j = i + 1
                while j < len(seg) and (not seg[j].strip() or len(seg[j].strip()) < 5): j += 1
                t = re.sub(r"[\s.,_\-:]*\d*\s*$", "", seg[j]).strip()
                t = re.sub(r"[\s.,_\-]+$", "", t)
                titles.append(re.sub(r"\s+", " ", t)); i = j
            i += 1
    elif kind == "caps":    # sop4: CHAPTER I. then TITLE line(s)
        i = 0
        while i < len(seg):
            if re.match(r"^\W*CHAP\w{2,4}\b", seg[i], re.I):
                j = i + 1
                while j < len(seg) and (not seg[j].strip() or len(seg[j].strip()) < 6 or not re.match(r"^[A-Za-z0-9 ’'.,:;\-—“”?!]+$", seg[j].strip()) or seg[j].strip().upper().startswith("CONTENTS")): j += 1
                titles.append(re.sub(r"\s+", " ", seg[j].strip().rstrip(".")))
                i = j
            i += 1
    elif kind == "plain":   # ew93: "Title  page"
        for l in seg:
            m = re.match(r"^(.*?)[\s_.,:\-]+(\d{1,3})\s*$", l.strip())
            if m and "CONTENTS" not in l and len(m.group(1)) > 3:
                titles.append(re.sub(r"\s+", " ", m.group(1)).strip(" _.,-"))
    return titles

def find_headings(L, titles, start, minlen=15, thr=0.86, need_chapter=True, reject_numbered=False, forced=None):
    forced = forced or {}
    heads = []; pos = start
    for k, t in enumerate(titles):
        nt = norm(t.replace('Wm.', 'William')); nt2 = norm(t); best = None
        if k + 1 in forced:   # page with the chapter start is missing from the scan: start at known text
            i = next(i for i in range(pos, len(L)) if L[i].strip().startswith(forced[k + 1]))
            heads.append(i - 1); pos = i - 1 + minlen; print('  (forced start)', k + 1, t); continue
        for i in range(pos, len(L)):
            s = L[i].strip()
            if not s or len(s) > len(t) + 25: continue
            if reject_numbered and re.search(r'\d\s*$|^\d', s): continue   # running head with page number
            ns = norm(s)
            if len(ns) < max(3, int(len(nt) * 0.6)): continue
            if need_chapter and not any(re.match(r'^\s*CHAP\w{2,4}\b', L[j], re.I) for j in range(max(0, i - 7), i)): continue
            r = max(difflib.SequenceMatcher(None, ns, nt).ratio(), difflib.SequenceMatcher(None, ns, nt2).ratio())
            if r >= thr:
                best = i; break
        if best is None:
            print("  !! heading not found:", k + 1, t); heads.append(None)
        else:
            heads.append(best); pos = best + minlen
    # second pass: headings whose CHAPTER label was garbled; search between the found neighbours
    for k, t in enumerate(titles):
        if heads[k] is not None: continue
        lo = max([h for h in heads[:k] if h is not None] or [start - minlen]) + minlen
        hi = min([h for h in heads[k + 1:] if h is not None] or [len(L)])
        nt = norm(t.replace('Wm.', 'William'))
        # some chapters have a CHAPTER label but no title line in the scan: use the first label between the neighbours
        if need_chapter:
            lab = [i for i in range(lo, hi) if re.match(r'^\W*CHAP\w{2,4}\b', L[i], re.I)]
            if lab:
                heads[k] = lab[0]; print("  (found by CHAPTER label only)", k + 1, t); continue
        for i in range(lo, hi):
            s_ = L[i].strip()
            if not s_ or len(s_) > len(t) + 25: continue
            if reject_numbered and re.search(r'\d\s*$|^\d', s_): continue
            ns = norm(s_)
            if len(ns) < max(3, int(len(nt) * 0.6)): continue
            if difflib.SequenceMatcher(None, ns, nt).ratio() >= thr:
                heads[k] = i; print("  (found without CHAPTER label)", k + 1, t); break
    return heads

def build_paras(lines, vocab):
    """OCR lines -> paragraphs: drop page numbers / running heads, rejoin hyphenation, keep blank-line breaks after sentence ends."""
    out = []; buf = ""
    def flush():
        nonlocal buf
        if buf.strip(): out.append(buf.strip())
        buf = ""
    pending_break = False
    for l in lines:
        s = l.strip()
        if not s:
            pending_break = True; continue
        if re.fullmatch(r"[\divxlcIVXLC\s.,*†‡§|]+", s) and len(s) < 8: continue          # page numbers
        if len(s) < 60 and s == s.upper() and re.search(r"[A-Z]{4}", s) and not re.search(r"[a-z]", s) and not s.endswith((".”", ".\"")) and len(s.split()) <= 8:
            # running head / sub-heading: becomes its own short paragraph only if it ends a sentence-less block
            continue   # running head / page furniture: drop
        s = re.sub(r"\s+", " ", s)
        if len(s) < 70 and re.match(r"^[\d\*†‡]{1,3}\s+(?:[123]\s)?[A-Z][a-z]{1,8}\.?\s+\d+\s*[:;.,]?\s*\d", s): continue   # footnote scripture ref
        if pending_break and buf and re.search(r"[.?!”\"’']\s*$", buf) and re.match(r"^[\"“‘'A-Z0-9]", s):
            flush()
        pending_break = False
        if buf.endswith("¬"):
            buf = buf[:-1] + s
        elif buf.endswith("-") and re.match(r"^[a-z]", s) and re.search(r"[A-Za-z]-$", buf):
            m = re.search(r"([A-Za-z’']+)-$", buf); l_ = m.group(1); r_ = re.match(r"([A-Za-z’']+)", s).group(1)
            j = (l_ + r_).lower()
            if vocab[j] > 0 or not (vocab[l_.lower()] > 0 and vocab[r_.lower()] > 0 and len(l_) >= 3):
                buf = buf[:-1] + s
            else:
                buf += s
        else:
            buf = (buf + " " + s).strip() if buf else s
    flush()
    return out

def process(key, wid, title, year, tockind, toc_a, toc_b, extra_start=0, prepend=(), override=None, fix=None):
    L = open(f"{ROOT}/src/{key}.txt", encoding="utf8", errors="replace").read().split("\n")
    if toc_b is None:
        toc_b = next(i for i in range(toc_a + 30, len(L)) if re.match(r"^\s*THE\s+GREAT\s+CONTROVERSY\.?\s*$", L[i]))
    titles = list(prepend) + toc_titles(tockind, L, toc_a, toc_b)
    if override: titles = list(override)
    def tclean(t):
        t = re.split(r"\s*[,.;]\s*[.,;]|\s+\.\s", t)[0]
        return FIX.get(re.sub(r"[\s,.;:_]+$", "", t), re.sub(r"[\s,.;:_]+$", "", t))
    titles = [tclean(t) for t in titles]
    print(key, "toc titles:", len(titles))
    heads = find_headings(L, titles, toc_b + extra_start, thr=(0.7 if key == 'sop4' else 0.86), need_chapter=(key != 'ew93'), reject_numbered=(key == 'ew93'), forced=FORCED.get(key))
    vocab = collections.Counter(w.lower() for w in re.findall(r"[A-Za-z’']+", " ".join(L)))
    chapters = []
    valid = [(k, h) for k, h in enumerate(heads) if h is not None]
    for idx, (k, h) in enumerate(valid):
        stop = valid[idx + 1][1] if idx + 1 < len(valid) else len(L)
        body = L[h + 1: stop]
        paras = build_paras(body, vocab)
        paras = [clean_para(p) if not p.startswith("§") else p for p in paras]
        if key == 'sop4' and k == 33 and paras: paras[0] = re.sub(r"^or death\. ", "", paras[0])   # tail of the missing page
        paras = [drop_garble(fix_ocr(p, vocab), vocab) for p in paras]
        paras = [p for p in paras if p]
        paras = [re.sub(r"\b([a-z]{2,})-([a-z]{2,})\b", lambda m: m.group(1)+m.group(2) if min(vocab[m.group(1)], vocab[m.group(2)]) <= 2 or vocab[m.group(1)+m.group(2)] >= 2 else m.group(0), p) for p in paras]
        if idx + 1 == len(valid): paras = trim_tail(key, paras)
        while paras and len(paras[-1].split()) <= 3 and not re.search(r"[.!?”\"]$", paras[-1]): paras.pop()   # page-number debris
        if paras: paras[-1] = re.sub(r"\s+(?:[IVXLivxl]{2,6}\s+\w{1,4}|\S*\s*CHAPTER\b.*)$", "", paras[-1])   # scan debris at the chapter end
        if key == 'ew93' and k == 0: continue   # compilers' introduction, not Ellen White's text
        chapters.append({"number": k + (0 if key == 'ew93' else 1), "title": titles[k].title() if titles[k].isupper() else titles[k], "paras": paras})
    write_work(wid, title, chapters, {"year": year, "missing": [k + 1 for k, h in enumerate(heads) if h is None]})
    return chapters

SIMPLE_FIXES = [(r"\b(?:tlie|tiie|tbe|tho)\b", "the"), (r"\b(?:bis|liis)\b", "his"), (r"\bbim\b", "him"), (r"\bail\b", "all"),
                (r"\b(?:ot|ol|oi)\b(?= [a-z])", "of"), (r"\bWm\.", "William")]

def fix_ocr(p, vocab):
    """Typical scan errors: split drop-caps ('J esus'), 'God s', common misreads."""
    p = re.sub(r"\b([A-Z]) ([a-z]{2,})\b", lambda m: m.group(1) + m.group(2) if vocab[(m.group(1) + m.group(2)).lower()] >= 3 and vocab[m.group(2)] < 3 else m.group(0), p)
    p = re.sub(r"\b([A-Za-z]{2,}) ?[’'] ?s\b", r"\1’s", p)
    p = re.sub(r"\b([A-Z][a-z]{2,}) s\b", r"\1’s", p)
    for a, b in SIMPLE_FIXES: p = re.sub(a, b, p)
    return p

def drop_garble(p, vocab):
    """Remove sentences that are mostly scan noise (decorations, torn lines)."""
    out = []
    for sent in re.split(r"(?<=[.!?”\"])\s+", p):
        ws = re.findall(r"[A-Za-z’']+", sent)
        sym = len(re.findall(r"[^A-Za-z\s.,;:!?'’‘“”\"()—\-0-9]", sent))
        unk = sum(1 for w in ws if vocab[w.lower()] < 3)
        single = sum(1 for w in ws if len(w) == 1 and w not in "aAIO")
        if re.match(r"^CHAPTER\b", sent) or sym > 3 or (len(ws) >= 4 and unk / len(ws) > 0.4 and (sym >= 1 or single >= 2)):
            DROPPED.append(sent); continue
        out.append(sent)
    return " ".join(out)

DROPPED = []

def trim_tail(key, paras):
    """Last chapter of each scanned volume is followed by publisher ads / notes: cut at known end points."""
    def upto(pred, partial=None):
        for k, p in enumerate(paras):
            if pred(p): return k
        raise SystemExit("trim marker not found for " + key)
    if key == "sop1":
        k = upto(lambda p: "never been disturbed since it was secreted" in p); return paras[:k + 1]
    if key == "sop2": return paras[:upto(lambda p: p.startswith("Of Books, Pamphlets"))]
    if key == "sop3":
        k = upto(lambda p: "Pacific Press" in p and "Review and Herald" in p)
        paras = paras[:k + 1]; paras[k] = re.sub(r"\s+\S*dktklo.*$", "", paras[k]); return paras
    if key == "sop4": return paras[:upto(lambda p: p.startswith("Note 1"))]
    if key == "ew93": return paras[:upto(lambda p: p.startswith("PATRIARCHS AND PROPHETS"))]
    return paras

FORCED = {'sop4': {34: 'or death. Christ has made the atonement'}}
FIX = {'Con version of Saul': 'Conversion of Saul', 'Thb Ministry of Peter': 'The Ministry of Peter', 'TheFallof Man': 'The Fall of Man', 'Wm. Miller': 'William Miller'}
SOP4_TITLES = ["Destruction of Jerusalem","Persecution in the First Centuries","The Roman Church","The Waldenses","Early Reformers","Luther's Separation from Rome","Luther Before the Diet","Progress of the Reformation","Protest of the Princes","Later Reformers","The Two Witnesses","God Honors the Humble","William Miller","The First Angel's Message","The Second Angel's Message","The Tarrying Time","The Midnight Cry","The Sanctuary","An Open and a Shut Door","The Third Angel's Message","The Third Message Rejected","Modern Revivals","The Investigative Judgment","Origin of Evil","Enmity Between Man and Satan","Agency of Evil Spirits","The Snares of Satan","The First Great Deception","Spiritualism","Character and Aims of the Papacy","The Coming Conflict","The Scriptures a Safeguard","The Loud Cry","The Time of Trouble","God's People Delivered","Desolation of the Earth","The Controversy Ended"]

if __name__ == "__main__":
    which = sys.argv[1:] or ["ew", "sop1", "sop2", "sop3", "sop4"]
    cfg = {
      "ew":   ("ew93", "early_writings", "Early Writings", 1882, "plain", 5218, 5340),
      "sop1": ("sop1", "spirit_of_prophecy_1", "The Spirit of Prophecy, Volume 1", 1870, "dots", 95, 290),
      "sop2": ("sop2", "spirit_of_prophecy_2", "The Spirit of Prophecy, Volume 2", 1877, "dots", 125, None),
      "sop3": ("sop3", "spirit_of_prophecy_3", "The Spirit of Prophecy, Volume 3", 1878, "dots", 160, None, 0, (), None, "sop3"),
      "sop4": ("sop4", "spirit_of_prophecy_4", "The Spirit of Prophecy, Volume 4", 1884, "caps", 230, 940, 0, (), SOP4_TITLES),
    }
    for w in which: process(*cfg[w])
    open(os.path.join(ROOT, "dropped_sentences.txt"), "w").write("\n".join(DROPPED))
    print(len(DROPPED), "noisy sentences dropped (see dropped_sentences.txt)")
