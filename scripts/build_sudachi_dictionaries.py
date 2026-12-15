#!/usr/bin/env python3
"""
Integrates WorksApplications/SudachiDict (Apache License 2.0) into C₀meType:
  - Default mode:
      1) Merges SudachiDict Core (small_lex + core_lex) with existing
         ime-normal/app/src/main/assets/mozc_jp_dict.tsv -> top 75,000 entries
      2) Extracts top 200,000 additional entries from notcore_lex into
         dist/ComeType-SudachiDict-Full.tsv.gz
  - --full-only mode (used in GitHub Actions Release workflow):
      Generates dist/ComeType-SudachiDict-Full.tsv.gz (from core_lex + notcore_lex
      delta against assets/mozc_jp_dict.tsv) without modifying assets/mozc_jp_dict.tsv.
"""

import argparse
import csv
import gzip
import io
import os
import struct
import tempfile
import urllib.request
import zipfile
import zlib
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_LEX_BIN = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets", "mozc_lex.bin.z")
ASSETS_JP = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets", "mozc_jp_dict.tsv")
DIST_FULL = os.path.join(ROOT, "dist", "ComeType-SudachiDict-Full.tsv.gz")

SUDACHI_VERSION = "20261015"
BASE_URL = f"http://sudachi.s3-website-ap-northeast-1.amazonaws.com/sudachidict-raw/{SUDACHI_VERSION}"

MAX_CORE_ENTRIES = 75000
MAX_CORE_PER_READING = 8
MAX_FULL_EXTRA_ENTRIES = 200000
MAX_FULL_PER_READING = 6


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


def download_cached(filename: str) -> str:
    cache_dir = os.path.join(tempfile.gettempdir(), f"sudachi_{SUDACHI_VERSION}")
    os.makedirs(cache_dir, exist_ok=True)
    dest = os.path.join(cache_dir, filename)
    if os.path.exists(dest) and os.path.getsize(dest) > 100_000:
        print(f"Using cached {dest} ({os.path.getsize(dest):,} bytes)", flush=True)
        return dest
    url = f"{BASE_URL}/{filename}"
    print(f"Downloading {url} ...", flush=True)
    req = urllib.request.Request(url, headers={"User-Agent": "ComeType-DictBuilder/1.0"})
    with urllib.request.urlopen(req, timeout=120) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(262144)
            if not chunk:
                break
            out.write(chunk)
    print(f"Downloaded {filename} ({os.path.getsize(dest):,} bytes)", flush=True)
    return dest


def iter_sudachi_zip(zip_path: str):
    with zipfile.ZipFile(zip_path, "r") as zf:
        for name in zf.namelist():
            if not name.lower().endswith(".csv"):
                continue
            print(f"Parsing {name} ...", flush=True)
            with zf.open(name, "r") as raw:
                text_stream = io.TextIOWrapper(raw, encoding="utf-8", errors="replace", newline="")
                reader = csv.reader(text_stream)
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
                    # Normalize negative/extreme Sudachi costs to positive ranking cost
                    norm_cost = max(50, min(cost + 1000, 12000))
                    reading = sanitize(kata_to_hira(row[11]))
                    if not reading or len(reading) > 48:
                        continue
                    yield reading, surface, norm_cost


def load_existing_jp(path: str) -> dict[tuple[str, str], int]:
    entries: dict[tuple[str, str], int] = {}
    if os.path.exists(ASSETS_LEX_BIN) and not os.path.exists(path):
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
                _, _, cost, slen = struct.unpack_from("<HHhB", raw, pos)
                pos += 7
                surf = raw[pos : pos + slen].decode("utf-8")
                pos += slen
                key = (reading, surf)
                if key not in entries or cost < entries[key]:
                    entries[key] = cost
        return entries
    if not os.path.exists(path):
        return entries
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\r\n")
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 2:
                continue
            r, w = parts[0], parts[1]
            c = int(parts[2]) if len(parts) >= 3 and parts[2].lstrip("-").isdigit() else 3000
            key = (r, w)
            if key not in entries or c < entries[key]:
                entries[key] = c
    return entries


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--full-only", action="store_true", help="Only build dist/ComeType-SudachiDict-Full.tsv.gz")
    args = parser.parse_args()

    core_map = load_existing_jp(ASSETS_JP)
    print(f"Loaded {len(core_map):,} existing Core entries from {ASSETS_JP}", flush=True)

    if not args.full_only:
        for zname in ("small_lex.zip", "core_lex.zip"):
            zpath = download_cached(zname)
            for r, w, c in iter_sudachi_zip(zpath):
                key = (r, w)
                # Slightly prefer existing Mozc curated/OSS costs while blending Sudachi Core
                sc = c + 400
                if key not in core_map or sc < core_map[key]:
                    core_map[key] = sc

        ranked_core = [(c, r, w) for (r, w), c in core_map.items()]
        ranked_core.sort(key=lambda x: (x[0], len(x[1]), x[1]))

        per_r: dict[str, int] = defaultdict(int)
        selected_core: list[tuple[str, str, int]] = []
        selected_keys: set[tuple[str, str]] = set()
        for c, r, w in ranked_core:
            if per_r[r] >= MAX_CORE_PER_READING:
                continue
            per_r[r] += 1
            selected_core.append((r, w, c))
            selected_keys.add((r, w))
            if len(selected_core) >= MAX_CORE_ENTRIES:
                break

        selected_core.sort(key=lambda x: (x[0].encode("utf-8"), x[2], x[1].encode("utf-8")))
        os.makedirs(os.path.dirname(ASSETS_JP), exist_ok=True)
        with open(ASSETS_JP, "w", encoding="utf-8", newline="\n") as f:
            for r, w, c in selected_core:
                f.write(f"{r}\t{w}\t{c}\n")
        print(f"Wrote {len(selected_core):,} SudachiDict Core + Mozc entries to {ASSETS_JP} ({os.path.getsize(ASSETS_JP):,} bytes)", flush=True)
    else:
        selected_keys = set(core_map.keys())

    # Build SudachiDict Full delta from notcore_lex.zip
    notcore_zip = download_cached("notcore_lex.zip")
    extra_map: dict[tuple[str, str], int] = {}
    for r, w, c in iter_sudachi_zip(notcore_zip):
        key = (r, w)
        if key in selected_keys:
            continue
        if key not in extra_map or c < extra_map[key]:
            extra_map[key] = c

    ranked_extra = [(c, r, w) for (r, w), c in extra_map.items()]
    ranked_extra.sort(key=lambda x: (x[0], len(x[1]), x[1]))

    per_r_extra: dict[str, int] = defaultdict(int)
    selected_extra: list[tuple[str, str, int]] = []
    for c, r, w in ranked_extra:
        if per_r_extra[r] >= MAX_FULL_PER_READING:
            continue
        per_r_extra[r] += 1
        selected_extra.append((r, w, c))
        if len(selected_extra) >= MAX_FULL_EXTRA_ENTRIES:
            break

    selected_extra.sort(key=lambda x: (x[0].encode("utf-8"), x[2], x[1].encode("utf-8")))
    os.makedirs(os.path.dirname(DIST_FULL), exist_ok=True)
    with gzip.open(DIST_FULL, "wt", encoding="utf-8", newline="\n", compresslevel=9) as gz:
        for r, w, c in selected_extra:
            gz.write(f"{r}\t{w}\t{c}\n")

    print(f"Wrote {len(selected_extra):,} SudachiDict Full extra entries to {DIST_FULL} ({os.path.getsize(DIST_FULL):,} bytes)", flush=True)


if __name__ == "__main__":
    main()
