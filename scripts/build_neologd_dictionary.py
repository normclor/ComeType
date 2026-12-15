#!/usr/bin/env python3
"""
Builds dist/ComeType-NEologd-MeCab.tsv.gz from neologd/mecab-ipadic-neologd
(Apache License 2.0) seed data, using the same TSV.GZ format and delta
filtering as ComeType-SudachiDict-Full.tsv.gz.
"""

import csv
import gzip
import lzma
import os
import struct
import tempfile
import urllib.request
import zlib
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_LEX_BIN = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets", "mozc_lex.bin.z")
ASSETS_JP = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets", "mozc_jp_dict.tsv")
DIST_NEOLOGD = os.path.join(ROOT, "dist", "ComeType-NEologd-MeCab.tsv.gz")

NEOLOGD_SEED_URL = (
    "https://raw.githubusercontent.com/neologd/mecab-ipadic-neologd/"
    "master/seed/mecab-user-dict-seed.20200910.csv.xz"
)
NEOLOGD_SEED_NAME = "mecab-user-dict-seed.20200910.csv.xz"

MAX_ENTRIES = 200000
MAX_PER_READING = 6


def kata_to_hira(text: str) -> str:
    out = []
    for ch in text:
        code = ord(ch)
        if 0x30A1 <= code <= 0x30F6:
            out.append(chr(code - 0x60))
        else:
            out.append(ch)
    return "".join(out)


def sanitize(s: str) -> str:
    return s.replace("\t", " ").replace("\r", "").replace("\n", "").strip()


def download_cached() -> str:
    cache_dir = os.path.join(tempfile.gettempdir(), "neologd_seed_cache")
    os.makedirs(cache_dir, exist_ok=True)
    dest = os.path.join(cache_dir, NEOLOGD_SEED_NAME)
    if os.path.exists(dest) and os.path.getsize(dest) > 1_000_000:
        print(f"Using cached {dest} ({os.path.getsize(dest):,} bytes)", flush=True)
        return dest
    print(f"Downloading {NEOLOGD_SEED_URL} ...", flush=True)
    req = urllib.request.Request(NEOLOGD_SEED_URL, headers={"User-Agent": "ComeType-DictBuilder/1.0"})
    with urllib.request.urlopen(req, timeout=180) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(262144)
            if not chunk:
                break
            out.write(chunk)
    print(f"Downloaded {NEOLOGD_SEED_NAME} ({os.path.getsize(dest):,} bytes)", flush=True)
    return dest


def load_existing_keys() -> set[tuple[str, str]]:
    keys: set[tuple[str, str]] = set()
    if os.path.exists(ASSETS_LEX_BIN):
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
    if not os.path.exists(ASSETS_JP):
        return keys
    with open(ASSETS_JP, "r", encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\r\n")
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) >= 2:
                keys.add((parts[0], parts[1]))
    return keys


def main() -> None:
    core_keys = load_existing_keys()
    print(f"Loaded {len(core_keys):,} existing Core keys", flush=True)

    xz_path = download_cached()
    best_by_key: dict[tuple[str, str], int] = {}

    with lzma.open(xz_path, mode="rt", encoding="utf-8", errors="replace", newline="") as f:
        reader = csv.reader(f)
        for row in reader:
            if len(row) < 12:
                continue
            surface = sanitize(row[0])
            if not surface or len(surface) > 48:
                continue
            try:
                cost = int(row[3])
            except ValueError:
                continue
            norm_cost = max(50, min(cost + 1000, 12000))
            reading = sanitize(kata_to_hira(row[11]))
            if not reading or len(reading) > 48:
                continue
            key = (reading, surface)
            if key in core_keys:
                continue
            if key not in best_by_key or norm_cost < best_by_key[key]:
                best_by_key[key] = norm_cost

    ranked = [(c, r, w) for (r, w), c in best_by_key.items()]
    ranked.sort(key=lambda x: (x[0], len(x[1]), x[1]))

    per_r: dict[str, int] = defaultdict(int)
    selected: list[tuple[str, str, int]] = []
    for c, r, w in ranked:
        if per_r[r] >= MAX_PER_READING:
            continue
        per_r[r] += 1
        selected.append((r, w, c))
        if len(selected) >= MAX_ENTRIES:
            break

    selected.sort(key=lambda x: (x[0].encode("utf-8"), x[2], x[1].encode("utf-8")))
    os.makedirs(os.path.dirname(DIST_NEOLOGD), exist_ok=True)
    with gzip.open(DIST_NEOLOGD, "wt", encoding="utf-8", newline="\n") as f:
        for r, w, c in selected:
            f.write(f"{r}\t{w}\t{c}\n")

    print(
        f"Wrote {len(selected):,} NEologd/MeCab entries to {DIST_NEOLOGD} "
        f"({os.path.getsize(DIST_NEOLOGD):,} bytes)",
        flush=True,
    )


if __name__ == "__main__":
    main()
