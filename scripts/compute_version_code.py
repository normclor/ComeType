#!/usr/bin/env python3
"""Compute a monotonically increasing Android versionCode from a SemVer tag/versionName."""

from __future__ import annotations

import re
import sys

SEMVER_RE = re.compile(
    r"^v?(\d+)\.(\d+)\.(\d+)(?:[-.]?(alpha|beta|rc)[-.]?(\d+))?(?:[-.]?lts)?$",
    re.IGNORECASE,
)


def compute_version_code(version_name: str) -> int:
    m = SEMVER_RE.match(version_name.strip())
    if not m:
        return 1
    major = int(m.group(1))
    minor = int(m.group(2))
    patch = int(m.group(3))
    pre_kind = m.group(4).lower() if m.group(4) else None
    pre_num = int(m.group(5)) if m.group(5) else 0

    if pre_kind == "alpha":
        offset = 10 + min(pre_num, 29)
    elif pre_kind == "beta":
        offset = 40 + min(pre_num, 29)
    elif pre_kind == "rc":
        offset = 70 + min(pre_num, 28)
    else:
        offset = 99

    return major * 1_000_000 + minor * 10_000 + patch * 100 + offset


def self_test() -> None:
    ordered_versions = [
        "v1.0.0-lts",
        "v1.0.1-lts",
        "v1.1.0-alpha.1",
        "v1.1.0-beta.1",
        "v1.1.0-beta.2",
        "v1.1.0-rc.1",
        "v1.1.0-lts",
        "v1.1.1-beta.2",
        "v1.1.1-lts",
        "v1.2.0-lts",
        "v1.3.0-beta-1",
        "v2.0.0-lts",
    ]
    codes = [compute_version_code(v) for v in ordered_versions]
    for i in range(len(ordered_versions) - 1):
        assert codes[i] < codes[i + 1], (
            f"Expected {ordered_versions[i]} ({codes[i]}) < "
            f"{ordered_versions[i + 1]} ({codes[i + 1]})"
        )
    assert compute_version_code("1.1.1-beta.2") == 1010142
    assert compute_version_code("1.3.0-beta-1") == 1030041
    assert compute_version_code("not-a-semver") == 1
    print("All compute_version_code self-tests passed:")
    for v, c in zip(ordered_versions, codes):
        print(f"  {v}: {c}")


def main() -> None:
    if len(sys.argv) >= 2 and sys.argv[1] == "--self-test":
        self_test()
        return
    if len(sys.argv) < 2:
        print("Usage: compute_version_code.py <version_name> | --self-test", file=sys.stderr)
        sys.exit(2)
    print(compute_version_code(sys.argv[1]))


if __name__ == "__main__":
    main()
