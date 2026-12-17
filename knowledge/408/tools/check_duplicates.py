"""去重检查：题干+排序选项+答案 归一化后求哈希，并给出 3-gram 近似重复候选。"""

from __future__ import annotations

import hashlib
import re
from collections import Counter
from pathlib import Path

import yaml

qdir = Path(__file__).resolve().parents[1] / "questions"


def norm(text: str) -> str:
    return re.sub(r"\s+", "", str(text))


def grams(text: str, n: int = 3) -> set[str]:
    return {text[i : i + n] for i in range(max(len(text) - n + 1, 1))}


def main() -> int:
    rows = []
    for f in sorted(qdir.glob("*.yaml")):
        for item in yaml.safe_load(f.read_text(encoding="utf-8"))["items"]:
            opts = "".join(sorted(norm(v) for v in (item.get("options") or {}).values()))
            key = norm(item["stem"]) + opts + norm(item["answer"])
            rows.append((hashlib.md5(key.encode()).hexdigest(), item["questionCode"], key))

    counter = Counter(h for h, _, _ in rows)
    dup = {h: [q for hh, q, _ in rows if hh == h] for h, n in counter.items() if n > 1}
    print("完全重复组:", dup if dup else "无")

    near = []
    items = [(q, grams(k)) for _, q, k in rows]
    for i in range(len(items)):
        for j in range(i + 1, len(items)):
            a, b = items[i][1], items[j][1]
            if not a or not b:
                continue
            jac = len(a & b) / len(a | b)
            if jac >= 0.9:
                near.append((items[i][0], items[j][0], round(jac, 3)))
    print(f"近似重复候选（Jaccard>=0.9）: {len(near)} 组")
    for x in near[:10]:
        print("  ", x)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
