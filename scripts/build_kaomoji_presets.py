import json
import os
import re
import urllib.request
from collections import OrderedDict

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS_DIR = os.path.join(BASE_DIR, "ime-normal", "app", "src", "main", "assets")
SIMEJI_PATH = os.path.join(ASSETS_DIR, "simeji_kaomoji.json")
OUT_PATH = os.path.join(ASSETS_DIR, "kaomoji_presets.json")


def fetch_kaomojiya() -> OrderedDict:
    req = urllib.request.Request("https://www.kaomojiya.org/", headers={"User-Agent": "Mozilla/5.0"})
    html_text = urllib.request.urlopen(req, timeout=25).read().decode("utf-8", "replace")

    chunks = re.findall(r'self\.__next_f\.push\(\[1,"(.*?)"\]\)', html_text, re.S)
    decoded_parts = []
    for c in chunks:
        try:
            decoded_parts.append(json.loads('"' + c + '"'))
        except Exception:
            decoded_parts.append(c)
    blob = "".join(decoded_parts)

    categories: OrderedDict[str, list[str]] = OrderedDict()

    def add_item(cat_name: str, kaomoji: str):
        cat_name = cat_name.strip()
        kaomoji = kaomoji.strip()
        if not cat_name or not kaomoji:
            return
        lst = categories.setdefault(cat_name, [])
        if kaomoji not in lst:
            lst.append(kaomoji)

    # Extract category sections: {"title":"...","heading":"...",...,"items":[{...}]}
    for m in re.finditer(r'"title":"([^"]{1,30})","heading":"([^"]{1,40})","description":".*?","href":"[^"]*","items":\[(.*?)\]', blob, re.S):
        cat_title = m.group(1)
        items_block = m.group(3)
        for km in re.finditer(r'"kaomoji":"((?:[^"\\]|\\.)+)"', items_block):
            try:
                val = json.loads('"' + km.group(1) + '"')
            except Exception:
                val = km.group(1)
            add_item(cat_title, val)

    # Also extract individual kaomoji objects with tags/category anywhere in the payload
    for m in re.finditer(r'\{"kaomoji":"((?:[^"\\]|\\.)+)","category":"([^"]+)","popularity":\d+,"tags":\[([^\]]*)\]', blob):
        try:
            val = json.loads('"' + m.group(1) + '"')
        except Exception:
            val = m.group(1)
        tags = re.findall(r'"([^"]+)"', m.group(3))
        target_cat = tags[0] if tags else m.group(2)
        add_item(target_cat, val)

    return categories


def main():
    merged: OrderedDict[str, list[str]] = OrderedDict()

    def merge_cat(name: str, items: list[str]):
        lst = merged.setdefault(name, [])
        seen = set(lst)
        for it in items:
            w = it.strip()
            if w and w not in seen:
                seen.add(w)
                lst.append(w)

    if os.path.exists(SIMEJI_PATH):
        with open(SIMEJI_PATH, "r", encoding="utf-8") as f:
            simeji = json.load(f)
        for cat in simeji.get("categories", []):
            merge_cat(cat["name"], cat["items"])

    kaomojiya = fetch_kaomojiya()
    k_total = sum(len(v) for v in kaomojiya.values())
    print(f"Extracted from kaomojiya.org: {len(kaomojiya)} categories, {k_total} entries")

    for name, items in kaomojiya.items():
        merge_cat(name, items)

    out_cats = [{"name": k, "items": v} for k, v in merged.items() if v]
    payload = {
        "sources": [
            "https://simeji.me/kaomoji",
            "https://www.kaomojiya.org/"
        ],
        "categories": out_cats
    }
    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=2)

    total = sum(len(c["items"]) for c in out_cats)
    unique_all = len({it for c in out_cats for it in c["items"]})
    print(f"Merged kaomoji_presets.json: {len(out_cats)} categories, {total} entries ({unique_all} unique)")


if __name__ == "__main__":
    main()
