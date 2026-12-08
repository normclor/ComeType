#!/usr/bin/env python3
"""
Builds expanded predictive conversion dictionaries for C₀meType (ime-normal):
  - ime-normal/app/src/main/assets/mozc_jp_dict.tsv  (reading\tword\tcost)
  - ime-normal/app/src/main/assets/mozc_en_dict.tsv  (word\trank)

Sources:
  - Google Mozc OSS dictionary00..09.txt, symbol.tsv, single_kanji.tsv, emoticon.tsv (BSD 3-Clause)
  - first20hours/google-10000-english-no-swears.txt (MIT)
  - Curated streaming / comment-crafter / modern Japanese terms
"""

import os
import tempfile
import urllib.request
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_DIR = os.path.join(ROOT, "ime-normal", "app", "src", "main", "assets")

MOZC_DICT_URLS = (
    [
        f"https://raw.githubusercontent.com/google/mozc/master/src/data/dictionary_oss/dictionary0{i}.txt"
        for i in range(10)
    ]
    if os.environ.get("MOZC_ALL_SHARDS") == "1"
    else ["https://raw.githubusercontent.com/google/mozc/master/src/data/dictionary_oss/dictionary00.txt"]
)
MOZC_SYMBOL_URL = "https://raw.githubusercontent.com/google/mozc/master/src/data/symbol/symbol.tsv"
MOZC_SINGLE_KANJI_URL = "https://raw.githubusercontent.com/google/mozc/master/src/data/single_kanji/single_kanji.tsv"
MOZC_EMOTICON_URL = "https://raw.githubusercontent.com/google/mozc/master/src/data/emoticon/emoticon.tsv"
EN_WORDS_URL = "https://raw.githubusercontent.com/first20hours/google-10000-english/master/google-10000-english-no-swears.txt"

MAX_JP_ENTRIES = 60000
MAX_PER_READING = 8

CURATED_JP = [
    # 配信・コメント職人・SNS頻出
    ("わこつ", "わこつ", 100),
    ("わこつ", "わこつ！", 200),
    ("おつ", "おつ", 100),
    ("おつ", "おつ！", 200),
    ("おつかれ", "お疲れ様", 100),
    ("おつかれさま", "お疲れ様です", 100),
    ("おつかれさま", "お疲れ様でした", 150),
    ("しょけん", "初見", 100),
    ("しょけん", "初見です", 120),
    ("しょけん", "初見です！", 150),
    ("おし", "推し", 100),
    ("おしまーく", "推しマーク", 100),
    ("らいばー", "ライバー", 100),
    ("はいしん", "配信", 100),
    ("はいしん", "配信ありがとう", 150),
    ("こめんと", "コメント", 100),
    ("こめしょく", "コメ職", 100),
    ("だんまく", "弾幕", 100),
    ("ぎふと", "ギフト", 100),
    ("すぱちゃ", "スパチャ", 100),
    ("ないすぱ", "ナイスパ", 100),
    ("きりぬき", "切り抜き", 100),
    ("あーかいぶ", "アーカイブ", 100),
    ("ちゃお", "ちゃお", 100),
    ("こん", "こん！", 150),
    ("おつ", "おつでした！", 180),
    ("かわいい", "かわいい", 100),
    ("かわいい", "可愛い", 120),
    ("かっこいい", "かっこいい", 100),
    ("てえてえ", "てぇてぇ", 100),
    ("尊い", "尊い", 100),
    ("とうとい", "尊い", 100),
    ("わかる", "わかる", 100),
    ("わかりみ", "わかりみ", 100),
    ("それな", "それな", 100),
    ("草", "草", 100),
    ("くさ", "草", 100),
    ("おおきい", "大きい", 100),
    ("すき", "好き", 100),
    ("だいすき", "大好き", 100),
    ("おうえん", "応援", 100),
    ("おうえん", "応援してます！", 150),
    ("いりあむ", "IRIAM", 50),
    ("ゆーちゅーぶ", "YouTube", 50),
    ("ついっち", "Twitch", 50),
    ("にこにこ", "ニコニコ", 100),
    ("たてがき", "縦書き", 100),
    ("よこがき", "横書き", 100),
    ("かいぎょう", "改行", 100),
    ("くうはく", "空白", 100),
    ("きーぼーど", "キーボード", 100),
    ("にゅうりょく", "入力", 100),
    ("へんかん", "変換", 100),
    ("ありがとう", "ありがとうございます", 120),
    ("おはよう", "おはようございます", 120),
    ("こんにちは", "こんにちは", 100),
    ("こんばんは", "こんばんは", 100),
    ("おやすみ", "おやすみなさい", 120),
]


def fetch_lines(url: str) -> list[str]:
    if url.endswith("/dictionary00.txt"):
        cached = os.path.join(tempfile.gettempdir(), "dict00.txt")
        if os.path.exists(cached) and os.path.getsize(cached) > 100000:
            print(f"Using cached {cached} ...", flush=True)
            with open(cached, "r", encoding="utf-8", errors="replace") as f:
                lines = f.read().splitlines()
            print(f"Loaded dict00.txt ({len(lines):,} lines)", flush=True)
            return lines
    print(f"Downloading {url} ...", flush=True)
    with urllib.request.urlopen(url, timeout=60) as resp:
        lines = resp.read().decode("utf-8", errors="replace").splitlines()
    print(f"Downloaded {url.split('/')[-1]} ({len(lines):,} lines)", flush=True)
    return lines


def sanitize(s: str) -> str:
    return s.replace("\t", " ").replace("\r", "").replace("\n", "").strip()


def main() -> None:
    os.makedirs(ASSETS_DIR, exist_ok=True)
    best: dict[tuple[str, str], int] = {}

    def add_entry(reading: str, word: str, cost: int) -> None:
        r = sanitize(reading)
        w = sanitize(word)
        if not r or not w:
            return
        if len(r) > 64 or len(w) > 80:
            return
        key = (r, w)
        if key not in best or cost < best[key]:
            best[key] = cost

    # 1. Curated high-priority entries
    for r, w, c in CURATED_JP:
        add_entry(r, w, c)

    # 2. Mozc OSS dictionary00..09 + auxiliary TSVs (parallel download)
    all_urls = MOZC_DICT_URLS + [MOZC_SYMBOL_URL, MOZC_SINGLE_KANJI_URL, MOZC_EMOTICON_URL, EN_WORDS_URL]
    with ThreadPoolExecutor(max_workers=6) as pool:
        downloaded = dict(zip(all_urls, pool.map(fetch_lines, all_urls)))

    for url in MOZC_DICT_URLS:
        for line in downloaded[url]:
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) < 5:
                continue
            reading, _lid, _rid, cost_str, word = parts[0], parts[1], parts[2], parts[3], parts[4]
            try:
                cost = int(cost_str)
            except ValueError:
                continue
            add_entry(reading, word, cost)

    # 3. Mozc symbol.tsv
    for line in downloaded[MOZC_SYMBOL_URL]:
        if not line or line.startswith("#") or line.startswith("POS\t"):
            continue
        parts = line.split("\t")
        if len(parts) < 3:
            continue
        ch = parts[1].strip()
        readings = parts[2].strip().split()
        for r in readings[:3]:
            add_entry(r, ch, 4500)

    # 4. Mozc single_kanji.tsv (top 4 per reading)
    for line in downloaded[MOZC_SINGLE_KANJI_URL]:
        if not line or line.startswith("#"):
            continue
        parts = line.split("\t")
        if len(parts) < 2:
            continue
        reading = parts[0].strip()
        kanji_list = parts[1].strip()
        for idx, ch in enumerate(kanji_list[:4]):
            add_entry(reading, ch, 5200 + idx * 150)

    # 5. Mozc emoticon.tsv (top 3 per reading)
    emoticon_count_per_r: dict[str, int] = defaultdict(int)
    for line in downloaded[MOZC_EMOTICON_URL]:
        if not line or line.startswith("#") or line.startswith("keys "):
            continue
        parts = line.split("\t")
        if len(parts) < 3:
            continue
        kaomoji = parts[2].strip() if len(parts) >= 3 else ""
        if not kaomoji:
            continue
        readings = parts[0].strip().split()
        candidate_word = parts[0].strip()
        if len(parts) >= 2 and any(ord(c) > 127 or c in "()^_*" for c in parts[2] if len(parts) > 2):
            candidate_word = parts[2].strip()
            readings = parts[0].strip().split()
        for r in readings[:2]:
            if emoticon_count_per_r[r] < 3:
                add_entry(r, candidate_word, 5800)
                emoticon_count_per_r[r] += 1

    # Rank globally by cost ascending, keeping up to MAX_PER_READING per reading and MAX_JP_ENTRIES total
    all_items = [(cost, r, w) for (r, w), cost in best.items()]
    all_items.sort(key=lambda x: (x[0], len(x[1]), x[1]))

    per_reading_count: dict[str, int] = defaultdict(int)
    selected: list[tuple[str, str, int]] = []
    for cost, r, w in all_items:
        if per_reading_count[r] >= MAX_PER_READING:
            continue
        per_reading_count[r] += 1
        selected.append((r, w, cost))
        if len(selected) >= MAX_JP_ENTRIES:
            break

    # Sort by UTF-8 byte order of reading, then cost ascending (matches C++ std::string::operator<)
    selected.sort(key=lambda x: (x[0].encode("utf-8"), x[2], x[1].encode("utf-8")))

    jp_out = os.path.join(ASSETS_DIR, "mozc_jp_dict.tsv")
    with open(jp_out, "w", encoding="utf-8", newline="\n") as f:
        for r, w, c in selected:
            f.write(f"{r}\t{w}\t{c}\n")

    # 6. English words
    en_lines = downloaded[EN_WORDS_URL]
    en_words: dict[str, int] = {}
    for rank, line in enumerate(en_lines, start=1):
        w = sanitize(line).lower()
        if not w or not w.isascii() or not w.isalpha():
            continue
        if w not in en_words:
            en_words[w] = rank

    en_sorted = sorted(en_words.items(), key=lambda x: x[0])
    en_out = os.path.join(ASSETS_DIR, "mozc_en_dict.tsv")
    with open(en_out, "w", encoding="utf-8", newline="\n") as f:
        for w, rank in en_sorted:
            f.write(f"{w}\t{rank}\n")

    print(f"Wrote {len(selected)} JP entries to {jp_out} ({os.path.getsize(jp_out):,} bytes)")
    print(f"Wrote {len(en_sorted)} EN entries to {en_out} ({os.path.getsize(en_out):,} bytes)")


if __name__ == "__main__":
    main()
