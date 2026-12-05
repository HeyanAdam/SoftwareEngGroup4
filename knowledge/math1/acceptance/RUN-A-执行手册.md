# A 侧知识库导入与验收执行手册

> 适用：数学一知识库（43 节点 / 25 叶子 / 10 篇文档 / 60 题 / 30 条评测）
> 内容资产已完成，脚本校验 **0 错误**；本文档负责把资产落进真实环境并把验收表填满。

## 0. 前置检查（缺一条后面必然失败）

| 依赖 | 检查方式 | 现状 |
|---|---|---|
| 后端 8080 | `curl http://localhost:8080/api/v1/health` 返回成功 | 未启动 |
| MySQL 3306 | `Test-NetConnection localhost -Port 3306` | 未启动 |
| 管理员 token | 浏览器登录 → Local Storage → `kaoyan_access_token` | 待取 |
| MinIO 9000 | `Test-NetConnection localhost -Port 9000` | 未启用（上传会降级失败） |
| Milvus 19530 | `curl http://localhost:9091/healthz` | 未启用（无切片可检索） |
| Embedding | `deploy/.env` 的 `EMBEDDING_API_KEY` 有效 | 已就绪，`text-embedding-v3` 实测返回 1024 维 |

向量与文档这两步依赖 MinIO / Milvus，属于成员 B 的环境交付；知识点和题库只依赖 MySQL，可以先行。

## 1. 资产体检

```powershell
python knowledge/math1/tools/build_import.py
```

预期：`知识点节点：43 / 叶子知识点：25 / 资料 10 / 题目 60 / 评测问题 30`，最后一行 `校验通过`。
若提示「knowledge-point-ids.csv 还没有填数字 id」属正常，第 4 步补。

## 2. 新建知识库

后台「知识库」页新建：名称 `考研数学一`，科目 `数学一`，状态 **发布**。
库未发布时所有文档发布会报「所属知识库未发布，不能发布文档」。

## 3. 拿 token

浏览器登录后台 → F12 → Application → Local Storage → 键 `kaoyan_access_token`，复制值：

```powershell
$env:KAOYAN_TOKEN = "粘贴的 token"
python knowledge/math1/tools/acceptance_cli.py status
```

预期输出含 `角色：['SYSTEM_ADMIN']`、`缺少：无`。角色不对就先在后台给自己提权。

## 4. 导入知识点树并回填 id

```powershell
python knowledge/math1/tools/acceptance_cli.py kp-import
python knowledge/math1/tools/acceptance_cli.py kp-ids
```

预期：`created=43 updated=0 skipped=0 errors=[]`；随后回填 43 行 code→id，并把 `import/documents-manifest.json`、`evaluation/document-smoke-queries.csv` 里的知识点 id 补齐。
回填只做一次，之后重跑不会重复创建（幂等，updated 计数增加属正常）。

## 5. 导入题库

```powershell
python knowledge/math1/tools/acceptance_cli.py q-import
```

该命令会先重跑 `build_import.py` 生成带数字 id 的题库 JSON，再导入。
预期：`created=60 errors=[]`。导入一律落 `DRAFT`，必须走第 6 步才会出现在学生端。

## 6. 逐题审核 + 发布（60 题）

```powershell
python knowledge/math1/tools/acceptance_cli.py q-publish
```

一次跑完，中途失败会停在出错那题并打印接口返回。
预期：`题库共 60 题：本次审核 60 题，发布 60 题`。

## 7. 上传 10 篇文档

打开 `knowledge/math1/import/documents-manifest.json`，逐条照抄到后台上传表单：

| 字段 | 取值来源 | 注意 |
|---|---|---|
| `file` | 相对 `knowledge/math1/` 的路径 | PDF 才有真实页码，本批全是 md |
| `docType` | `KNOWLEDGE_CARD` / `LECTURE` | 与 `source-manifest.csv` 一致 |
| `knowledgePointId` | 第 4 步回填的单个 id | **只能选一个 PRIMARY**，多选会导致切片未绑定、发布失败 |
| `sourceName` | 团队自编 | 台账口径见 `source-manifest.csv` |
| `authority` | `TEAM_REVIEWED` | 自编内容的固定取值 |
| `examYear` | 2026 | — |

每批 3～5 篇，等状态变 `READY` 再传下一批。

## 8. 过发布门禁：每篇跑一次命中测试

```powershell
python knowledge/math1/tools/acceptance_cli.py doc-test
```

做法：`document-smoke-queries.csv` 给了每篇文档一条主查询 + 两条备选，脚本逐篇打检索测试接口，命中即给该文档盖「已测」标记。
预期：`10/10 篇已通过门禁`。
门禁逻辑：检索测试只会给**被命中**的文档打标，所以能不能发布取决于这条查询是否真的命中，而不是有没有点过按钮。

## 9. 发布与撤回验证

后台逐篇点发布（10 篇），再抽 1 篇点撤回，学生端问该知识点确认检索不到，随后恢复发布。
**顺序不能反**：重新解析会清空「已测」标记，发布后再重解析会立刻退回 DRAFT 状态。

## 10. 跑 30 条检索评测

```powershell
python knowledge/math1/tools/acceptance_cli.py eval
```

自动写 `evaluation/retrieval-results.csv`（逐条 Top1/Top5/切片完整性）和 `retrieval-summary.json`（汇总指标），并打印：

- 覆盖内 25 条的 Top5 文档命中率（目标 ≥80%）
- Top1 知识点正确率（目标 ≥70%）
- 范围外 5 条是否明确「未覆盖」、有没有硬答

## 11. 回填验收表

| 回填位置 | 填什么 |
|---|---|
| `acceptance/acceptance-report.md` 第 3 节 | 每行的 `实际` 与 `时间/操作人`，证据用命令输出 |
| 同文件第 4 节 | 三个指标 + 范围外结论，取自第 10 步输出 |
| 同文件第 6 节结论 | 命中率 ≥80% 才把「待填」改成达标 |
| `docs/知识库验收记录.md` | 全库验收结论那一行 |

## 门禁报错对照表

| 报错 | 真实原因 | 处理 |
|---|---|---|
| 当前版本尚未通过检索测试，不能发布 | 这篇没被任何检索命中过 | 第 8 步用它的主查询再跑一次 |
| 文档切片尚未绑定知识点，不能发布 | 选了多个 PRIMARY，或正文里没有知识点名 | 改成单 PRIMARY，重新解析后再测 |
| 文档尚未处理完成（当前状态 PENDING/FAILED） | MinIO 或 Milvus 没起，切片/向量都没生成 | 让 B 起环境后再上传 |
| 文档未绑定 PRIMARY 知识点 | 上传时没选知识点 | 补绑定后重新解析 |
| 所属知识库未发布 | 知识库还是草稿 | 第 2 步把库发布 |
| HTTP 401 / code=11012 | token 过期或不是管理员 | 重取 token，或后台提权 |
