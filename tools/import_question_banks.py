"""Import the math-1 and CS408 question assets through the admin APIs.

Requires:
  KAOYAN_TOKEN: a SYSTEM_ADMIN access token
  KAOYAN_BASE_URL: backend root, default http://127.0.0.1:8080

The script is idempotent. Both math-1 (60 questions) and CS408 (200 questions)
are approved and published after import so the two student practice banks and
mock-paper assembly share the same ready-to-use question pool.
"""

from __future__ import annotations

import json
import os
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

import yaml

ROOT = Path(__file__).resolve().parents[1]
BASE_URL = os.environ.get("KAOYAN_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
TOKEN = os.environ.get("KAOYAN_TOKEN", "").strip()


def api(method: str, path: str, payload: Any | None = None,
        params: dict[str, Any] | None = None) -> Any:
    url = BASE_URL + path
    if params:
        url += "?" + urllib.parse.urlencode(params)
    data = None
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("Authorization", f"Bearer {TOKEN}")
    if data is not None:
        request.add_header("Content-Type", "application/json; charset=utf-8")
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            body = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", "replace")[:500]
        raise RuntimeError(f"{method} {path}: HTTP {error.code} {detail}") from error
    if body.get("code") != 0:
        raise RuntimeError(f"{method} {path}: code={body.get('code')} {body.get('message')}")
    return body.get("data")


def load_math_knowledge_points() -> list[dict[str, Any]]:
    payload = json.loads(
        (ROOT / "knowledge/math1/import/knowledge-points.json").read_text(encoding="utf-8")
    )
    return payload["items"] if isinstance(payload, dict) else payload


def load_408_knowledge_points() -> list[dict[str, Any]]:
    source = json.loads(
        (ROOT / "vision-service/knowledge-points.json").read_text(encoding="utf-8")
    )
    items = []
    for index, item in enumerate(source, 1):
        items.append({
            "code": item["code"],
            "subject": "CS408",
            "name": item["name"],
            "aliases": item.get("aliases", []),
            "sort": index,
            "status": 1,
        })
    return items


def import_questions(items: list[dict[str, Any]], batch_size: int = 50) -> dict[str, int]:
    total = {"created": 0, "updated": 0, "skipped": 0, "errors": 0}
    for offset in range(0, len(items), batch_size):
        result = api(
            "POST",
            "/api/v1/admin/questions/import",
            items[offset:offset + batch_size],
        )
        total["created"] += int(result.get("created", 0))
        total["updated"] += int(result.get("updated", 0))
        total["skipped"] += int(result.get("skipped", 0))
        total["errors"] += len(result.get("errors") or [])
    return total


def build_question(payload: dict[str, Any], subject: str,
                   id_by_code: dict[str, int]) -> dict[str, Any]:
    codes = payload.get("knowledgePointCodes") or []
    links = []
    for index, code in enumerate(codes):
        if code not in id_by_code:
            raise RuntimeError(f"{payload.get('questionCode')} 引用了不存在的知识点 {code}")
        links.append({
            "id": id_by_code[code],
            "relationType": "PRIMARY" if index == 0 else "RELATED",
        })
    raw_options = payload.get("options")
    options = (
        {str(key): str(value) for key, value in raw_options.items()}
        if isinstance(raw_options, dict) else raw_options
    )
    return {
        "questionCode": payload["questionCode"],
        "subject": subject,
        "type": payload["type"],
        "difficulty": payload["difficulty"],
        "stem": payload["stem"],
        "options": options,
        "answer": payload["answer"],
        "explanation": payload["explanation"],
        "sourceName": payload.get("sourceName") or "团队题库",
        "knowledgePoints": links,
    }


def fetch_question_ids(subject: str) -> list[tuple[int, str, str]]:
    page = api("GET", "/api/v1/admin/questions", params={
        "subject": subject,
        "page": 1,
        "size": 500,
    })
    return [
        (int(item["id"]), str(item.get("reviewStatus") or ""), str(item.get("publishStatus") or ""))
        for item in (page.get("list") or [])
    ]


def approve_and_publish_bank(subject: str) -> tuple[int, int]:
    approved = published = 0
    for question_id, review_status, publish_status in fetch_question_ids(subject):
        if review_status != "APPROVED":
            api("POST", f"/api/v1/admin/questions/{question_id}/approve")
            approved += 1
        if publish_status != "PUBLISHED":
            api("POST", f"/api/v1/admin/questions/{question_id}/publish")
            published += 1
    return approved, published


def main() -> None:
    if not TOKEN:
        raise SystemExit("缺少 KAOYAN_TOKEN")

    math_kps = load_math_knowledge_points()
    cs408_kps = load_408_knowledge_points()
    kp_result = api("POST", "/api/v1/admin/knowledge-points/import",
                    {"items": math_kps + cs408_kps})
    print("知识点导入:", kp_result)

    math_rows = api("GET", "/api/v1/admin/knowledge-points",
                    params={"subject": "数学一", "tree": "false"})
    cs408_rows = api("GET", "/api/v1/admin/knowledge-points",
                     params={"subject": "CS408", "tree": "false"})
    id_by_code = {
        row["code"]: int(row["id"])
        for row in (math_rows + cs408_rows)
        if row.get("code") and row.get("id")
    }

    math_source = json.loads(
        (ROOT / "knowledge/math1/import/questions-import.json").read_text(encoding="utf-8")
    )
    math_questions = [
        build_question(item, "数学一", id_by_code)
        for item in math_source
    ]

    cs408_questions: list[dict[str, Any]] = []
    for path in sorted((ROOT / "knowledge/408/questions").glob("*.yaml")):
        payload = yaml.safe_load(path.read_text(encoding="utf-8"))
        items = payload["items"] if isinstance(payload, dict) else payload
        cs408_questions.extend(build_question(item, "CS408", id_by_code) for item in items)

    math_result = import_questions(math_questions)
    cs408_result = import_questions(cs408_questions)
    print("数一题目导入:", len(math_questions), math_result)
    print("408 题目导入:", len(cs408_questions), cs408_result)

    math_approved, math_published = approve_and_publish_bank("数学一")
    print(f"数一审核发布: approved={math_approved}, published={math_published}")
    cs408_approved, cs408_published = approve_and_publish_bank("CS408")
    print(f"408 审核发布: approved={cs408_approved}, published={cs408_published}")

    try:
        api("POST", "/api/v1/admin/search/reindex", {"target": "QUESTION"})
        print("题目搜索索引重建已触发")
    except RuntimeError as error:
        # 题库落库与刷题不依赖 ES；重建失败时给出明确告警，不能把已完成的数据导入说成失败。
        print(f"警告：题目已导入，但搜索索引暂未重建：{error}")


if __name__ == "__main__":
    main()
