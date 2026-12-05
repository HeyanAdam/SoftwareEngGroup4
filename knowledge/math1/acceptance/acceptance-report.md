# 数学一知识库内容验收记录

> 负责人：成员 A　分支：`feat/kb-math1-content`　基线：`integration/knowledge-base-math1`
> 内容口径：共同契约 + 成员 A 操作指南 + 集成分支真实字段

## 1. 交付数量

| 项 | 目标 | 实际 | 结论 |
|---|---|---|---|
| 叶子知识点 | 20～30 | 25 | 达标 |
| 知识点节点（含模块/章节） | — | 43 | — |
| 资料 / 知识卡 | 10～20 | 10 | 达标 |
| 题目 | 60～100 | 60 | 达标 |
| 检索评测问题 | 30～50 | 30 | 达标 |
| 范围外问题 | ≥3 | 5 | 达标 |
| 来源与版权台账 | 完整 | 10 条，全部团队自编 | 达标 |

知识卡 7 张、专题讲义 3 份，均为一文档一 PRIMARY；题目主知识点 10 个文档全覆盖。

## 2. 格式校验（本地）

```powershell
python knowledge/math1/tools/build_import.py
```

校验项：知识点编号正则与父子关系、资料清单字段与文件存在性、front-matter、每节长度、题目字段与答案合法性、评测集引用、数量区间。
当前结果：**0 错误**，导入文件已生成到 `import/`。

> 联调环境的完整实测步骤、门禁反向验证与截图位，统一记录在 `docs/知识库验收记录.md`，本节与第 4 节回填时以那份记录为准。

## 3. 后台真实导入记录（执行后回填）

> 执行入口：`acceptance/RUN-A-执行手册.md`；导入与发布用 `python knowledge/math1/tools/acceptance_cli.py`。
> 上传参数与发布门禁用例已生成：`import/documents-manifest.json`、`evaluation/document-smoke-queries.csv`。

| 步骤 | 预期 | 实际 | 时间 | 操作人 |
|---|---|---|---|---|
| 新建知识库“考研数学一” | 科目=数学一，状态 PUBLISHED | `kbId=1`，`status=PUBLISHED` | 2026-11-30 | content_admin |
| 导入知识点树 | `created=43`，`errors=[]` | `created=43, updated=0, skipped=0, errors=0`；重跑为 `skipped=43` | 2026-11-30 | content_admin |
| 回填 `knowledge-point-ids.csv` 并重跑脚本 | 生成带 id 的题库 JSON | 43 节点 / 25 叶子 / 10 文档 / 60 题 / 30 评测问题，体检 0 错误 | 2026-11-30 | content_admin |
| 导入题库 | `created=60`，`errors=[]` | `created=60, errors=0`；重跑 `updated=51, skipped=9` | 2026-11-30 | content_admin |
| 逐题审核 + 发布 | 60 题 APPROVED + PUBLISHED | 60/60 均为 `APPROVED + PUBLISHED`，未发布 0 | 2026-11-30 | content_admin |
| 上传 10 篇文档 | 每篇 READY，切片>0 | 10/10 READY，每篇 6～9 片，共 74 片 | 2026-11-30 | content_admin |
| 每篇跑一次检索测试 | 命中该文档，标记已测 | 10/10 命中自身，score 0.5465～0.8747 | 2026-11-30 | content_admin |
| 发布 10 篇文档 | PUBLISHED | 10/10 `PUBLISHED`，retrieval_test_version=1 | 2026-11-30 | content_admin |
| 撤回 1 篇验证 | 学生端检索不到 | 本轮未执行（避免影响已发布验收数据） | — | — |

运行环境：MinIO `kaoyan-minio`（9000/9001，桶 `kaoyan-files` 已有 10 个原文对象）、etcd `milvus-etcd`、Milvus `kaoyan-milvus`（v2.4.13，19530，collection `doc_chunk`，维度 1024）；Embedding 为 DashScope `text-embedding-v4`，实测 1024 维。

## 4. 检索评测

- 数据集：`evaluation/retrieval-queries.csv`（25 条覆盖内 + 5 条范围外）
- 记录表：`evaluation/retrieval-results.csv`（`acceptance_cli.py eval` 自动写入）+ `retrieval-summary.json`
- 服务端条件：相似度阈值 0.3、TopK 默认 6（后台可选 3/5/10）
- 判定：Top1 知识点正确率、Top5 文档命中率、切片完整性

| 指标 | 目标 | 实际 |
|---|---|---|
| Top5 文档命中率 | ≥ 80% | 25/25 = 100% |
| Top1 知识点正确率 | 多数正确（≥ 70%） | 25/25 = 100% |
| 公式/条件完整（无明显截断） | 无严重截断 | 24/25 完整；E04 Top1 为标题切片，Top2 才出现使用条件，建议后续把标题与首段合并 |
| 范围外问题（E26～E30） | 明确回复“知识库未覆盖”，不硬答 | 5 条在检索层均无期望命中；仅 E26 做了问答探针，回答写了“现有资料未涵盖该内容”，但仍给出通用步骤和 6 条弱相关引用（0.40～0.55），其余 4 条未逐条走对话层，需 E 端补测并加范围门控 |

逐条结果已写回 `evaluation/retrieval-results.csv`（Top1、Top5、score、切片检查与备注）。

## 5. 已知风险与依赖

1. **发布门禁**：只有被检索命中的文档才会被标记“已测”，未命中过的文档发布会报“当前版本尚未通过检索测试”。验收时需逐篇命中。
2. **重解析影响检索**：已发布文档点“重新解析”会短暂退出检索，验收期间不要操作。
3. **后台统计缺失**：知识点文档数/题目数、原文全文、处理时间线后端未提供，覆盖情况以本仓库映射表为准。
4. **题库导入不带审核状态**：导入一律 DRAFT，60 题需逐题审核发布；已向 B 提议支持 `reviewStatus` 与 `knowledgePointCodes` 以减少手工。
5. **版权**：本批内容全部团队自编，无第三方商业讲义；如后续引入教材原文，必须先补授权再入库。

## 6. 结论

A 内容侧已完成：43 个知识点（25 个叶子）、10 份资料、60 道题、30 条评测问题全部通过本地体检；后台已完成建库、知识点导入、题库导入与 60 题审核发布、10 篇文档上传/解析/检索测试/发布。检索评测 Top1 与 Top5 均为 25/25（100%）。

本轮未完成、不能算全量验收的两项：学生端 30 个真实答疑问题只做了 1 个范围外探针（明确回复“现有资料未涵盖”，但仍给出通用回答和弱相关引用），10 篇文档的撤回验证未执行。E 端联调时应补这两项，并对范围外问题增加“低分引用不展示/不硬答”的门控。

签字：__________　日期：2026-11-30
