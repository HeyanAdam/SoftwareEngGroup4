"""从四份 YAML 生成复核清单（review/review-log.csv）。"""

from __future__ import annotations

import csv
from pathlib import Path

import yaml

qdir = Path(__file__).resolve().parents[1] / "questions"
out = Path(__file__).resolve().parents[1] / "review" / "review-log.csv"

rows = []
for f in sorted(qdir.glob("*.yaml")):
    doc = yaml.safe_load(f.read_text(encoding="utf-8"))
    for item in doc["items"]:
        rows.append(
            {
                "question_code": item["questionCode"],
                "collector": "待署名",
                "reviewer": "",
                "result": "PENDING",
                "problem": "",
                "fixed_at": "",
            }
        )

with out.open("w", encoding="utf-8", newline="") as fh:
    writer = csv.DictWriter(
        fh,
        fieldnames=["question_code", "collector", "reviewer", "result", "problem", "fixed_at"],
    )
    writer.writeheader()
    writer.writerows(rows)

print(f"已生成 {out}，共 {len(rows)} 条")
