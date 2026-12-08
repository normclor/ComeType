import json
import os
import re
import time
import urllib.parse
import urllib.request

CATEGORIES = [
    "人気", "かわいい", "笑", "しょぼん", "悲", "照れ",
    "挨拶", "焦り", "ラブ", "驚き", "怒", "キャラ",
    "ライン", "うごき", "特殊", "眠い", "量産型", "地雷系",
    "ありがとう", "おはよう", "おやすみ", "応援", "猫", "キラキラ"
]

OUT_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "ime-normal", "app", "src", "main", "assets", "simeji_kaomoji.json"
)


def fetch_nuxt_kaomoji(url: str) -> list[str]:
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    html_text = urllib.request.urlopen(req, timeout=15).read().decode("utf-8", "replace")
    m = re.search(r'id="__NUXT_DATA__"[^>]*>(.*?)</script>', html_text, re.S)
    if not m:
        return []
    arr = json.loads(m.group(1))

    def resolve(idx, depth=0):
        if depth > 7:
            return idx
        v = arr[idx] if isinstance(idx, int) and 0 <= idx < len(arr) else idx
        if isinstance(v, list):
            if len(v) == 2 and v[0] in ("ShallowReactive", "Reactive", "Ref"):
                return resolve(v[1], depth + 1)
            return [resolve(x, depth + 1) for x in v]
        if isinstance(v, dict):
            return {k: resolve(val, depth + 1) for k, val in v.items()}
        return v

    data_obj = resolve(2, 0)
    words = []
    seen = set()
    if isinstance(data_obj, dict):
        for k, v in data_obj.items():
            if k.startswith("kaomoji-list") and isinstance(v, dict):
                items = v.get("data", {}).get("list", [])
                if isinstance(items, list):
                    for item in items:
                        if isinstance(item, dict):
                            w = (item.get("word") or "").strip()
                            if w and w not in seen:
                                seen.add(w)
                                words.append(w)
    return words


def main():
    os.makedirs(os.path.dirname(OUT_PATH), exist_ok=True)
    result_cats = []

    top_items = fetch_nuxt_kaomoji("https://simeji.me/kaomoji")
    if top_items:
        result_cats.append({"name": "おすすめ", "items": top_items})
    print(f"おすすめ: {len(top_items)} items", flush=True)

    for tag in CATEGORIES:
        url = "https://simeji.me/kaomoji/" + urllib.parse.quote(tag)
        try:
            items = fetch_nuxt_kaomoji(url)
            if items:
                result_cats.append({"name": tag, "items": items})
            print(f"{tag}: {len(items)} items", flush=True)
        except Exception as e:
            print(f"{tag}: skipped ({e})", flush=True)
        time.sleep(0.15)

    payload = {
        "source": "https://simeji.me/kaomoji",
        "categories": result_cats
    }
    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)

    total = sum(len(c["items"]) for c in result_cats)
    print(f"Saved {len(result_cats)} categories, {total} total entries -> {OUT_PATH}")


if __name__ == "__main__":
    main()
