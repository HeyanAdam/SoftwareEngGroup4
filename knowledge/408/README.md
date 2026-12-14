# 408 题库内容资产

本目录是「计算机 408」题库的源文件，按《408 题库采集与 GitHub 提交操作文档》组织，供后端导入题库、刷题、错题、推荐与拍照搜题使用。

> 分支：`content/408-question-bank`　知识点代码来源：`vision-service/knowledge-points.json`（24 个）

## 一、当前完成度

| 科目 | 目标 | 已收录 | 单选 | 综合/计算 |
| --- | ---: | ---: | ---: | ---: |
| 数据结构 | 50 | 50 | 40 | 10 |
| 计算机组成原理 | 50 | 50 | 40 | 10 |
| 操作系统 | 50 | 50 | 40 | 10 |
| 计算机网络 | 50 | 50 | 40 | 10 |
| 合计 | 200 | **200** | **160** | **40** |

- 知识点：24 个全部覆盖，每个至少 5 道（配额见文档第 8 节）。
- 来源：28 道标注 `REAL_EXAM`（可追溯到具体年份/公开来源），172 道 `TEAM_ORIGINAL` 原创练习。
- 去重：已按「题干+选项+答案」哈希与 3-gram 相似度检查，无完全重复。
- 复核：**尚未完成人工双人复核**，`verifiedBy` 均为 `待人工复核`，`review/review-log.csv` 状态为 `PENDING`。

## 二、目录结构

```text
knowledge/408/
├── README.md                     # 本文件
├── sources.md                    # 来源说明、可信度分级、标注口径
├── questions/
│   ├── data-structure.yaml       # 数据结构 50
│   ├── computer-organization.yaml# 计算机组成原理 50
│   ├── operating-system.yaml     # 操作系统 50
│   └── computer-network.yaml     # 计算机网络 50
├── review/
│   ├── source-manifest.csv       # 来源台账（URL、年份、许可备注、是否允许入库）
│   ├── review-log.csv            # 逐题复核记录
│   └── progress.md               # 进度表
└── tools/
    ├── validate_408_questions.py # 本地校验（文档第 13 节全部检查项）
    └── fix_quotes.py             # 批量修正 YAML 标量引号
```

## 三、字段规范

```yaml
- questionCode: Q_408_OS_012        # 全局唯一，格式 Q_408_<科目>_<三位序号>
  subject: "408"                   # 统一 408，不写“专业课”
  subjectArea: "操作系统"           # 四门科目之一
  type: SINGLE_CHOICE              # SINGLE_CHOICE/MULTIPLE_CHOICE/TRUE_FALSE/SHORT_ANSWER/CALCULATION/PROOF
  difficulty: MEDIUM               # EASY/MEDIUM/HARD
  stem: "题干"
  options: {A: "", B: "", C: "", D: ""}   # 选择题必填，非选择题省略
  answer: "B"                      # 必须给出用户可核对的最终答案
  explanation: "解析，需说明依据"
  sourceType: REAL_EXAM            # REAL_EXAM/OPEN_COURSE/LICENSED_BOOK/TEAM_ORIGINAL
  sourceYear: 2024
  sourceQuestionNo: "12"
  sourceName: "2024 年 408 统考真题·第 12 题"
  sourceUrl: "https://…"
  knowledgePointCodes: [KP_408_OS_005]
  verifiedBy: ["待人工复核"]
```

要点：

1. 没有 `COMPREHENSIVE` 类型，408 综合题按内容记为 `CALCULATION` 或 `SHORT_ANSWER`。
2. 严禁 `AI_GENERATED` 来源。
3. `knowledgePointCodes` 只能用现有 24 个 `KP_408_*`。
4. 综合题每题至少挂一个主知识点。

## 四、导入系统时的字段映射

- `subject: "408"` 入库后由后端映射为搜索模块的 `CS408`，源文件里不混用三种科目编码。
- 当前库表无 `sourceUrl/sourceYear` 列，导入时把来源拼进 `source_name`：
  `2024年408统考真题·第12题｜来源：公开教育资料`。
- 题目导入字段为 `questionCode / subject / type / difficulty / stem / options(对象) / answer / explanation / sourceName / knowledgePoints[{id, relationType}]`，本仓库写的是 `knowledgePointCodes`，由导入脚本换成数字 id（与 `knowledge/math1` 的做法一致）。
- 导入后一律落 `DRAFT`，需在后台逐题「审核通过 + 发布」。

## 五、本地校验

```powershell
pip install pyyaml
python knowledge/408/tools/validate_408_questions.py knowledge/408/questions
```

校验内容：可解析、总数 200、每科 50、单选 40、`questionCode` 唯一、必填字段非空、选择题 A~D 与答案合法、知识点代码合法、24 个知识点全覆盖且各 ≥5 道、无 `AI_GENERATED`、`REAL_EXAM` 带年份与题号。

## 六、已知边界

1. 原始 PDF/网页快照不入库，只在本地 `D:\Myself\408-sources\` 保管；仓库只提交结构化题目与来源元数据。
2. 28 道 `REAL_EXAM` 中部分题号标注为「网络部分（题号待复核）」，需复核人对照原卷补齐。
3. `TEAM_ORIGINAL` 为按 408 大纲与历年考点编写的原创练习题，不得当作真题对外宣称。
4. 题目图片、公式上下标未做 OCR 校对，涉及图形的题已改写为文字可独立作答的形式。
