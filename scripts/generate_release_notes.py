#!/usr/bin/env python3
"""
Generates GitHub Release notes (release_notes.md) with structured Japanese sections:
  - 追加した要素
  - 変更した要素
  - バグ修正・その他
Reads the matching `## [<tag>]` section from CHANGELOG.md if present;
otherwise auto-summarizes commits since the previous tag.
"""

import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHANGELOG_PATH = os.path.join(ROOT, "CHANGELOG.md")


def extract_changelog_section(tag: str) -> str | None:
    if not os.path.exists(CHANGELOG_PATH):
        return None
    text = open(CHANGELOG_PATH, "r", encoding="utf-8").read()
    pattern = re.compile(
        rf"^## \[{re.escape(tag)}\]\s*\n(.*?)(?=^## \[|\Z)",
        re.MULTILINE | re.DOTALL,
    )
    m = pattern.search(text)
    if not m:
        return None
    body = m.group(1).strip()
    # Strip trailing horizontal rule if present
    body = re.sub(r"\n---\s*$", "", body).strip()
    return body or None


def build_fallback_changelog_from_git(tag: str) -> str:
    added, changed, fixed = [], [], []
    try:
        prev = subprocess.check_output(
            ["git", "describe", "--tags", "--abbrev=0", f"{tag}^"],
            cwd=ROOT,
            stderr=subprocess.DEVNULL,
            text=True,
        ).strip()
        rev_range = f"{prev}..{tag}"
    except Exception:
        rev_range = tag

    try:
        log = subprocess.check_output(
            ["git", "log", rev_range, "--pretty=format:%s"],
            cwd=ROOT,
            stderr=subprocess.DEVNULL,
            text=True,
        )
    except Exception:
        log = ""

    for line in log.splitlines():
        msg = line.strip()
        if not msg:
            continue
        low = msg.lower()
        if any(k in low for k in ("fix", "bug", "crash", "修正", "不具合")):
            fixed.append(f"- {msg}")
        elif any(k in low for k in ("add", "implement", "support", "追加", "実装", "対応")):
            added.append(f"- {msg}")
        else:
            changed.append(f"- {msg}")

    parts = [
        "### 追加した要素",
        "\n".join(added) if added else "- 特になし",
        "",
        "### 変更した要素",
        "\n".join(changed) if changed else "- 特になし",
        "",
        "### バグ修正・その他",
        "\n".join(fixed) if fixed else "- 特になし",
    ]
    return "\n".join(parts)


def build_release_body(tag: str, badge: str, desc: str, include_lite: bool = True) -> str:
    changelog = extract_changelog_section(tag) or build_fallback_changelog_from_git(tag)
    lite_row = (
        "| `ComeType-Lite.apk` | **軽量版（C₀meType Lite）** — 超軽量・定型文連打特化 |\n"
        if include_lite
        else ""
    )
    lite_note = (
        ""
        if include_lite
        else "\n> ※ 軽量版（`ComeType-Lite.apk`）は前回リリースから変更がないため、本リリースでは省略しています。\n"
    )
    return f"""## C₀meType ({badge})

{desc}

{changelog}

---

### 配布ファイル一覧
| ファイル名 | 対象・用途 |
| --- | --- |
| `ComeType-arm64-v8a.apk` | **通常版（実機推奨 / 64bit ARM）** — SudachiDict Core + Mozc OSS 標準内蔵 |
| `ComeType-universal.apk` | **通常版（Universal / 全CPU対応）** — SudachiDict Core + Mozc OSS 標準内蔵 |
{lite_row}| `ComeType-SudachiDict-Full.tsv.gz` | **任意導入用 SudachiDict Full 拡張辞書** — 通常版の「設定 ＞ Mozc・辞書」から追加読み込み可能 |
| `ComeType-NEologd-MeCab.tsv.gz` | **任意導入用 NEologd / MeCab 固有名詞辞書** — 通常版の「設定 ＞ Mozc・辞書」から追加読み込み可能 |
| `ComeType-SKK-ProperNoun.tsv.gz` | **任意導入用 SKK 人名・地名・駅名・固有名詞辞書** — 「設定 ＞ Mozc・辞書」から追加読み込み可能 |
| `ComeType-SKK-L.tsv.gz` | **任意導入用 SKK-JISYO.L 大規模辞書** — 「設定 ＞ Mozc・辞書」から追加読み込み可能 |
| `SHA256SUMS.txt` | 各ファイルの SHA-256 チェックサム |
{lite_note}
### 辞書について
- **SudachiDict Core（標準内蔵）**: 通常版 APK にあらかじめ統合されています。
- **SudachiDict Full（任意導入）**: より多くの語彙を使いたい場合は `ComeType-SudachiDict-Full.tsv.gz` をダウンロードし、アプリ内の「設定 ＞ Mozc・辞書 ＞ SudachiDict Full を導入」から読み込んでください。
- **NEologd / SKK 拡張辞書（任意導入）**: 固有名詞・新語・人名・地名・駅名を強化したい場合は `ComeType-NEologd-MeCab.tsv.gz`、`ComeType-SKK-ProperNoun.tsv.gz`、`ComeType-SKK-L.tsv.gz` 等をダウンロードし、アプリ内の「設定 ＞ Mozc・辞書 ＞ 拡張辞書を導入」から読み込んでください（`.gz` / `.zip` / `Shift_JIS` / `EUC-JP` / `UTF-16` / `.plist` / 郵便番号CSV 対応）。

### リンク・ライセンス
- 公式サイト（使い方・Q&A）: https://cometype.unl-web.org
- バグ報告（GitHub Issues）: https://github.com/normclor/ComeType/issues/new/choose
- 本体ライセンス: **All Rights Reserved**（AI・機械学習への利用および再配布・二次配布の一切を禁止）
- 作成者: **NormC₀lor**（Android 専用・iPhone / iOS 版の提供予定は一切ありません）
"""


def main() -> None:
    tag = os.environ.get("RELEASE_TAG") or (sys.argv[1] if len(sys.argv) > 1 else "v1.0.0-lts")
    badge = os.environ.get("RELEASE_BADGE", "[Stable]")
    desc = os.environ.get("RELEASE_DESC", "通常リリース版です。")
    include_lite = os.environ.get("INCLUDE_LITE", "true").strip().lower() == "true"
    out_path = os.environ.get("RELEASE_NOTES_PATH", os.path.join(ROOT, "release_notes.md"))
    body = build_release_body(tag, badge, desc, include_lite=include_lite)
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(body)
    print(f"Generated {out_path} for {tag} ({badge})", flush=True)


if __name__ == "__main__":
    main()
