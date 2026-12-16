#!/usr/bin/env python3
"""
Builds official SKK extra dictionary packs from skk-dev/dict (GPL/public):
  - dist/ComeType-SKK-ProperNoun.tsv.gz (jinmei + geo + station + propernoun)
  - dist/ComeType-SKK-L.tsv.gz          (SKK-JISYO.L okuri-nasi entries)
Outputs gzip-compressed reading<TAB>word<TAB>cost TSV files deduplicated against mozc_lex.bin.z.
"""

from __future__ import annotations

import gzip
import os
import re
import struct
import tempfile
import urllib.request
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_LEX_BIN = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets", "mozc_lex.bin.z")
CACHE_DIR = os.path.join(tempfile.gettempdir(), "skk_dict_cache")
SKK_BASE = "https://raw.githubusercontent.com/skk-dev/dict/master"

PROPER_FILES = [
    ("SKK-JISYO.jinmei", 1300),
    ("SKK-JISYO.geo", 1350),
    ("SKK-JISYO.station", 1250),
    ("SKK-JISYO.propernoun", 1350),
]

DIST_PROPER = os.path.join(ROOT, "dist", "ComeType-SKK-ProperNoun.tsv.gz")
DIST_L = os.path.join(ROOT, "dist", "ComeType-SKK-L.tsv.gz")

VALID_READING_RE = re.compile(r"^[\u3041-\u3096ーa-zA-Z0-9\-]+$")


def sanitize(s: str) -> str:
    return s.replace("\t", " ").replace("\r", "").replace("\n", "").strip()


def decode_skk_candidate(raw: str) -> str:
    t = raw.strip()
    if t.startswith("(concat ") and t.endswith(")"):
        parts = re.findall(r'"((?:\\.|[^"\\])*)"', t)
        joined = "".join(parts)
        joined = joined.replace(r"\057", "/").replace(r"\073", ";").replace(r'\"', '"').replace(r"\\", "\\")
        return sanitize(joined)
    semi = t.find(";")
    if semi >= 0:
        t = t[:semi]
    return sanitize(t)


def download_cached(name: str) -> str:
    os.makedirs(CACHE_DIR, exist_ok=True)
    dest = os.path.join(CACHE_DIR, name)
    if os.path.exists(dest) and os.path.getsize(dest) > 10_000:
        return dest
    url = f"{SKK_BASE}/{name}"
    print(f"Downloading {url} ...", flush=True)
    req = urllib.request.Request(url, headers={"User-Agent": "ComeType-SKKBuilder/1.0"})
    with urllib.request.urlopen(req, timeout=180) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(262144)
            if not chunk:
                break
            out.write(chunk)
    return dest


def load_existing_keys() -> set[tuple[str, str]]:
    keys: set[tuple[str, str]] = set()
    if not os.path.exists(ASSETS_LEX_BIN):
        return keys
    raw = zlib.decompress(open(ASSETS_LEX_BIN, "rb").read())
    assert raw[:4] == b"MLEX"
    num_groups, _ = struct.unpack_from("<II", raw, 4)
    pos = 12
    for _ in range(num_groups):
        rlen, cnt = raw[pos], raw[pos + 1]
        pos += 2
        reading = raw[pos : pos + rlen].decode("utf-8")
        pos += rlen
        for _ in range(cnt):
            _, _, _, slen = struct.unpack_from("<HHhB", raw, pos)
            pos += 7
            surf = raw[pos : pos + slen].decode("utf-8")
            pos += slen
            keys.add((reading, surf))
    return keys


def parse_skk_file(path: str, base_cost: int, existing_keys: set[tuple[str, str]], seen: set[tuple[str, str]], out: list[tuple[str, str, int]], limit: int) -> None:
    in_okuri_ari = False
    with open(path, "rb") as f:
        text = f.read().decode("euc_jp", errors="ignore")
    for raw_line in text.splitlines():
        if len(out) >= limit:
            break
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith(";; okuri-ari entries."):
            in_okuri_ari = True
            continue
        if line.startswith(";; okuri-nasi entries."):
            in_okuri_ari = False
            continue
        if line.startswith(";"):
            continue
        if in_okuri_ari:
            continue
        sp = line.find(" ")
        if sp <= 0:
            continue
        reading = sanitize(line[:sp])
        rest = line[sp + 1 :].strip()
        if not reading or not rest.startswith("/") or len(reading) > 64:
            continue
        if not VALID_READING_RE.match(reading):
            continue
        if len(reading) >= 2 and "a" <= reading[-1] <= "z" and ord(reading[-2]) > 0x7F:
            continue
        for idx, raw_cand in enumerate(rest.split("/")):
            if len(out) >= limit:
                break
            if not raw_cand:
                continue
            cand = decode_skk_candidate(raw_cand)
            if not cand or len(cand) > 80:
                continue
            key = (reading, cand)
            if key in existing_keys or key in seen:
                continue
            seen.add(key)
            out.append((reading, cand, min(12000, base_cost + idx * 40)))


def write_tsv_gz(path: str, entries: list[tuple[str, str, int]]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with gzip.open(path, "wt", encoding="utf-8", newline="\n") as gz:
        for r, w, c in entries:
            gz.write(f"{r}\t{w}\t{c}\n")
    print(f"Wrote {len(entries):,} entries to {path} ({os.path.getsize(path):,} bytes)", flush=True)


def main() -> None:
    existing_keys = load_existing_keys()
    print(f"Loaded {len(existing_keys):,} existing Core keys", flush=True)

    # 1. SKK ProperNoun pack (jinmei + geo + station + propernoun)
    proper_seen: set[tuple[str, str]] = set()
    proper_out: list[tuple[str, str, int]] = []
    for fname, cost in PROPER_FILES:
        p = download_cached(fname)
        parse_skk_file(p, cost, existing_keys, proper_seen, proper_out, limit=250_000)
    write_tsv_gz(DIST_PROPER, proper_out)

    # 2. SKK-JISYO.L pack
    l_seen: set[tuple[str, str]] = set()
    l_out: list[tuple[str, str, int]] = []
    l_path = download_cached("SKK-JISYO.L")
    parse_skk_file(l_path, 1450, existing_keys, l_seen, l_out, limit=250_000)
    write_tsv_gz(DIST_L, l_out)


if __name__ == "__main__":
    main()
