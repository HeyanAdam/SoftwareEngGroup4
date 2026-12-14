"""把双引号标量统一改为单引号标量，避免正文里的中文/英文引号破坏 YAML 解析。

只处理形如 `  key: "...."` 的整行标量；不动对象结构。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

LINE = re.compile(r'^(?P<indent>\s*)(?P<key>[A-Za-z_][A-Za-z0-9_]*):\s*"(?P<val>.*)"\s*$')


def convert(text: str) -> tuple[str, int]:
    out = []
    changed = 0
    for line in text.splitlines():
        m = LINE.match(line)
        if m:
            val = m.group("val")
            if '"' in val:  # 只有在正文里出现引号时才需要改写
                val = val.replace("'", "''")
                line = f"{m.group('indent')}{m.group('key')}: '{val}'"
                changed += 1
        out.append(line)
    return "\n".join(out) + "\n", changed


def main(paths: list[str]) -> int:
    for p in paths:
        path = Path(p)
        text = path.read_text(encoding="utf-8")
        new, n = convert(text)
        if n:
            path.write_text(new, encoding="utf-8")
        print(f"{path.name}: 改写 {n} 行")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
