"""A 侧知识库导入 / 发布 / 检索验收的命令行工具。

前置：
    1. 后端已启动，且当前账号是 SYSTEM_ADMIN（或 CONTENT_OPERATOR + DATA_AUDITOR）。
    2. 从浏览器登录后拿到 token：登录后 DevTools → Application → Local Storage
       → 键 kaoyan_access_token，复制值即可（有效期 30 天）。
    3. 文档上传需要 MinIO 已启用；向量检索需要 Milvus + Embedding Key 已生效。

用法（PowerShell）：
    $env:KAOYAN_TOKEN = "粘贴 token"
    python knowledge/math1/tools/acceptance_cli.py status
    python knowledge/math1/tools/acceptance_cli.py kp-import      # 导入 43 个知识点
    python knowledge/math1/tools/acceptance_cli.py kp-ids         # 回填 code->id，刷新上传包
    python knowledge/math1/tools/acceptance_cli.py q-import       # 重跑脚本 + 导入 60 题
    python knowledge/math1/tools/acceptance_cli.py q-publish      # 60 题逐条审核 + 发布
    python knowledge/math1/tools/acceptance_cli.py doc-test       # 每篇文档跑一次命中测试
    python knowledge/math1/tools/acceptance_cli.py eval           # 30 条评测并回填结果表
    python knowledge/math1/tools/acceptance_cli.py eval --check   # 只读，不写文件

后端地址默认 http://localhost:8080，可用 $env:KAOYAN_BASE_URL 覆盖。
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE_URL = os.environ.get("KAOYAN_BASE_URL", "http://localhost:8080").rstrip("/")
TOKEN = os.environ.get("KAOYAN_TOKEN", "").strip()
SUBJECT = "数学一"

F_KPS = ROOT / "import" / "knowledge-points.json"
F_QUESTIONS = ROOT / "import" / "questions-import.json"
F_IDS = ROOT / "taxonomy" / "knowledge-point-ids.csv"
F_MANIFEST = ROOT / "import" / "documents-manifest.json"
F_SMOKE = ROOT / "evaluation" / "document-smoke-queries.csv"
F_QUERIES = ROOT / "evaluation" / "retrieval-queries.csv"
F_RESULTS = ROOT / "evaluation" / "retrieval-results.csv"
F_SUMMARY = ROOT / "evaluation" / "retrieval-summary.json"


class ApiError(RuntimeError):
    pass


def _field(obj: dict, *names, default=None):
    for name in names:
        if name in obj and obj[name] is not None:
            return obj[name]
    return default


def api(method: str, path: str, body: str | None = None, params: dict | None = None) -> dict:
    url = BASE_URL + path
    if params:
        from urllib.parse import urlencode

        url += "?" + urlencode(params)
    data = body.encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Authorization", f"Bearer {TOKEN}")
    if data is not None:
        req.add_header("Content-Type", "application/json; charset=utf-8")
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "ignore")[:300]
        raise ApiError(f"{method} {path} → HTTP {e.code}：{detail}") from e
    except urllib.error.URLError as e:
        raise ApiError(f"{method} {path} 连不上 {BASE_URL}（后端没起？）：{e.reason}") from e

    if payload.get("code") != 0:
        raise ApiError(f"{method} {path} → code={payload.get('code')} {payload.get('message')}")
    return payload.get("data")


def require_token() -> None:
    if not TOKEN:
        raise SystemExit("缺少 token：先设置 $env:KAOYAN_TOKEN，或传 --token")


def cmd_status() -> None:
    me = api("GET", "/api/v1/auth/me")
    print(f"账号：{_field(me, 'username')}　角色：{_field(me, 'roles')}")
    perms = _field(me, "permissions") or []
    need = {"kb:create", "doc:upload"}
    missing = need - set(perms)
    print(f"权限数：{len(perms)}　缺少：{sorted(missing) if missing else '无'}")
    if missing:
        print("！当前账号权限不足，后台导入会被拒绝。")


def cmd_kp_import() -> None:
    text = F_KPS.read_text(encoding="utf-8")
    data = api("POST", "/api/v1/admin/knowledge-points/import", body=text)
    print(
        f"知识点导入：created={_field(data, 'created')} updated={_field(data, 'updated')} "
        f"skipped={_field(data, 'skipped')} errors={_field(data, 'errors')}"
    )


def cmd_kp_ids() -> None:
    rows = api("GET", "/api/v1/admin/knowledge-points", params={"subject": SUBJECT, "tree": "false"})
    if not isinstance(rows, list):
        raise ApiError("知识点列表返回结构不是数组，检查 tree=false 参数")

    mapping = {_field(r, "code"): _field(r, "id") for r in rows if _field(r, "code")}
    F_IDS.write_text(
        "code,id\n" + "".join(f"{code},{kid}\n" for code, kid in sorted(mapping.items())),
        encoding="utf-8",
    )
    print(f"已回填 {len(mapping)} 个 code→id 到 {F_IDS.relative_to(ROOT.parent.parent)}")

    if F_MANIFEST.exists():
        manifest = json.loads(F_MANIFEST.read_text(encoding="utf-8"))
        for item in manifest:
            item["knowledgePointId"] = mapping.get(item["knowledgePointCode"])
        F_MANIFEST.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
        print("上传包 documents-manifest.json 已带上知识点 id")

    if F_SMOKE.exists():
        with F_SMOKE.open(encoding="utf-8-sig", newline="") as f:
            smoke = list(csv.DictReader(f))
        for row in smoke:
            row["kp_id"] = mapping.get(row["kp_code"], "") or ""
        with F_SMOKE.open("w", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=list(smoke[0].keys()))
            writer.writeheader()
            writer.writerows(smoke)
        print("发布门禁用例 document-smoke-queries.csv 已带上知识点 id")


def cmd_q_build() -> None:
    subprocess.run(
        [sys.executable, str(ROOT / "tools" / "build_import.py")],
        cwd=ROOT.parent.parent,
        check=True,
    )


def cmd_q_import() -> None:
    text = F_QUESTIONS.read_text(encoding="utf-8")
    if "knowledgePointCodes" in text:
        raise SystemExit("题库 JSON 还是 code 版本：先跑 kp-ids 再跑 q-build")
    data = api("POST", "/api/v1/admin/questions/import", body=text)
    print(
        f"题库导入：created={_field(data, 'created')} updated={_field(data, 'updated')} "
        f"skipped={_field(data, 'skipped')} errors={_field(data, 'errors')}"
    )


def cmd_q_publish() -> None:
    questions = api(
        "GET", "/api/v1/admin/questions", params={"page": 1, "size": 200, "subject": SUBJECT}
    )
    items = _field(questions, "list") or []
    if not items:
        raise ApiError("题库列表为空，先跑 q-import")

    approved = published = 0
    for q in items:
        qid = _field(q, "id")
        if _field(q, "reviewStatus", "review_status") != "APPROVED":
            api("POST", f"/api/v1/admin/questions/{qid}/approve")
            approved += 1
            if approved % 10 == 0:
                print(f"  已审核 {approved} 题…")
        if _field(q, "publishStatus", "publish_status") != "PUBLISHED":
            api("POST", f"/api/v1/admin/questions/{qid}/publish")
            published += 1
    print(f"题库共 {len(items)} 题：本次审核 {approved} 题，发布 {published} 题")


def _retrieval_test(query: str, top_k: int = 5) -> list[dict]:
    kb_id = get_kb_id()
    body = json.dumps({"query": query, "topK": top_k, "subject": SUBJECT}, ensure_ascii=False)
    data = api("POST", f"/api/v1/admin/knowledge-bases/{kb_id}/retrieval-test", body=body)
    return _field(data, "items") or []


_KB_CACHE: dict[str, int] = {}


def get_kb_id() -> int:
    if "id" in _KB_CACHE:
        return _KB_CACHE["id"]
    kbs = api("GET", "/api/v1/admin/knowledge-bases", params={"page": 1, "size": 50})
    items = _field(kbs, "list") or []
    for kb in items:
        if _field(kb, "subject") == SUBJECT:
            _KB_CACHE["id"] = _field(kb, "id")
            print(f"使用知识库：{_field(kb, 'name')}（id={_KB_CACHE['id']}）")
            return _KB_CACHE["id"]
    raise ApiError("没有找到科目为「数学一」的知识库，先在后台新建并发布")


def _doc_names(items: list[dict]) -> list[str]:
    return [_field(i, "documentName", "document_name", default="") for i in items]


def cmd_doc_test() -> None:
    with F_SMOKE.open(encoding="utf-8-sig", newline="") as f:
        smoke = list(csv.DictReader(f))

    failed: list[str] = []
    for row in smoke:
        title = row["title"]
        candidates = [row["primary_query"]] + [
            alt for alt in row["alt_query"].split(" / ") if alt.strip()
        ]
        hit = False
        for query in [c for c in candidates if c.strip()]:
            items = _retrieval_test(query, top_k=5)
            names = _doc_names(items)
            if any(title in name for name in names):
                print(f"  [命中] {title:<14} ← 「{query}」　Top5={names}")
                hit = True
                break
        if not hit:
            failed.append(title)
            print(f"  [未命中] {title:<14}　试了 {len(candidates)} 条查询都没有命中")

    print(f"\n检索测试完成：{len(smoke) - len(failed)}/{len(smoke)} 篇已通过门禁")
    if failed:
        print("未通过：" + "、".join(failed))
        print("排查顺序：Milvus 是否起来 → 该文档切片是否含知识点 → 该文档是否 READY")
        raise SystemExit(1)


def cmd_eval(check_only: bool = False) -> None:
    with F_QUERIES.open(encoding="utf-8-sig", newline="") as f:
        queries = list(csv.DictReader(f))
    kp_ids = {}
    if F_IDS.exists():
        with F_IDS.open(encoding="utf-8-sig", newline="") as f:
            kp_ids = {row["code"]: int(row["id"]) for row in csv.DictReader(f) if row["id"]}

    rows: list[dict[str, object]] = []
    covered_hits = 0
    covered_total = 0
    for q in queries:
        qid = q["id"]
        expected_doc = q["expected_document"].strip()
        expected_kp = q["expected_knowledge_point"].strip()
        items = _retrieval_test(q["question"].strip(), top_k=5)
        names = _doc_names(items)
        first = items[0] if items else {}
        top1_doc = _field(first, "documentName", "document_name", default="") or ""
        top1_kp = _field(first, "knowledgePointId", "knowledge_point_id", default=0) or 0
        top1_score = _field(first, "score", default="")

        if not expected_doc:
            note = "范围外问题" if not items else f"范围外问题却命中 {len(items)} 条"
            row = {
                "id": qid,
                "top1_kp_correct": "NA",
                "top1_score": f"{top1_score:.3f}" if isinstance(top1_score, (int, float)) else "",
                "top5_doc_hit": "应无引用" if not items else "有引用",
                "snippet_complete": "NA",
                "note": note,
            }
        else:
            covered_total += 1
            kp_ok = str(top1_kp) == str(kp_ids.get(expected_kp, ""))
            doc_hit = any(expected_doc in name for name in names[:5])
            if doc_hit:
                covered_hits += 1
            snippet = _field(first, "snippet", default="") or ""
            complete = "是" if len(snippet) >= 40 and not snippet.rstrip().endswith(("…", "...")) else "需人工看"
            row = {
                "id": qid,
                "top1_kp_correct": "是" if kp_ok else "否",
                "top1_score": f"{top1_score:.3f}" if isinstance(top1_score, (int, float)) else "",
                "top5_doc_hit": "是" if doc_hit else "否",
                "snippet_complete": complete,
                "note": f"期望 {expected_doc}；Top5={names}",
            }
        rows.append(row)

    hit_rate = (covered_hits / covered_total * 100) if covered_total else 0.0
    kp_rate = (
        sum(1 for r in rows if r["top1_kp_correct"] == "是") / covered_total * 100 if covered_total else 0.0
    )
    print(f"\n覆盖内 {covered_total} 条：Top5 文档命中 {covered_hits} 条 → {hit_rate:.1f}%（目标 ≥80%）")
    print(f"Top1 知识点正确率 {kp_rate:.1f}%（目标 ≥70%）")

    if not check_only:
        with F_RESULTS.open("w", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(
                f,
                fieldnames=["id", "top1_kp_correct", "top1_score", "top5_doc_hit", "snippet_complete", "note"],
            )
            writer.writeheader()
            writer.writerows(rows)
        F_SUMMARY.write_text(
            json.dumps(
                {
                    "covered_total": covered_total,
                    "top5_doc_hit_rate": round(hit_rate, 2),
                    "top1_kp_accuracy": round(kp_rate, 2),
                    "rows": rows,
                },
                ensure_ascii=False,
                indent=2,
            ),
            encoding="utf-8",
        )
        print(f"已写出 {F_RESULTS.relative_to(ROOT.parent.parent)} 与 {F_SUMMARY.name}")

    if hit_rate < 80:
        print("！Top5 命中率未达标，先把未命中的文档修好再回填验收报告")


def main() -> int:
    parser = argparse.ArgumentParser(description="A 侧知识库导入/发布/检索验收")
    parser.add_argument("command", choices=[
        "status", "kp-import", "kp-ids", "q-build", "q-import", "q-publish", "doc-test", "eval"
    ])
    parser.add_argument("--token", default="")
    parser.add_argument("--check", action="store_true", help="eval 只打印不写文件")
    args = parser.parse_args()

    global TOKEN
    if args.token:
        TOKEN = args.token

    handlers = {
        "status": cmd_status,
        "kp-import": cmd_kp_import,
        "kp-ids": cmd_kp_ids,
        "q-build": cmd_q_build,
        "q-import": cmd_q_import,
        "q-publish": cmd_q_publish,
        "doc-test": cmd_doc_test,
    }
    try:
        if args.command == "eval":
            require_token()
            cmd_eval(check_only=args.check)
        else:
            require_token()
            handlers[args.command]()
    except ApiError as e:
        print(f"失败：{e}")
        return 1
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    raise SystemExit(main())
