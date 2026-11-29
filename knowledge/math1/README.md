# 数学一知识库内容资产（成员 A）

本目录是“考研数学一”知识库的内容源文件，按《共同契约》与集成分支**当前真实后端字段**编写，可直接用于后台导入。

## 数量与完成度

| 项 | 目标 | 当前 |
|---|---|---|
| 知识点叶子 | 20～30 | 25（另有 3 个模块根、15 个章节节点，共 43 个节点） |
| 资料 / 知识卡 | 10～20 | 10（7 张知识卡 + 3 份专题讲义） |
| 题目 | 60～100 | 60 |
| 评测问题 | 30～50 | 30（25 条覆盖内 + 5 条范围外） |
| 来源与版权台账 | 完整 | `source-manifest.csv` 10 条，均为团队自编（TEAM_REVIEWED） |

## 目录结构

```text
knowledge/math1/
├── taxonomy/
│   ├── knowledge-points.yaml     # 知识点树（43 节点，25 叶子）
│   └── knowledge-point-ids.csv   # 导入后回填 code→数字 id
├── cards/                        # 知识卡（KNOWLEDGE_CARD）
│   ├── calculus/
│   ├── linear-algebra/
│   └── probability/
├── lectures/                     # 专题讲义（LECTURE）
├── questions/                    # 题库源文件（按模块）
├── evaluation/
│   └── retrieval-queries.csv     # 30 条检索评测集
├── mapping/
│   └── document-knowledge-point.csv
├── source-manifest.csv           # 来源、授权、使用范围
├── import/                       # 脚本生成的导入 JSON（勿手改）
├── tools/
│   └── build_import.py           # 校验 + 生成导入清单
└── acceptance/
    ├── acceptance-report.md      # 验收记录（跑完后补数）
    └── publish-checklist.md      # 单篇发布检查表
```

## 与操作指南不同的地方（按真实实现执行）

1. **知识点导入字段**：只认 `code / subject / name / parentCode / parentId / aliases / description / examRequirement / difficulty / sort / status`。指南中的 `id / module / chapter / prerequisites` 不被后端接收；层级用 `parentCode` 表达，前置关系写在 `description` 里。
2. **知识点编号**：必须满足 `^KP_MATH1_(CALC|LINALG|PROB)_\d{3}$`，即 3 位数字；创建后不可改。
3. **知识卡不能带 YAML front-matter**：后端按纯文本解析，front-matter 会被当成正文切进切片。元数据全部通过后台上传表单填写（`docType / sourceName / sourceUrl / authority / examYear / knowledgePoints`）。
4. **一文档一 PRIMARY**：后端对单 PRIMARY 文档会把所有切片绑到该知识点；多 PRIMARY 时按“知识点名称/别名是否出现在正文”匹配，匹配不到就是未绑定，发布会失败。
5. **切片规则**：`#`/`##` 视为章、`###`～`######` 视为节；块大小 400 字、重叠 80，只有 PDF 有真实页码。因此每节控制在 400 字内，长公式单独成行。
6. **题目导入**：字段为 `questionCode / subject / type / difficulty / stem / options(对象) / answer / explanation / sourceName / knowledgePoints[{id, relationType}]`。导入一律落 `DRAFT`，需在后台逐题“审核通过 + 发布”。本仓库题库源文件写的是 `knowledgePointCodes`，由脚本换成数字 id。
7. **发布门禁**：文档必须 READY、有 PRIMARY、有切片、切片已绑知识点，且**当前版本已通过检索测试**。检索测试只会把“被命中”的文档标记为已测，所以每篇发布前要跑一次能命中它的查询。
8. **后台缺口**：没有批量导入文档、没有原文全文/时间线、没有知识点文档数/题目数统计。覆盖情况以本仓库 `mapping/` 和验收表为准。

## 导入步骤

1. 后台新建知识库“考研数学一”（科目选“数学一”）。
2. 「知识点」页粘贴 `import/knowledge-points.json`，确认返回 `created=43`、`errors` 为空。
3. 调管理端接口拿到每个 code 的数字 id，填入 `taxonomy/knowledge-point-ids.csv`（列 `code,id`）。
4. 重跑脚本生成带 id 的题库 JSON：

```powershell
python knowledge/math1/tools/build_import.py
```

5. 「题库」页粘贴 `import/questions-import.json`，逐题审核、发布。
6. 「文档」页逐篇上传：`docType` 按清单（知识卡用 `KNOWLEDGE_CARD`，讲义用 `LECTURE`），`sourceName` 写“团队自编讲义”，`authority` 选 `TEAM_REVIEWED`，知识点只选**一个**。
7. 等状态变 READY，看「切片」确认每片都有知识点、没有断公式。
8. 先跑一次能命中该文档的检索测试，再发布。
9. 全部发布后按 `evaluation/retrieval-queries.csv` 逐条测，记录 Top1/Top5/相似度，填进验收报告。

## 维护规则

- `code` 与 `questionCode` 一经使用不再修改；中文名称可改。
- 新增知识点只能扩编号，不复用已删编号。
- 修改卡片正文后必须“重新解析”，但**已发布文档重解析会短暂退出检索**，请在低峰期操作。
- 每批上传 3～5 篇，验证通过再继续。
