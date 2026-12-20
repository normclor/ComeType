#!/usr/bin/env python3
"""
Builds Google Mozc OSS binary engine assets for C₀meType (ime-normal):
  - ime-normal/app/src/main/assets/mozc_conn.bin.z  (2672x2672 grammatical connection matrix)
  - ime-normal/app/src/main/assets/mozc_lex.bin.z   (sorted Mozc OSS + curated Japanese lexicon)
  - ime-normal/app/src/main/assets/mozc_aux.bin.z   (POS metadata, suffixes, reading corrections, single kanji, zero-query, collocations)

All upstream data is sourced from google/mozc (BSD 3-Clause).
"""

from __future__ import annotations

import collections
import os
import re
import struct
import tempfile
import urllib.request
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_DIR = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets")
CACHE_DIR = os.path.join(tempfile.gettempdir(), "mozc_oss_cache")
MOZC_BASE = "https://raw.githubusercontent.com/google/mozc/master/src/data"
EN_FREQ_URL = "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_50k.txt"

REQUIRED_FILES = [
    "dictionary_oss/id.def",
    "dictionary_oss/connection_single_column.txt",
    "dictionary_oss/reading_correction.tsv",
    "single_kanji/single_kanji.tsv",
    "zero_query/zero_query.def",
    "dictionary_manual/words.tsv",
] + [f"dictionary_oss/dictionary{i:02d}.txt" for i in range(10)]


def ensure_mozc_cache() -> None:
    os.makedirs(CACHE_DIR, exist_ok=True)
    for rel in REQUIRED_FILES:
        dest = os.path.join(CACHE_DIR, rel.replace("/", "_"))
        if os.path.exists(dest) and os.path.getsize(dest) > 0:
            continue
        url = f"{MOZC_BASE}/{rel}"
        print(f"Downloading {url} ...", flush=True)
        req = urllib.request.Request(url, headers={"User-Agent": "ComeType-MozcBuilder/1.0"})
        with urllib.request.urlopen(req, timeout=180) as r, open(dest, "wb") as f:
            while True:
                chunk = r.read(262144)
                if not chunk:
                    break
                f.write(chunk)
    en_dest = os.path.join(CACHE_DIR, "en_50k.txt")
    if not (os.path.exists(en_dest) and os.path.getsize(en_dest) > 0):
        print(f"Downloading {EN_FREQ_URL} ...", flush=True)
        req = urllib.request.Request(EN_FREQ_URL, headers={"User-Agent": "ComeType-MozcBuilder/1.0"})
        with urllib.request.urlopen(req, timeout=180) as r, open(en_dest, "wb") as f:
            while True:
                chunk = r.read(262144)
                if not chunk:
                    break
                f.write(chunk)


def encode_conn_q(v: int) -> int:
    if v < 0:
        v = 0
    if v < 7680:
        return min(239, (v + 16) // 32)
    return min(255, 240 + (v - 7680 + 256) // 512)


def build_conn_bin() -> tuple[bytes, int]:
    conn_path = os.path.join(CACHE_DIR, "dictionary_oss_connection_single_column.txt")
    with open(conn_path, "r", encoding="utf-8") as f:
        n = int(f.readline().strip())
        vals = [int(line.strip()) for line in f if line.strip()]
    assert len(vals) == n * n, f"Expected {n*n} connection entries, got {len(vals)}"

    rows = [tuple(vals[i * n : (i + 1) * n]) for i in range(n)]
    urows: dict[tuple[int, ...], int] = {}
    row_map: list[int] = []
    for r in rows:
        idx = urows.get(r)
        if idx is None:
            idx = len(urows)
            urows[r] = idx
        row_map.append(idx)
    ur_list = [None] * len(urows)
    for r, idx in urows.items():
        ur_list[idx] = r

    cols = [tuple(ur_list[ri][c] for ri in range(len(ur_list))) for c in range(n)]
    ucols: dict[tuple[int, ...], int] = {}
    col_map: list[int] = []
    for c in cols:
        idx = ucols.get(c)
        if idx is None:
            idx = len(ucols)
            ucols[c] = idx
        col_map.append(idx)
    uc_list = [None] * len(ucols)
    for c, idx in ucols.items():
        uc_list[idx] = c

    R, C = len(ur_list), len(uc_list)
    buf = bytearray()
    buf += b"MCON"
    buf += struct.pack("<HHH", n, R, C)
    buf += struct.pack(f"<{n}H", *row_map)
    buf += struct.pack(f"<{n}H", *col_map)
    # Exact BOS row (rid=0 -> lid) and EOS col (rid -> lid=0)
    bos_row = [vals[0 * n + lid] for lid in range(n)]
    eos_col = [vals[rid * n + 0] for rid in range(n)]
    buf += struct.pack(f"<{n}h", *bos_row)
    buf += struct.pack(f"<{n}h", *eos_col)

    table = bytearray(R * C)
    pos = 0
    for ri in range(R):
        for ci in range(C):
            table[pos] = encode_conn_q(uc_list[ci][ri])
            pos += 1
    buf += table

    z = zlib.compress(bytes(buf), 9)
    out_path = os.path.join(ASSETS_DIR, "mozc_conn.bin.z")
    with open(out_path, "wb") as f:
        f.write(z)
    print(f"Wrote {out_path}: {len(z):,} bytes (raw {len(buf):,}, {R}x{C})", flush=True)
    return z, n


def parse_id_def() -> tuple[set[int], set[int], int, int, int]:
    id_path = os.path.join(CACHE_DIR, "dictionary_oss_id.def")
    proper_ids: set[int] = set()
    sahen_ids: set[int] = set()
    noun_lid = 1851
    proper_lid = 1920
    symbol_lid = 1851
    with open(id_path, "r", encoding="utf-8") as f:
        for line in f:
            parts = line.strip().split(" ", 1)
            if len(parts) < 2:
                continue
            pid, desc = int(parts[0]), parts[1]
            if desc.startswith("名詞,固有名詞"):
                proper_ids.add(pid)
            if desc.startswith("名詞,サ変接続"):
                sahen_ids.add(pid)
            if desc.startswith("名詞,一般,*,*,*,*,*"):
                noun_lid = pid
            elif desc.startswith("名詞,固有名詞,一般,*,*,*,*"):
                proper_lid = pid
            elif desc.startswith("記号,一般,*,*,*,*,*"):
                symbol_lid = pid
    return proper_ids, sahen_ids, noun_lid, proper_lid, symbol_lid


def build_lex_bin(proper_ids: set[int], noun_lid: int, proper_lid: int) -> tuple[bytes, int, int]:
    lex: dict[str, list[tuple[int, int, int, str]]] = collections.defaultdict(list)

    for i in range(10):
        dp = os.path.join(CACHE_DIR, f"dictionary_oss_dictionary{i:02d}.txt")
        with open(dp, "r", encoding="utf-8") as f:
            for line in f:
                parts = line.rstrip("\r\n").split("\t")
                if len(parts) < 5:
                    continue
                r, lid, rid, cost, surf = parts[0], int(parts[1]), int(parts[2]), int(parts[3]), parts[4]
                if not r or not surf:
                    continue
                if len(r.encode("utf-8")) > 240 or len(surf.encode("utf-8")) > 240:
                    continue
                if lid in proper_ids:
                    if cost <= 5400:
                        lex[r].append((lid, rid, cost, surf))
                else:
                    if cost <= 7000:
                        lex[r].append((lid, rid, cost, surf))

    # Merge dictionary_manual/words.tsv
    man_path = os.path.join(CACHE_DIR, "dictionary_manual_words.tsv")
    if os.path.exists(man_path):
        with open(man_path, "r", encoding="utf-8") as f:
            for line in f:
                if line.startswith("#") or not line.strip():
                    continue
                parts = line.rstrip("\r\n").split("\t")
                if len(parts) < 3:
                    continue
                r, surf, pos = parts[0], parts[1], parts[2]
                if not r or not surf or len(r.encode("utf-8")) > 240 or len(surf.encode("utf-8")) > 240:
                    continue
                lid = proper_lid if pos in ("固有名詞", "人名", "姓", "名", "組織", "地名") else noun_lid
                lex[r].append((lid, lid, 3200, surf))

    # Curated everyday / idiomatic / modern / streaming entries (with accurate POS IDs)
    # POS IDs verified from id.def / dictionary00..09:
    #   1851=名詞,一般  1920=名詞,固有名詞  12=副詞  2149=副詞(のち)
    #   837=動詞,ラ五段 842=動詞,ラ五段連用 694=動詞,一段未然
    curated: list[tuple[str, int, int, int, str]] = [
        ("よろしくおねがいします", 1851, 1851, 220, "よろしくお願いします"),
        ("よろしくおねがいします", 1851, 1851, 3400, "宜しくお願いします"),
        ("よろしくおねがいいたします", 1851, 1851, 240, "よろしくお願いいたします"),
        ("おねがいします", 1851, 240, 240, "お願いします"),
        ("ありがとう", 1851, 1851, 260, "ありがとう"),
        ("ありがとうございます", 1851, 1851, 200, "ありがとうございます"),
        ("ありがとうございました", 1851, 1851, 220, "ありがとうございました"),
        ("おはようございます", 1851, 1851, 200, "おはようございます"),
        ("おつかれさま", 1851, 1851, 260, "お疲れ様"),
        ("おつかれさまです", 1851, 1851, 210, "お疲れ様です"),
        ("おつかれさまでした", 1851, 1851, 210, "お疲れ様でした"),
        ("ごめんなさい", 1851, 1851, 250, "ごめんなさい"),
        ("すみません", 1851, 1851, 250, "すみません"),
        ("いってきます", 1851, 1851, 2400, "行ってきます"),
        ("いってらっしゃい", 1851, 1851, 2400, "行ってらっしゃい"),
        ("ただいま", 1851, 1851, 2800, "ただいま"),
        ("おかえり", 1851, 1851, 2800, "おかえり"),
        ("いただきます", 1851, 1851, 2500, "いただきます"),
        ("ごちそうさま", 1851, 1851, 2500, "ごちそうさま"),
        ("ごちそうさまでした", 1851, 1851, 2400, "ごちそうさまでした"),
        ("ふる", 837, 837, 2600, "降る"),
        ("ふる", 837, 837, 2750, "振る"),
        ("しよう", 1851, 1851, 3100, "しよう"),
        ("のち", 2149, 2149, 2400, "のち"),
        ("はれのちくもり", 1851, 1851, 2600, "晴れのち曇り"),
        ("くもりのちはれ", 1851, 1851, 2600, "曇りのち晴れ"),
        ("はれのちあめ", 1851, 1851, 2600, "晴れのち雨"),
        ("じーぼーど", proper_lid, proper_lid, 2400, "Gboard"),
        ("すまほ", noun_lid, noun_lid, 2600, "スマホ"),
        ("あんどろいど", proper_lid, proper_lid, 2400, "Android"),
        ("ゆーちゅーぶ", proper_lid, proper_lid, 2200, "YouTube"),
        ("ついったー", proper_lid, proper_lid, 2400, "Twitter"),
        ("こめたいぷ", proper_lid, proper_lid, 2000, "C₀meType"),
        ("らいばー", noun_lid, noun_lid, 2600, "ライバー"),
        ("はいしん", noun_lid, noun_lid, 2600, "配信"),
        ("しょけん", noun_lid, noun_lid, 2600, "初見"),
        ("わこつ", noun_lid, noun_lid, 2600, "わこつ"),
        ("おつかれ", noun_lid, noun_lid, 2700, "お疲れ"),
        ("おし", noun_lid, noun_lid, 2700, "推し"),
        ("おす", 837, 837, 3000, "推す"),
        ("よそくへんかん", noun_lid, noun_lid, 2400, "予測変換"),
        ("へんかん", noun_lid, noun_lid, 2400, "変換"),
        ("にゅうりょく", noun_lid, noun_lid, 2400, "入力"),
        ("きーぼーど", noun_lid, noun_lid, 2400, "キーボード"),
        ("かおもじ", noun_lid, noun_lid, 2600, "顔文字"),
        ("ていけいぶん", noun_lid, noun_lid, 2600, "定型文"),
        ("すだっち", proper_lid, proper_lid, 2600, "SudachiDict"),
        ("もずく", proper_lid, proper_lid, 2600, "Mozc"),
        ("ねおろぐでぃー", proper_lid, proper_lid, 2800, "NEologd"),
        # Curated Japanese reading -> Unicode emoji entries (cost ~3800 so kanji stays #1)
        ("えがお", symbol_lid := 2620, symbol_lid, 3800, "😊"),
        ("えがお", symbol_lid, symbol_lid, 3900, "😄"),
        ("わらい", symbol_lid, symbol_lid, 3800, "😂"),
        ("わら", symbol_lid, symbol_lid, 3800, "🤣"),
        ("なき", symbol_lid, symbol_lid, 3800, "😭"),
        ("かなしい", symbol_lid, symbol_lid, 3850, "😢"),
        ("ぴえん", symbol_lid, symbol_lid, 3800, "🥺"),
        ("うるうる", symbol_lid, symbol_lid, 3800, "🥹"),
        ("おこる", symbol_lid, symbol_lid, 3850, "😡"),
        ("おどろき", symbol_lid, symbol_lid, 3850, "😲"),
        ("びっくり", symbol_lid, symbol_lid, 3800, "😱"),
        ("あせ", symbol_lid, symbol_lid, 3850, "😅"),
        ("はてな", symbol_lid, symbol_lid, 3850, "🤔"),
        ("ねむい", symbol_lid, symbol_lid, 3850, "😴"),
        ("ありがとう", symbol_lid, symbol_lid, 3800, "🙏"),
        ("おねがい", symbol_lid, symbol_lid, 3850, "🙏"),
        ("ぐっど", symbol_lid, symbol_lid, 3800, "👍"),
        ("いいね", symbol_lid, symbol_lid, 3800, "👍"),
        ("ばっど", symbol_lid, symbol_lid, 3850, "👎"),
        ("はくしゅ", symbol_lid, symbol_lid, 3800, "👏"),
        ("ぱちぱち", symbol_lid, symbol_lid, 3800, "👏"),
        ("ぴーす", symbol_lid, symbol_lid, 3850, "✌️"),
        ("おっけー", symbol_lid, symbol_lid, 3850, "👌"),
        ("ばいばい", symbol_lid, symbol_lid, 3850, "👋"),
        ("はーと", symbol_lid, symbol_lid, 3800, "❤️"),
        ("はーと", symbol_lid, symbol_lid, 3900, "💕"),
        ("あい", symbol_lid, symbol_lid, 3900, "❤️"),
        ("きらきら", symbol_lid, symbol_lid, 3800, "✨"),
        ("ほし", symbol_lid, symbol_lid, 3850, "⭐"),
        ("ほし", symbol_lid, symbol_lid, 3900, "🌟"),
        ("ひ", symbol_lid, symbol_lid, 3950, "🔥"),
        ("もえる", symbol_lid, symbol_lid, 3850, "🔥"),
        ("かみ", symbol_lid, symbol_lid, 3900, "🔥"),
        ("おいわい", symbol_lid, symbol_lid, 3850, "🎉"),
        ("おめでとう", symbol_lid, symbol_lid, 3800, "🎉"),
        ("ぷれぜんと", symbol_lid, symbol_lid, 3850, "🎁"),
        ("りぼん", symbol_lid, symbol_lid, 3800, "🎀"),
        ("おんぷ", symbol_lid, symbol_lid, 3800, "🎵"),
        ("おんがく", symbol_lid, symbol_lid, 3850, "🎶"),
        ("さくら", symbol_lid, symbol_lid, 3800, "🌸"),
        ("はな", symbol_lid, symbol_lid, 3850, "🌸"),
        ("くさ", symbol_lid, symbol_lid, 3900, "🌱"),
        ("にじ", symbol_lid, symbol_lid, 3850, "🌈"),
        ("たいよう", symbol_lid, symbol_lid, 3850, "☀️"),
        ("はれ", symbol_lid, symbol_lid, 3850, "☀️"),
        ("あめ", symbol_lid, symbol_lid, 3850, "🌧️"),
        ("ゆき", symbol_lid, symbol_lid, 3850, "❄️"),
        ("つき", symbol_lid, symbol_lid, 3850, "🌙"),
        ("かみなり", symbol_lid, symbol_lid, 3850, "⚡"),
        ("いぬ", symbol_lid, symbol_lid, 3850, "🐶"),
        ("ねこ", symbol_lid, symbol_lid, 3850, "🐱"),
        ("うさぎ", symbol_lid, symbol_lid, 3850, "🐰"),
        ("くま", symbol_lid, symbol_lid, 3850, "🐻"),
        ("ぱんだ", symbol_lid, symbol_lid, 3850, "🐼"),
        ("ごはん", symbol_lid, symbol_lid, 3850, "🍚"),
        ("おにぎり", symbol_lid, symbol_lid, 3850, "🍙"),
        ("らーめん", symbol_lid, symbol_lid, 3850, "🍜"),
        ("すし", symbol_lid, symbol_lid, 3850, "🍣"),
        ("ぴざ", symbol_lid, symbol_lid, 3850, "🍕"),
        ("けーき", symbol_lid, symbol_lid, 3850, "🎂"),
        ("こーひー", symbol_lid, symbol_lid, 3850, "☕"),
        ("びーる", symbol_lid, symbol_lid, 3850, "🍺"),
        ("かんぱい", symbol_lid, symbol_lid, 3850, "🍻"),
        ("すまほ", symbol_lid, symbol_lid, 3850, "📱"),
        ("ぱそこん", symbol_lid, symbol_lid, 3850, "💻"),
        ("げーむ", symbol_lid, symbol_lid, 3850, "🎮"),
        ("かめら", symbol_lid, symbol_lid, 3850, "📷"),
        ("まいく", symbol_lid, symbol_lid, 3850, "🎤"),
        ("おうかん", symbol_lid, symbol_lid, 3850, "👑"),
        ("ひこうき", symbol_lid, symbol_lid, 3850, "✈️"),
        ("くるま", symbol_lid, symbol_lid, 3850, "🚗"),
        ("でんしゃ", symbol_lid, symbol_lid, 3850, "🚃"),
        ("ちぇっく", symbol_lid, symbol_lid, 3850, "✅"),
        ("まる", symbol_lid, symbol_lid, 3900, "⭕"),
        ("ばつ", symbol_lid, symbol_lid, 3900, "❌"),
        ("ちゅうい", symbol_lid, symbol_lid, 3850, "⚠️"),
        ("ろけっと", symbol_lid, symbol_lid, 3850, "🚀"),
        ("でんきゅう", symbol_lid, symbol_lid, 3850, "💡"),
        ("ぴん", symbol_lid, symbol_lid, 3850, "📌"),
        ("かぎ", symbol_lid, symbol_lid, 3850, "🔑"),
        ("とけい", symbol_lid, symbol_lid, 3850, "⏰"),
        ("めも", symbol_lid, symbol_lid, 3850, "📝"),
        ("じゅうてん", symbol_lid, symbol_lid, 3900, "💯"),
        ("ひゃくてん", symbol_lid, symbol_lid, 3850, "💯"),
        ("おつかれ", symbol_lid, symbol_lid, 3850, "🙏"),
        ("おはよう", symbol_lid, symbol_lid, 3850, "☀️"),
        ("おやすみ", symbol_lid, symbol_lid, 3850, "🌙"),
        ("だいすき", symbol_lid, symbol_lid, 3850, "❤️"),
        ("かっこいい", symbol_lid, symbol_lid, 3850, "😎"),
        ("かわいい", symbol_lid, symbol_lid, 3850, "🥰"),
    ]
    for r, lid, rid, cost, surf in curated:
        lex[r].append((lid, rid, cost, surf))

    sorted_readings = sorted(lex.keys(), key=lambda x: x.encode("utf-8"))
    total_entries = 0
    groups_data = bytearray()
    num_groups = 0

    for r in sorted_readings:
        entries = sorted(lex[r], key=lambda x: x[2])
        seen: set[tuple[int, int, str]] = set()
        uniq: list[tuple[int, int, int, str]] = []
        for lid, rid, cost, surf in entries:
            k = (lid, rid, surf)
            if k in seen:
                continue
            seen.add(k)
            uniq.append((lid, rid, cost, surf))
            if len(uniq) >= 16:
                break
        if not uniq:
            continue
        rb = r.encode("utf-8")
        groups_data += struct.pack("<BB", len(rb), len(uniq))
        groups_data += rb
        for lid, rid, cost, surf in uniq:
            sb = surf.encode("utf-8")
            groups_data += struct.pack("<HHhB", lid, rid, max(-32768, min(32767, cost)), len(sb))
            groups_data += sb
        num_groups += 1
        total_entries += len(uniq)

    buf = bytearray()
    buf += b"MLEX"
    buf += struct.pack("<II", num_groups, total_entries)
    buf += groups_data

    z = zlib.compress(bytes(buf), 9)
    out_path = os.path.join(ASSETS_DIR, "mozc_lex.bin.z")
    with open(out_path, "wb") as f:
        f.write(z)
    print(f"Wrote {out_path}: {len(z):,} bytes (raw {len(buf):,}, {num_groups:,} readings, {total_entries:,} entries)", flush=True)
    return z, num_groups, total_entries


def build_aux_bin(sahen_ids: set[int], noun_lid: int, proper_lid: int, symbol_lid: int) -> bytes:
    buf = bytearray()
    buf += b"MAUX"
    buf += struct.pack("<HHH", noun_lid, proper_lid, symbol_lid)

    sorted_sahen = sorted(sahen_ids)
    buf += struct.pack("<H", len(sorted_sahen))
    if sorted_sahen:
        buf += struct.pack(f"<{len(sorted_sahen)}H", *sorted_sahen)

    # Productive verb/adjective suffixes (reading, lid, rid, cost, surface)
    suffixes = [
        ("ます", 240, 240, 2200, "ます"),
        ("ました", 240, 240, 2300, "ました"),
        ("ません", 240, 240, 2400, "ません"),
        ("たい", 152, 152, 2200, "たい"),
        ("ない", 2425, 2425, 2300, "ない"),
        ("ている", 837, 837, 2300, "ている"),
        ("ていた", 837, 837, 2400, "ていた"),
        ("てみる", 837, 837, 2500, "てみる"),
        ("てみる", 837, 837, 2600, "て見る"),
        ("てください", 1851, 1851, 2200, "てください"),
        ("てください", 1851, 1851, 2500, "て下さい"),
        ("ちゃう", 837, 837, 2600, "ちゃう"),
    ]
    buf += struct.pack("<H", len(suffixes))
    for r, lid, rid, cost, surf in suffixes:
        rb, sb = r.encode("utf-8"), surf.encode("utf-8")
        buf += struct.pack("<B", len(rb)) + rb + struct.pack("<HHhB", lid, rid, cost, len(sb)) + sb

    # Reading corrections (from Mozc reading_correction.tsv + common typos)
    rc_list: list[tuple[str, str, str]] = []
    rc_seen: set[tuple[str, str]] = set()
    rc_path = os.path.join(CACHE_DIR, "dictionary_oss_reading_correction.tsv")
    with open(rc_path, "r", encoding="utf-8") as f:
        for line in f:
            if line.startswith("#") or not line.strip():
                continue
            parts = line.rstrip("\r\n").split("\t")
            if len(parts) < 3:
                continue
            w, err_r, cor_r = parts[0].strip(), parts[1].strip(), parts[2].strip()
            if not w or not err_r or not cor_r:
                continue
            if len(err_r.encode("utf-8")) > 120 or len(cor_r.encode("utf-8")) > 120 or len(w.encode("utf-8")) > 120:
                continue
            if (err_r, w) not in rc_seen:
                rc_seen.add((err_r, w))
                rc_list.append((err_r, cor_r, w))
    extra_rc = [
        ("ふいんき", "ふんいき", "雰囲気"),
        ("しゅみれーしょん", "しみゅれーしょん", "シミュレーション"),
        ("たいく", "たいいく", "体育"),
        ("いちよう", "いちおう", "一応"),
        ("ぜんいん", "ぜんいん", "全員"),
        ("きょうじゅ", "きょうじゅ", "教授"),
    ]
    for err_r, cor_r, w in extra_rc:
        if (err_r, w) not in rc_seen:
            rc_seen.add((err_r, w))
            rc_list.append((err_r, cor_r, w))

    buf += struct.pack("<H", len(rc_list))
    for err_r, cor_r, w in rc_list:
        eb, cb, wb = err_r.encode("utf-8"), cor_r.encode("utf-8"), w.encode("utf-8")
        buf += struct.pack("<B", len(eb)) + eb + struct.pack("<B", len(cb)) + cb + struct.pack("<B", len(wb)) + wb

    # Single kanji (from Mozc single_kanji.tsv)
    sk_list: list[tuple[str, str]] = []
    sk_path = os.path.join(CACHE_DIR, "single_kanji_single_kanji.tsv")
    with open(sk_path, "r", encoding="utf-8") as f:
        for line in f:
            if line.startswith("#") or not line.strip():
                continue
            parts = line.rstrip("\r\n").split("\t")
            if len(parts) < 2:
                continue
            r, kanjis = parts[0].strip(), parts[1].strip()
            if not r or not kanjis or len(r.encode("utf-8")) > 60:
                continue
            # Keep top 20 kanji per reading for clean UX
            kanjis = kanjis[:20]
            sk_list.append((r, kanjis))

    buf += struct.pack("<H", len(sk_list))
    for r, kanjis in sk_list:
        rb, kb = r.encode("utf-8"), kanjis.encode("utf-8")
        buf += struct.pack("<B", len(rb)) + rb + struct.pack("<H", len(kb)) + kb

    # Zero-query next-word predictions (from Mozc zero_query.def + curated Japanese transitions)
    zq_map: dict[str, list[str]] = collections.defaultdict(list)
    zq_path = os.path.join(CACHE_DIR, "zero_query_zero_query.def")
    if os.path.exists(zq_path):
        with open(zq_path, "r", encoding="utf-8") as f:
            for line in f:
                if line.startswith("#") or not line.strip():
                    continue
                parts = line.rstrip("\r\n").split("\t")
                if len(parts) >= 2:
                    k = parts[0].strip()
                    vals = [v.strip() for v in parts[1].split(",") if v.strip()]
                    for v in vals:
                        if v not in zq_map[k] and len(zq_map[k]) < 12:
                            zq_map[k].append(v)

    curated_zq = {
        "今日": ["は", "の", "も", "から", "まで", "ですね"],
        "明日": ["は", "の", "も", "から", "まで"],
        "昨日": ["は", "の", "も"],
        "天気": ["は", "が", "予報", "ですね", "いい"],
        "天気予報": ["は", "によると", "を", "見る"],
        "私": ["は", "の", "も", "が"],
        "僕": ["は", "の", "も", "が"],
        "これ": ["は", "を", "が", "から", "で"],
        "それ": ["は", "を", "が", "で", "なら"],
        "あれ": ["は", "を", "が"],
        "ここ": ["は", "に", "で", "から", "まで"],
        "何": ["が", "を", "に", "で", "ですか"],
        "時間": ["が", "を", "に", "がある", "がない"],
        "ご飯": ["を", "が", "を食べる", "を食べたい"],
        "仕事": ["が", "を", "中", "お疲れ様です"],
        "学校": ["に", "へ", "から", "で"],
        "電車": ["が", "で", "に", "の"],
        "よろしく": ["お願いします", "お願いいたします"],
        "お願い": ["します", "いたします"],
        "ありがとう": ["ございます", "ございました"],
        "お疲れ": ["様です", "様でした", "様"],
        "おはよう": ["ございます"],
        "こんにちは": ["！", "〜"],
        "。": ["お疲れ様です", "ありがとうございます", "よろしくお願いします", "了解です", "はい"],
        "、": ["よろしくお願いします", "ありがとうございます"],
    }
    for k, vals in curated_zq.items():
        merged = list(vals)
        for existing in zq_map.get(k, []):
            if existing not in merged:
                merged.append(existing)
        zq_map[k] = merged[:12]

    zq_items = [(k, v) for k, v in zq_map.items() if k and v and len(k.encode("utf-8")) <= 64]
    buf += struct.pack("<H", len(zq_items))
    for k, vals in zq_items:
        kb = k.encode("utf-8")
        valid_vals = [v.encode("utf-8") for v in vals if 0 < len(v.encode("utf-8")) <= 64][:12]
        buf += struct.pack("<B", len(kb)) + kb + struct.pack("<B", len(valid_vals))
        for vb in valid_vals:
            buf += struct.pack("<B", len(vb)) + vb

    # Curated collocation bonuses (prev_surface, next_surface, bonus_cost_reduction)
    collocations = [
        ("雨が", "降る", 1800),
        ("雨", "降る", 1200),
        ("ゲーム", "しよう", 1800),
        ("を", "しよう", 1200),
        ("晴れ", "のち", 1600),
        ("のち", "曇り", 1600),
        ("晴れ", "曇り", 1200),
        ("橋", "渡", 1500),
        ("箸", "食べ", 1500),
        ("飯", "食べ", 1200),
        ("映画", "見", 1200),
        ("電車", "遅れ", 1400),
        ("調子", "悪い", 1200),
        ("天気", "いい", 1200),
        ("天気", "良い", 1000),
        ("確認", "してください", 1400),
        ("遊び", "行く", 1200),
        ("帰", "たい", 1000),
        ("食べ", "たい", 1000),
    ]
    buf += struct.pack("<H", len(collocations))
    for p_s, n_s, bonus in collocations:
        pb, nb = p_s.encode("utf-8"), n_s.encode("utf-8")
        buf += struct.pack("<B", len(pb)) + pb + struct.pack("<B", len(nb)) + nb + struct.pack("<h", bonus)

    # 38,000+ frequency-ranked English + IT/dev/Android/SNS dictionary
    en_map: dict[str, tuple[str, int]] = {}
    en_freq_path = os.path.join(CACHE_DIR, "en_50k.txt")
    ascii_word_re = re.compile(r"^[a-z]{1,28}$")
    if os.path.exists(en_freq_path):
        rank = 1
        with open(en_freq_path, "r", encoding="utf-8", errors="ignore") as f:
            for line in f:
                parts = line.strip().split()
                if not parts:
                    continue
                w = parts[0].lower()
                if not ascii_word_re.match(w):
                    continue
                if len(w) == 1 and w not in ("a", "i"):
                    continue
                if w not in en_map:
                    en_map[w] = (w, rank)
                    rank += 1
                    if len(en_map) >= 38000:
                        break

    contractions = [
        ("I", 3), ("I'm", 15), ("I'll", 45), ("I've", 50), ("I'd", 55),
        ("don't", 18), ("can't", 25), ("won't", 40), ("it's", 16),
        ("you're", 28), ("we're", 42), ("they're", 48), ("that's", 30),
        ("there's", 46), ("what's", 52), ("let's", 60), ("didn't", 44),
        ("doesn't", 54), ("isn't", 56), ("aren't", 65), ("wasn't", 68),
        ("weren't", 85), ("haven't", 70), ("hasn't", 90), ("hadn't", 95),
        ("wouldn't", 75), ("couldn't", 78), ("shouldn't", 88),
    ]
    for cw, crank in contractions:
        k = cw.lower()
        prev_rank = en_map[k][1] if k in en_map else crank
        en_map[k] = (cw, min(prev_rank, crank))

    curated_it = [
        ("GitHub", 40), ("GitLab", 220), ("Git", 70), ("API", 35), ("REST", 160),
        ("GraphQL", 260), ("JSON", 65), ("YAML", 240), ("XML", 180), ("HTML", 90),
        ("CSS", 95), ("SQL", 80), ("NoSQL", 320), ("HTTP", 110), ("HTTPS", 115),
        ("URL", 55), ("URI", 250), ("USB", 120), ("CPU", 85), ("GPU", 95),
        ("RAM", 130), ("ROM", 190), ("SSD", 150), ("HDD", 210), ("SDK", 125),
        ("JDK", 220), ("NDK", 230), ("JNI", 280), ("APK", 140), ("AAB", 340),
        ("IDE", 170), ("CLI", 165), ("GUI", 195), ("UI", 60), ("UX", 95),
        ("IME", 150), ("OS", 60), ("SSH", 155), ("SSL", 160), ("TLS", 210),
        ("DNS", 175), ("VPN", 145), ("IP", 75), ("TCP", 200), ("UDP", 240),
        ("WiFi", 90), ("Bluetooth", 135), ("NFC", 220), ("GPS", 140), ("QR", 120),
        ("AI", 30), ("ML", 140), ("LLM", 160), ("GPT", 150), ("Gemini", 130),
        ("Claude", 140), ("OpenAI", 170), ("Anthropic", 210), ("Google", 35),
        ("Android", 45), ("Kotlin", 140), ("Java", 110), ("Python", 85),
        ("JavaScript", 100), ("TypeScript", 120), ("Rust", 130), ("Swift", 150),
        ("Dart", 190), ("Flutter", 165), ("React", 125), ("Vue", 180),
        ("Angular", 220), ("Next.js", 210), ("Node.js", 175), ("Vite", 240),
        ("Webpack", 260), ("Docker", 135), ("Kubernetes", 200), ("Linux", 95),
        ("Ubuntu", 160), ("Debian", 220), ("Windows", 70), ("PowerShell", 210),
        ("macOS", 170), ("iOS", 80), ("iPhone", 65), ("iPad", 125),
        ("MacBook", 180), ("Apple", 75), ("Microsoft", 95), ("Amazon", 105),
        ("AWS", 115), ("GCP", 195), ("Azure", 170), ("Cloudflare", 180),
        ("Firebase", 165), ("Supabase", 230), ("Vercel", 235), ("Netlify", 260),
        ("PostgreSQL", 210), ("MySQL", 185), ("SQLite", 215), ("Redis", 200),
        ("MongoDB", 225), ("Nginx", 220), ("Apache", 215), ("Gradle", 210),
        ("CMake", 240), ("LLVM", 270), ("Clang", 280), ("GCC", 250),
        ("VSCode", 160), ("IntelliJ", 230), ("Xcode", 215), ("Figma", 175),
        ("Notion", 165), ("Slack", 150), ("Discord", 110), ("YouTube", 50),
        ("Twitter", 80), ("Twitch", 120), ("Instagram", 100), ("TikTok", 115),
        ("Reddit", 130), ("Wikipedia", 135), ("Steam", 125), ("Nintendo", 145),
        ("PlayStation", 160), ("Xbox", 155), ("OAuth", 240), ("JWT", 235),
        ("CORS", 260), ("CSRF", 290), ("XSS", 275), ("CI", 180), ("CD", 190),
        ("DevOps", 210), ("SaaS", 215), ("PaaS", 290), ("IaaS", 310),
        ("CRUD", 260), ("MVC", 265), ("MVVM", 275), ("SOLID", 250),
        ("Regex", 230), ("UTF-8", 220), ("ASCII", 210), ("Unicode", 225),
        ("WebRTC", 280), ("WebSocket", 265), ("WebAssembly", 290), ("Wasm", 310),
        ("OpenGL", 255), ("Vulkan", 265), ("DirectX", 270), ("CUDA", 260),
        ("PyTorch", 245), ("TensorFlow", 260), ("NumPy", 275), ("Pandas", 270),
        ("C0meType", 120), ("ComeType", 125), ("Mozc", 180), ("Gboard", 160),
        ("SudachiDict", 240), ("NEologd", 250), ("MeCab", 255), ("QWERTY", 210),
        ("Viterbi", 260), ("OK", 20), ("ID", 45), ("PDF", 75), ("PNG", 115),
        ("JPEG", 145), ("SVG", 165), ("MP4", 130), ("MP3", 125), ("ZIP", 110),
        ("README", 140), ("TODO", 135), ("FIXME", 240), ("PR", 120), ("FAQ", 150),
        ("DM", 95), ("PC", 55), ("TV", 50), ("VR", 110), ("AR", 150), ("XR", 230),
        ("IoT", 185), ("LED", 135), ("OLED", 195), ("LCD", 180), ("HDMI", 165),
        ("FPS", 125), ("Hz", 160), ("GHz", 200), ("MB", 130), ("GB", 115),
        ("TB", 165), ("ms", 145), ("px", 150), ("dp", 180), ("sp", 195),
    ]
    for cw, crank in curated_it:
        k = cw.lower()
        prev_rank = en_map[k][1] if k in en_map else crank
        en_map[k] = (cw, min(prev_rank, crank))

    en_entries = sorted(en_map.values(), key=lambda x: x[0].lower().encode("ascii"))
    buf += struct.pack("<I", len(en_entries))
    for w, rank in en_entries:
        wb = w.encode("utf-8")
        if len(wb) > 255:
            continue
        buf += struct.pack("<HB", min(65535, max(1, rank)), len(wb)) + wb

    z = zlib.compress(bytes(buf), 9)
    out_path = os.path.join(ASSETS_DIR, "mozc_aux.bin.z")
    with open(out_path, "wb") as f:
        f.write(z)
    print(f"Wrote {out_path}: {len(z):,} bytes (raw {len(buf):,}, rc={len(rc_list)}, sk={len(sk_list)}, zq={len(zq_items)}, en={len(en_entries)})", flush=True)
    return z


def main() -> None:
    os.makedirs(ASSETS_DIR, exist_ok=True)
    ensure_mozc_cache()
    proper_ids, sahen_ids, noun_lid, proper_lid, symbol_lid = parse_id_def()
    build_conn_bin()
    build_lex_bin(proper_ids, noun_lid, proper_lid)
    build_aux_bin(sahen_ids, noun_lid, proper_lid, symbol_lid)


if __name__ == "__main__":
    main()
