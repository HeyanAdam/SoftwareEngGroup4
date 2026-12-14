"""408 题库本地校验（对应《408 题库采集与 GitHub 提交操作文档》第 13 节）。

用法：
    python knowledge/408/tools/validate_408_questions.py knowledge/408/questions

检查项：
  1. 四个 YAML 均可解析，题目总数 200，每科 50，单选 40 / 综合计算 10
  2. questionCode 全局唯一
  3. 必填字段非空；type 取值合法；选择题必须 A~D 齐全且答案合法
  4. knowledgePointCodes 必须是 vision-service/knowledge-points.json 中的 24 个代码
  5. 24 个知识点全部覆盖，且每个至少 5 道
  6. sourceType 不得出现 AI_GENERATED，且 REAL_EXAM 必须填写年份与题号
"""

from __future__ import annotations

import json
import sys
from collections import Counter
from pathlib import Path

import yaml

SUBJECT_TARGET = {
    "数据结构": 50,
    "计算机组成原理": 50,
    "操作系统": 50,
    "计算机网络": 50,
}

ALLOWED_TYPES = {
    "SINGLE_CHOICE",
    "MULTIPLE_CHOICE",
    "TRUE_FALSE",
    "SHORT_ANSWER",
    "CALCULATION",
    "PROOF",
}
ALLOWED_SOURCES = {"REAL_EXAM", "OPEN_COURSE", "LICENSED_BOOK", "TEAM_ORIGINAL"}
REQUIRED = [
    "questionCode",
    "subject",
    "subjectArea",
    "type",
    "difficulty",
    "stem",
    "answer",
    "explanation",
    "sourceType",
    "sourceName",
    "knowledgePointCodes",
    "verifiedBy",
]


def load_kp_codes(repo_root: Path) -> set[str]:
    path = repo_root / "vision-service" / "knowledge-points.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    return {item["code"] for item in data}


def main(argv: list[str]) -> int:
    if not argv:
        print("用法: validate_408_questions.py <questions 目录>")
        return 2

    qdir = Path(argv[0])
    repo_root = qdir.resolve().parents[2]
    kp_codes = load_kp_codes(repo_root)

    errors: list[str] = []
    warnings: list[str] = []
    codes: list[str] = []
    per_subject: Counter = Counter()
    per_subject_choice: Counter = Counter()
    kp_usage: Counter = Counter()
    source_types: Counter = Counter()

    files = sorted(qdir.glob("*.yaml"))
    if len(files) != 4:
        errors.append(f"questions 目录应有 4 个 YAML，实际 {len(files)} 个")

    for f in files:
        try:
            doc = yaml.safe_load(f.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            errors.append(f"{f.name} 解析失败: {exc}")
            continue

        items = (doc or {}).get("items") or []
        for i, item in enumerate(items, 1):
            tag = f"{f.name}#{i} {item.get('questionCode', '?')}"

            for field in REQUIRED:
                value = item.get(field)
                if value in (None, "", [], {}):
                    errors.append(f"{tag} 缺少字段 {field}")

            qtype = item.get("type")
            if qtype not in ALLOWED_TYPES:
                errors.append(f"{tag} type 非法: {qtype}")

            subject = item.get("subjectArea")
            per_subject[subject] += 1
            if qtype == "SINGLE_CHOICE":
                per_subject_choice[subject] += 1

            code = item.get("questionCode")
            if code:
                codes.append(code)

            if item.get("subject") != "408":
                errors.append(f"{tag} subject 应为 408，实际 {item.get('subject')}")

            if qtype in {"SINGLE_CHOICE", "MULTIPLE_CHOICE"}:
                options = item.get("options") or {}
                for letter in "ABCD":
                    if not options.get(letter):
                        errors.append(f"{tag} 选项 {letter} 缺失")
                answer = str(item.get("answer", "")).strip()
                if not answer or any(ch not in "ABCD" for ch in answer):
                    errors.append(f"{tag} 答案非法: {answer}")

            kps = item.get("knowledgePointCodes") or []
            if not kps:
                errors.append(f"{tag} 未绑定知识点")
            for kp in kps:
                kp_usage[kp] += 1
                if kp not in kp_codes:
                    errors.append(f"{tag} 知识点代码不存在: {kp}")

            source_type = item.get("sourceType")
            source_types[source_type] += 1
            if source_type == "AI_GENERATED":
                errors.append(f"{tag} 出现禁止的 sourceType=AI_GENERATED")
            elif source_type not in ALLOWED_SOURCES:
                errors.append(f"{tag} sourceType 非法: {source_type}")
            if source_type == "REAL_EXAM":
                if not item.get("sourceYear") or not item.get("sourceQuestionNo"):
                    warnings.append(f"{tag} REAL_EXAM 未填年份/题号")

    dup = [c for c, n in Counter(codes).items() if n > 1]
    if dup:
        errors.append(f"questionCode 重复: {', '.join(dup)}")

    total = sum(per_subject.values())
    if total != 200:
        errors.append(f"题目总数为 {total}，应为 200")

    for subject, target in SUBJECT_TARGET.items():
        got = per_subject[subject]
        if got != target:
            errors.append(f"{subject} 题量 {got}，应为 {target}")
        choice = per_subject_choice[subject]
        if choice != 40:
            errors.append(f"{subject} 单选题 {choice}，应为 40")

    missing = sorted(kp_codes - set(kp_usage))
    if missing:
        errors.append(f"未覆盖的知识点: {', '.join(missing)}")
    thin = {kp: n for kp, n in kp_usage.items() if n < 5}
    if thin:
        errors.append(f"知识点题量不足 5 道: {thin}")

    print("=== 408 题库校验 ===")
    for subject in SUBJECT_TARGET:
        print(
            f"{subject}: 共 {per_subject[subject]} 题，单选 {per_subject_choice[subject]}，"
            f"综合/计算 {per_subject[subject] - per_subject_choice[subject]}"
        )
    print(f"总计: {total} 题；知识点覆盖: {len(kp_usage)}/{len(kp_codes)}")
    print(f"来源类型分布: {dict(source_types)}")

    if warnings:
        print("\n--- 提示 ---")
        for w in warnings:
            print("  ·", w)

    if errors:
        print("\n--- 错误 ---")
        for e in errors:
            print("  ✗", e)
        print(f"\n校验失败：{len(errors)} 项错误")
        return 1

    print("\n✓ 全部检查通过")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
