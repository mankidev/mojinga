import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data" / "lex"
OUT_JAVA = ROOT / "app/src/main/java/com/mojinga/search/LexData.java"
OUT_SITES = ROOT / "app/src/main/assets/adult_sites.bin"
KINDS = {"exact": "EXACT", "sub": "SUB", "word": "WORD", "head": "HEAD", "alnum": "ALNUM", "lword": "LWORD",
         "lhead": "LHEAD", "ahead": "AHEAD", "parts": "EXACT"}
MASK = (1 << 64) - 1


def fnv(s):
    h = 0xcbf29ce484222325
    for u in struct.unpack("<%dH" % len(s), s.encode("utf-16-le")) if s else ():
        h ^= u
        h = (h * 0x100000001b3) & MASK
    return h


def signed(h):
    return h - (1 << 64) if h >= 1 << 63 else h


def sections(text):
    out = []
    for line in text.splitlines():
        line = line.strip()
        if not line:
            continue
        m = re.fullmatch(r"\[(\w+) (\w+)\]", line)
        if m:
            out.append((m.group(1), m.group(2), []))
        else:
            out[-1][2].append(line)
    return out


def words(kind, items):
    if kind != "parts":
        return items
    out = []
    for w in items:
        for i in range(len(w)):
            for j in range(i + 4, len(w) + 1):
                out.append(w[i:j])
    return out


def java(secs):
    lines = ["package com.mojinga.search;", "", "final class LexData {"]
    for name, kind, items in secs:
        ws = sorted(set(words(kind, items)))
        hs = sorted({signed(fnv(w)) for w in ws})
        vals = ", ".join("0x%016xL" % (h & MASK) for h in hs)
        lines.append("    static final Lex.Bag %s = new Lex.Bag(Lex.%s, %d, new long[] {%s});"
                     % (name, KINDS[kind], max(len(w) for w in ws), vals))
    lines += ["", "    private LexData() {", "    }", "}", ""]
    return "\n".join(lines)


def sites():
    hosts = {l.strip().lower() for l in (SRC / "adult_sites.txt").read_text().splitlines() if l.strip()}
    hs = sorted(signed(fnv(h)) for h in hosts)
    return b"".join(struct.pack(">q", h) for h in hs), len(hs)


def main():
    secs = sections((SRC / "lists.txt").read_text(encoding="utf-8"))
    OUT_JAVA.write_text(java(secs))
    data, n = sites()
    OUT_SITES.write_bytes(data)
    print("%d bags, %d sites" % (len(secs), n), file=sys.stderr)


if __name__ == "__main__":
    main()
