"""生成 A 侧「上传包」与「发布门禁用例」。

产出两份东西：
1. import/documents-manifest.json —— 10 篇文档上传所需的全部表单参数（含知识点 code），
   后台逐篇上传时照抄即可，避免 10 次手填出错；知识点数字 id 在导入知识点树后回填。
2. evaluation/document-smoke-queries.csv —— 每篇文档一条「一定能命中它」的检索测试问题。
   发布门禁要求「当前版本已通过检索测试」，而检索测试只会给被命中的文档打标，
   所以每篇必须先拿这篇文章对应的查询跑一次，否则发布会报「尚未通过检索测试」。

用法：
    python knowledge/math1/tools/prepare_upload_package.py
"""

from __future__ import annotations

import csv
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAPPING = ROOT / "mapping" / "document-knowledge-point.csv"
SOURCE_MANIFEST = ROOT / "source-manifest.csv"
QUERIES = ROOT / "evaluation" / "retrieval-queries.csv"
OUT_MANIFEST = ROOT / "import" / "documents-manifest.json"
OUT_SMOKE = ROOT / "evaluation" / "document-smoke-queries.csv"


def read_csv(path: Path) -> list[dict[str, str]]:
    with path.open(encoding="utf-8-sig", newline="") as f:
        return [row for row in csv.DictReader(f)]


def main() -> int:
    mapping_rows = read_csv(MAPPING)
    source_rows = {row["file"]: row for row in read_csv(SOURCE_MANIFEST)}
    query_rows = read_csv(QUERIES)

    errors: list[str] = []
    manifest: list[dict[str, object]] = []
    smoke: list[dict[str, object]] = []

    for row in mapping_rows:
        rel = row["document_file"].strip()
        title = row["title"].strip()
        file_path = ROOT / rel

        if not file_path.is_file():
            errors.append(f"{rel} 文件不存在")
            continue

        text = file_path.read_text(encoding="utf-8")
        headings = sum(1 for line in text.splitlines() if line.startswith("#"))
        src = source_rows.get(rel, {})

        doc_queries = [q for q in query_rows if q["expected_document"].strip() == title]
        if not doc_queries:
            errors.append(f"{title} 在评测集里没有对应查询，无法通过发布门禁")
        elif len(doc_queries) == 1:
            errors.append(f"{title} 只有 1 条评测查询，命中失败时没有备选")

        manifest.append(
            {
                "file": rel,
                "title": title,
                "docType": row["doc_type"].strip(),
                "knowledgePointCode": row["kp_code"].strip(),
                "knowledgePointId": None,
                "subject": row["upload_subject"].strip(),
                "sourceName": src.get("source_type", "团队自编").strip(),
                "sourceUrl": "",
                "authority": src.get("authority", "TEAM_REVIEWED").strip(),
                "examYear": int(src.get("exam_year", "2026") or 2026),
                "charCount": len(text),
                "headingCount": headings,
            }
        )

        smoke.append(
            {
                "document_file": rel,
                "title": title,
                "doc_type": row["doc_type"].strip(),
                "kp_code": row["kp_code"].strip(),
                "kp_id": "",
                "primary_query": doc_queries[0]["question"].strip() if doc_queries else "",
                "alt_query": " / ".join(q["question"].strip() for q in doc_queries[1:]) if doc_queries else "",
                "query_id": doc_queries[0]["id"].strip() if doc_queries else "",
            }
        )

    if len(manifest) != 10:
        errors.append(f"映射表应覆盖 10 篇文档，实际 {len(manifest)} 篇")

    OUT_MANIFEST.parent.mkdir(parents=True, exist_ok=True)
    OUT_MANIFEST.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    with OUT_SMOKE.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(smoke[0].keys()) if smoke else [])
        writer.writeheader()
        writer.writerows(smoke)

    total_chars = sum(int(item["charCount"]) for item in manifest)
    print("=== 上传包 ===")
    print(f"文档：{len(manifest)} 篇，合计 {total_chars} 字，标题数 {sum(int(i['headingCount']) for i in manifest)}")
    for item in manifest:
        print(f"  {item['docType']:<14} {item['knowledgePointCode']:<22} {item['charCount']:>5} 字  {item['file']}")
    print(f"\n已写出：{OUT_MANIFEST.relative_to(ROOT.parent.parent)}")
    print(f"已写出：{OUT_SMOKE.relative_to(ROOT.parent.parent)}")

    if errors:
        print("\n=== 问题 ===")
        for err in errors:
            print("  - " + err)
        return 1
    print("\n校验通过。")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    raise SystemExit(main())
