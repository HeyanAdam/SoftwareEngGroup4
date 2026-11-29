"""A 内容资产的校验与导入清单生成脚本。

用途：
1. 校验知识点、资料/知识卡、题库、评测集是否符合契约与真实后端字段；
2. 生成可直接粘到后台「导入」框的 JSON（知识点树、题库）；
3. 生成题目与知识点的对应关系 CSV。

用法：
    python knowledge/math1/tools/build_import.py

前置：导入知识点树后，从后台接口拿到每个 code 对应的数字 id，
填进 knowledge/math1/taxonomy/knowledge-point-ids.csv（列：code,id）。
文档上传仍走后台页面（一文档一 PRIMARY），本脚本不代替上传。
"""

from __future__ import annotations

import csv
import json
import re
import sys
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
SUBJECT = "数学一"
KP_RE = re.compile(r"^KP_MATH1_(CALC|LINALG|PROB)_\d{3}$")
Q_RE = re.compile(r"^Q_MATH1_(CALC|LINALG|PROB)_\d{3}_\d{3}$")

DOC_TYPES = {"SYLLABUS", "TEXTBOOK", "LECTURE", "KNOWLEDGE_CARD", "PAST_EXAM", "OTHER"}
AUTHORITIES = {"OFFICIAL", "UNIVERSITY", "TEAM_REVIEWED", "PERSONAL"}
Q_TYPES = {"SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE", "SHORT_ANSWER", "CALCULATION", "PROOF"}
DIFFICULTIES = {"EASY", "MEDIUM", "HARD"}
RELATIONS = {"PRIMARY", "PREREQUISITE", "RELATED"}

errors: list[str] = []
warnings: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warnings.append(msg)


def load_yaml(path: Path) -> Any:
    return yaml.safe_load(path.read_text(encoding="utf-8"))


def load_taxonomy() -> tuple[list[dict], dict[str, dict]]:
    data = load_yaml(ROOT / "taxonomy" / "knowledge-points.yaml")
    items = data["items"] if isinstance(data, dict) else data
    by_code: dict[str, dict] = {}
    for i, item in enumerate(items, 1):
        code = str(item.get("code") or "").strip()
        if not KP_RE.match(code):
            err(f"taxonomy 第 {i} 条 code 不合规：{code!r}")
            continue
        if code in by_code:
            err(f"taxonomy code 重复：{code}")
        if item.get("subject") != SUBJECT:
            err(f"{code} subject 必须是 {SUBJECT}，实际 {item.get('subject')!r}")
        if not str(item.get("name") or "").strip():
            err(f"{code} 缺少 name")
        parent = item.get("parentCode")
        if parent and parent not in by_code:
            # 允许父节点在后面定义，二次校验
            pass
        difficulty = item.get("difficulty")
        if difficulty and difficulty not in DIFFICULTIES:
            err(f"{code} difficulty 非法：{difficulty}")
        aliases = item.get("aliases")
        if aliases is not None and not isinstance(aliases, list):
            err(f"{code} aliases 必须是列表")
        by_code[code] = item
    for code, item in by_code.items():
        parent = item.get("parentCode")
        if parent and parent not in by_code:
            err(f"{code} 的 parentCode 不存在：{parent}")
        if parent == code:
            err(f"{code} 的 parentCode 指向自己")
    leaves = [c for c, it in by_code.items() if not any(x.get("parentCode") == c for x in by_code.values())]
    return items, by_code


def check_cycle(by_code: dict[str, dict]) -> None:
    for code in by_code:
        seen = set()
        cur = code
        while cur:
            if cur in seen:
                err(f"知识点父子关系成环：{code}")
                break
            seen.add(cur)
            cur = by_code.get(cur, {}).get("parentCode")


def load_id_map() -> dict[str, int]:
    path = ROOT / "taxonomy" / "knowledge-point-ids.csv"
    mapping: dict[str, int] = {}
    if not path.exists():
        return mapping
    with path.open(encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            code = (row.get("code") or "").strip()
            raw = (row.get("id") or "").strip()
            if code and raw:
                try:
                    mapping[code] = int(raw)
                except ValueError:
                    err(f"knowledge-point-ids.csv 中 {code} 的 id 不是整数：{raw}")
    return mapping


def check_documents(by_code: dict[str, dict]) -> tuple[list[dict], list[str]]:
    path = ROOT / "source-manifest.csv"
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    titles: list[str] = []
    for i, row in enumerate(rows, 2):
        file = (row.get("file") or "").strip()
        if not file:
            err(f"source-manifest 第 {i} 行缺少 file")
            continue
        doc_path = ROOT / file
        if not doc_path.exists():
            err(f"清单中的文件不存在：{file}")
            continue
        if row.get("doc_type") not in DOC_TYPES:
            err(f"{file} doc_type 非法：{row.get('doc_type')}")
        if row.get("authority") not in AUTHORITIES:
            err(f"{file} authority 非法：{row.get('authority')}")
        if not (row.get("license") or "").strip():
            err(f"{file} 缺少 license")
        if row.get("kp_code") not in by_code:
            err(f"{file} 的 kp_code 不在知识点树：{row.get('kp_code')}")
        titles.append((row.get("title") or "").strip())
        text = doc_path.read_text(encoding="utf-8")
        if text.lstrip().startswith("---"):
            err(f"{file} 含 YAML front-matter，会被当作正文切片，请删除")
        if not text.lstrip().startswith("# "):
            err(f"{file} 必须以一级标题开头")
        # 切片按 ## 分节，每节超过 chunk-size 会被二次切分
        for sec in re.split(r"\n## ", text)[1:]:
            body = sec.strip()
            if len(body) > 400:
                warn(f"{file} 有小节超过 400 字（{len(body)} 字），可能被切碎：{body.splitlines()[0][:20]}")
    return rows, titles


def load_questions(by_code: dict[str, dict]) -> list[dict]:
    items: list[dict] = []
    qdir = ROOT / "questions"
    for path in sorted(qdir.glob("*.yaml")):
        data = load_yaml(path)
        chunk = data["items"] if isinstance(data, dict) else data
        for i, q in enumerate(chunk, 1):
            where = f"{path.name}#{i}"
            code = str(q.get("questionCode") or "").strip()
            if not Q_RE.match(code):
                err(f"{where} questionCode 不合规：{code!r}")
            if q.get("subject") != SUBJECT:
                err(f"{where} subject 必须是 {SUBJECT}")
            qtype = q.get("type")
            if qtype not in Q_TYPES:
                err(f"{where} type 非法：{qtype}")
            if q.get("difficulty") not in DIFFICULTIES:
                err(f"{where} difficulty 非法：{q.get('difficulty')}")
            stem = str(q.get("stem") or "").strip()
            if len(stem) < 5:
                err(f"{where} stem 为空或过短")
            kp_codes = q.get("knowledgePointCodes") or []
            if not kp_codes:
                err(f"{where} 缺少 knowledgePointCodes")
            for kc in kp_codes:
                if kc not in by_code:
                    err(f"{where} 引用了不存在的知识点：{kc}")
            if qtype in {"SINGLE_CHOICE", "MULTIPLE_CHOICE"}:
                opts = q.get("options")
                if not isinstance(opts, dict) or len(opts) < 2:
                    err(f"{where} 选择题必须提供 options（至少两项）")
                elif str(q.get("answer") or "") not in opts:
                    err(f"{where} answer 不在 options 中：{q.get('answer')}")
            elif qtype == "TRUE_FALSE":
                opts = q.get("options") or {}
                if set(opts.keys()) != {"A", "B"}:
                    err(f"{where} 判断题 options 必须是 A/B")
                if str(q.get("answer") or "") not in {"A", "B"}:
                    err(f"{where} 判断题 answer 必须是 A 或 B")
            elif str(q.get("answer") or "").strip() == "":
                err(f"{where} 缺少 answer")
            if len(str(q.get("explanation") or "").strip()) < 8:
                err(f"{where} explanation 过短")
            if not str(q.get("sourceName") or "").strip():
                err(f"{where} 缺少 sourceName")
            if not kp_codes:
                kp_codes = ["KP_MATH1_CALC_001"]
            items.append({**q, "_file": path.name})
    return items


def check_eval(by_code: dict[str, dict], doc_titles: list[str]) -> list[dict]:
    path = ROOT / "evaluation" / "retrieval-queries.csv"
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    if not 30 <= len(rows) <= 50:
        err(f"评测集应有 30～50 条，当前 {len(rows)} 条")
    out_of_scope = 0
    for i, row in enumerate(rows, 2):
        kp = (row.get("expected_knowledge_point") or "").strip()
        doc = (row.get("expected_document") or "").strip()
        if kp:
            if kp not in by_code:
                err(f"评测集第 {i} 行知识点不存在：{kp}")
            if doc and doc not in doc_titles:
                warn(f"评测集第 {i} 行 expected_document 与清单标题不一致：{doc}")
        else:
            out_of_scope += 1
    if out_of_scope < 3:
        err(f"评测集至少需要 3 条范围外问题，当前 {out_of_scope} 条")
    return rows


def build_outputs(by_code, docs, questions, ids: dict[str, int]) -> dict:
    out = ROOT / "import"
    out.mkdir(exist_ok=True)

    # 知识点：后端接受顶层数组或 {"items": [...]}，字段直接透传
    kp_items = [
        {k: v for k, v in it.items() if k in {
            "code", "subject", "parentCode", "parentId", "name", "aliases",
            "description", "examRequirement", "difficulty", "sort", "status"}}
        for it in by_code.values()
    ]
    (out / "knowledge-points.json").write_text(
        json.dumps({"items": kp_items}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    q_items = []
    map_rows = []
    for q in questions:
        codes = q.get("knowledgePointCodes") or []
        if ids:
            links = []
            for i, c in enumerate(codes):
                if c not in ids:
                    err(f"{q['questionCode']} 的知识点 {c} 没有数字 id，无法生成导入 JSON")
                    continue
                links.append({"id": ids[c], "relationType": "PRIMARY" if i == 0 else "RELATED"})
            payload = {
                "questionCode": q["questionCode"], "subject": q["subject"], "type": q["type"],
                "difficulty": q["difficulty"], "stem": q["stem"], "options": q.get("options"),
                "answer": q["answer"], "explanation": q["explanation"],
                "sourceName": q["sourceName"], "knowledgePoints": links,
            }
        else:
            payload = {
                "questionCode": q["questionCode"], "subject": q["subject"], "type": q["type"],
                "difficulty": q["difficulty"], "stem": q["stem"], "options": q.get("options"),
                "answer": q["answer"], "explanation": q["explanation"],
                "sourceName": q["sourceName"], "knowledgePointCodes": codes,
            }
        q_items.append(payload)
        for i, c in enumerate(codes):
            map_rows.append({
                "questionCode": q["questionCode"], "kp_code": c,
                "relation_type": "PRIMARY" if i == 0 else "RELATED",
            })

    (out / "questions-import.json").write_text(
        json.dumps(q_items, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    with (out / "question-knowledge-point.csv").open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=["questionCode", "kp_code", "relation_type"])
        writer.writeheader()
        writer.writerows(map_rows)

    leaf = [c for c in by_code if not any(x.get("parentCode") == c for x in by_code.values())]
    report = {
        "知识点节点": len(by_code),
        "叶子知识点": len(leaf),
        "资料/知识卡": len(docs),
        "题目": len(questions),
        "评测问题": len(load_eval_rows()),
        "生成文件": ["import/knowledge-points.json", "import/questions-import.json",
                     "import/question-knowledge-point.csv"],
        "题目导入是否已带数字 id": bool(ids),
    }
    (out / "content-report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return report


def load_eval_rows() -> list[dict]:
    with (ROOT / "evaluation" / "retrieval-queries.csv").open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def main() -> int:
    items, by_code = load_taxonomy()
    check_cycle(by_code)
    docs, titles = check_documents(by_code)
    questions = load_questions(by_code)
    check_eval(by_code, titles)
    ids = load_id_map()

    leaf = [c for c in by_code if not any(x.get("parentCode") == c for x in by_code.values())]
    if not 20 <= len(leaf) <= 30:
        err(f"叶子知识点应为 20～30 个，当前 {len(leaf)} 个")
    if not 10 <= len(docs) <= 20:
        err(f"资料应为 10～20 份，当前 {len(docs)} 份")
    if not 60 <= len(questions) <= 100:
        err(f"题目应为 60～100 道，当前 {len(questions)} 道")
    if not ids:
        warn("knowledge-point-ids.csv 还没有填数字 id，题库 JSON 将带 knowledgePointCodes；"
             "导入知识点树后补齐 id 再重跑即可生成正式导入 JSON")

    report = build_outputs(by_code, docs, questions, ids)

    print("=== 内容体检 ===")
    for k, v in report.items():
        print(f"{k}：{v}")
    if warnings:
        print("\n--- 提醒 ---")
        for w in warnings:
            print("·", w)
    if errors:
        print("\n--- 错误 ---")
        for e in errors:
            print("×", e)
        print(f"\n共 {len(errors)} 个错误，请先修复再导入。")
        return 1
    print("\n校验通过，导入文件已生成到 knowledge/math1/import/。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
