"""Shared helpers: clean text -> paragraphs, write chapter files."""
import re, os, json
ROOT = os.environ.get("EGW_DIR") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "data")   # holds src/ (downloaded texts), work/ (chapters), out/ (audio)

def clean_para(s):
    s = s.replace("\u00ad", "").replace("\u00a0", " ")
    s = re.sub(r"</?[a-z][^>]*>", "", s)            # stray html
    s = s.replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")
    s = re.sub(r"\[Illustration[^\]]*\]", "", s)
    s = re.sub(r"(?<=\S)\(\d{1,3}\)", "", s)        # footnote markers glued to text: ”(1)
    s = re.sub(r"(?<=\S)\[\d{1,4}\]", "", s)
    s = re.sub(r"(?<![A-Za-z0-9])_([^_]+)_(?![A-Za-z0-9])", r"\1", s)   # _italics_
    s = s.replace("_", "")
    s = re.sub(r"(\. ){2,}\.?", " … ", s)
    s = re.sub(r"\s*\.\.\.+\s*", " … ", s)
    s = re.sub(r"\s{2,}", " ", s).strip()
    return s

def paragraphs_from_blank_separated(lines):
    paras, buf = [], []
    for l in lines + [""]:
        if l.strip():
            buf.append(l.strip())
        else:
            if buf:
                paras.append(clean_para(" ".join(buf))); buf = []
    return [p for p in paras if p and re.search(r"[A-Za-z]", p)]

def write_work(wid, title, chapters, meta):
    """chapters: list of dict(number, title, paras). Writes work dir with NN.txt and chapters.json."""
    d = f"{ROOT}/work/{wid}"; os.makedirs(d, exist_ok=True)
    for f in os.listdir(d):
        if f.endswith(".txt"): os.remove(os.path.join(d, f))
    info = []
    for i, c in enumerate(chapters):
        open(f"{d}/{i:03d}.txt", "w", encoding="utf8").write("\n".join(c["paras"]))
        info.append({"i": i, "number": c["number"], "title": c["title"],
                     "words": sum(len(p.split()) for p in c["paras"])})
    json.dump({"id": wid, "title": title, **meta, "chapters": info}, open(f"{d}/chapters.json", "w"), indent=1, ensure_ascii=False)
    print(f"{wid}: {len(chapters)} chapters, {sum(c['words'] for c in info)} words")
