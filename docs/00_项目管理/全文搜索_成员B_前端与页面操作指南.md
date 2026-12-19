# 全文搜索：成员 B 前端与页面操作指南

> **历史记录（2026-12-19）**：本文是全文搜索阶段的设计/操作记录，正文保留历史内容；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。已过时项：前端 `search.mock.ts` 已删除，始终调用真实接口；联想去掉 `RECENT_SEARCH` / `HOT_SEARCH`，只保留 `KNOWLEDGE_POINT` / `DOCUMENT` / `CORRECTION`；`SearchProperties.hotSearchDays` 配置已移除，首页热词为前端静态常量 `HOT_SEARCH_KEYWORDS`；最近搜索仅存本地 `sa_search_recent`；结果抽屉只展示摘要，“开始练习”仅打开抽屉；“问 AI”跳转带的 `q` 当前尚未被 `ChatPage` 消费；旧 `/search` 重定向到 `/learn/docs` 对应路由并保留 query。

> 项目：AI 考研导学系统  
> 角色：全文搜索前端与页面验收负责人  
> 分支：`feat/search-frontend`  
> PR 目标：`integration/fulltext-search`  
> 远端：`https://github.com/HeyanAdam/SoftwareEngGroup4`

开始开发前必须阅读并确认：

- [全文搜索_两人合作契约.md](./全文搜索_两人合作契约.md)
- [全文搜索_两人分工与GitHub操作指南.md](./全文搜索_两人分工与GitHub操作指南.md)
- [全文搜索_单人操作手册与GitHub流程.md](./全文搜索_单人操作手册与GitHub流程.md)

## 1. 你的职责

你负责搜索功能的全部前端体验：

- `/search` 路由和侧边栏“资料搜索”入口。
- 搜索首页和搜索结果两种状态。
- 300 ms 联想防抖。
- 类型、科目、知识点和排序筛选。
- URL 状态同步。
- 搜索结果卡片和高亮摘要。
- 加载、空、错误、无权限和当前科目暂无内容状态。
- 响应式、键盘操作和基础无障碍。
- 前端 mock、单元测试、构建和页面截图。
- 联调验收记录。

你主要修改：

```text
frontend/src/features/search/**
frontend/src/app/router/index.ts
frontend/src/app/layouts/MainLayout.vue
frontend/src/shared/**（仅在确需公共组件时）
docs/00_项目管理/全文搜索_联调验收记录.md
docs/00_项目管理/evidence/fulltext-search/**
```

不要修改：

```text
backend/src/main/java/com/group4/kaoyan/modules/search/**
backend/src/main/resources/elasticsearch/**
deploy/docker-compose.yml
deploy/.env.example
```

## 2. 开工前检查

```powershell
git remote -v
git status --short
```

要求：

- 远端为 `HeyanAdam/SoftwareEngGroup4`。
- 当前无关改动已经提交或单独 stash。
- 不使用 `git add .`。
- 不直接向 `main` 推送。

从合作契约确认以下字段：

```text
q
type
subjectCode
knowledgePointId
sort
cursor
size
items
nextCursor
hasMore
suggestion
titleHighlight
snippet
```

如果后端字段与契约不一致，先在组内提出，不要在前端私自改名兼容。

## 3. 创建分支

仓库管理员创建集成分支后：

```powershell
git fetch origin
git switch integration/fulltext-search
git pull --ff-only origin integration/fulltext-search
git switch -c feat/search-frontend
git push -u origin feat/search-frontend
```

## 4. 页面目标

侧边栏只增加“资料搜索”入口，搜索结果不放进侧边栏。

### 4.1 `/search` 无关键词

```text
┌────────────────────────────────────────────────────┐
│                    资料搜索                        │
│        搜索已发布的讲义、知识卡和练习题            │
│                                                    │
│ [ 搜索知识点、资料或题目，例如：拉格朗日定理  🔍 ]│
│                                                    │
│ 最近搜索：极限计算  二重积分  全概率公式           │
│ 热门搜索：拉格朗日中值定理  线性方程组  二次型      │
└────────────────────────────────────────────────────┘
```

### 4.2 `/search?q=关键词`

```text
┌────────────────────────────────────────────────────┐
│ [ 拉格朗日中值定理                           🔍 ] │
├────────────────────────────────────────────────────┤
│ 全部资料 | 讲义 | 知识卡 | 练习题                  │
│ 科目：全部 / 数学一 / 408   排序：相关度           │
├────────────────────────────────────────────────────┤
│ [讲义] 拉格朗日中值定理及应用                      │
│ ……函数在闭区间连续、开区间可导时，存在……          │
│ 数学一 · 导数与微分 · 第 12 页   [查看资料] [问AI]│
├────────────────────────────────────────────────────┤
│ [练习题] 下列函数满足定理条件的是……                │
│ 难度：中等 · [开始练习]                            │
└────────────────────────────────────────────────────┘
```

搜索后仍在 `/search` 页面，只切换为结果状态，不跳转到独立结果路由。

## 5. 实施步骤

### 5.1 M1：建立类型和 API（原含 mock，2026-12-19 已移除）

建议目录：

```text
frontend/src/features/search/
├── SearchPage.vue
├── search.api.ts
├── search.types.ts
├── SearchLandingState.vue
├── SearchResultList.vue
├── SearchResultCard.vue
├── SearchFilters.vue
├── SearchSuggestionList.vue
└── components/
    ├── SearchBox.vue
    ├── HighlightText.vue
    └── SearchAsyncState.vue
```

2026-12-19 更新：前端 mock 已删除（`search.mock.ts` 不再存在），搜索页始终调用真实接口，字段仍必须遵守合作契约；下文其余段落若提及 `search.mock.ts`，仅作历史记录。

### 5.2 M2：增加路由和侧边栏

修改：

```text
frontend/src/app/router/index.ts
frontend/src/app/layouts/MainLayout.vue
```

新增：

```text
路由：/search
导航名称：资料搜索
```

搜索结果不能出现在侧边栏。

### 5.3 M3：实现搜索首页

无 `q` 参数时：

- 居中搜索框。
- 搜索说明。
- 最近搜索。
- 热门搜索。
- 当前科目入口。

输入框应有可访问标签：

```text
搜索课程资料
```

### 5.4 M4：实现搜索输入和联想

要求：

- 少于 2 个字符不请求联想。
- 联想使用 300 ms 防抖。
- 联想请求不能阻塞用户继续输入。
- 使用 request sequence 或 `AbortController` 丢弃过期响应。
- 按回车或点击按钮才提交完整搜索。
- 搜索词去除前后空格。
- 空关键词不请求结果。
- 支持键盘上下选择和回车确认联想项。

建议交互：

```text
输入“拉格”并停顿 300 ms
→ 请求 suggestions
→ 下拉显示知识点和文档标题

按回车
→ 更新 URL 的 q 参数
→ 请求 /api/v1/search
→ 显示结果
```

### 5.5 M5：实现筛选和 URL 状态

筛选：

- 全部资料。
- 讲义。
- 知识卡。
- 练习题。
- 全部科目。
- 数学一。
- 408，导入后才显示。
- 知识点。
- 相关度、最新更新、题目难度。

URL 示例：

```text
/search?q=拉格朗日&type=ALL&subjectCode=MATH1&sort=relevance
```

要求：

- 刷新后恢复。
- 浏览器前进后退可恢复。
- 清除筛选后同步更新 URL。
- 前端只传参数，不在本地重新过滤全部结果。

### 5.6 M6：实现结果卡

资料结果：

- 类型标签。
- 高亮标题。
- 高亮摘要。
- 科目。
- 知识点。
- 页码。
- “查看资料”。
- “问 AI”。

题目结果：

- 类型标签。
- 题干预览。
- 难度。
- 知识点。
- “开始练习”。

题目结果不得展示答案和解析。

### 5.7 M7：高亮安全渲染

后端预期字段：

```text
titleHighlight
snippet
```

要求：

- 只允许 `<em>` 高亮。
- 使用 `DOMPurify` 清洗。
- 清洗后再使用 `v-html`。
- 不对完整正文做正则高亮。
- 用户关键词不能未转义直接拼接到 HTML。

可封装：

```text
HighlightText.vue
```

### 5.8 M8：分页

后端返回：

```text
nextCursor
hasMore
```

前端要求：

- 首屏不发送 cursor。
- 下一页携带上一页的 `nextCursor`。
- 上一页使用本地游标栈。
- 浏览器后退后能恢复已有结果或重新请求。
- 翻页时新请求使用独立序号，旧响应不能覆盖新页面。

### 5.9 M9：页面状态

必须实现：

| 状态 | 表现 |
|---|---|
| 初始 | 居中搜索框和热门搜索 |
| 联想加载 | 输入框下方小加载提示 |
| 结果加载 | 结果卡骨架屏 |
| 有结果 | 顶部搜索框、筛选和结果 |
| 无结果 | 清空筛选、修改关键词、问 AI |
| 请求失败 | 错误说明和重新搜索 |
| 无权限 | 全站统一无权限提示 |
| 科目暂无内容 | 明确当前只收录哪些科目 |

无结果文案示例：

```text
没有找到“傅里叶变换”的相关资料
当前知识库收录的是数学一资料，暂未收录 408 内容。
[清空筛选] [问 AI]
```

### 5.10 M10：响应式和可访问性

检查宽度：

```text
375px
768px
1440px
```

要求：

- 1440：左侧筛选，右侧结果。
- 768：筛选可折叠或抽屉。
- 375：结果单列，无横向滚动。
- 键盘 Tab 顺序合理。
- 当前侧边栏菜单高亮。
- 正文对比度不低于 4.5:1。
- 可点击区域不小于 44px。
- 状态不能只靠颜色表达。

## 6. 前端测试

至少覆盖：

- URL 恢复关键词和筛选。
- 300 ms 防抖。
- 过期联想请求不覆盖新请求。
- 过期搜索结果不覆盖新页面。
- 高亮 HTML 清洗。
- 正常、空、错误和无权限状态。
- 题目结果不显示答案。
- 下一页游标。
- 搜索词传给 AI 答疑。
- 移动端筛选抽屉。
- 键盘操作。

执行：

```powershell
Set-Location frontend
npm ci
npm test
npm run build
```

## 7. 与成员 A 联调

成员 A 提供真实接口后，逐项确认：

- 请求参数名称一致。
- 响应字段名称一致。
- 空结果结构一致。
- 错误结构一致。
- 高亮标签经过清洗。
- 题目结果没有答案字段。
- `nextCursor` 可继续翻页。

联调记录格式：

```text
测试时间：
浏览器：
页面宽度：
关键词：
筛选：
接口状态：
页面结果：
截图路径：
问题与负责人：
```

不能把 mock 通过算成真实联调通过。

## 8. Git 提交

```powershell
git add frontend/src/features/search
git commit -m "feat(search-ui): 增加搜索首页与结果页"

git add frontend/src/app/router/index.ts
git add frontend/src/app/layouts/MainLayout.vue
git commit -m "feat(search-ui): 增加资料搜索导航入口"

git add docs/00_项目管理/全文搜索_联调验收记录.md
git add docs/00_项目管理/evidence/fulltext-search
git commit -m "test(search): 补充搜索联调与验收证据"
```

提交前检查：

```powershell
git diff --cached --name-only
git status --short
```

看到后端、部署、聊天或推荐文件时，取消暂存：

```powershell
git restore --staged <无关文件路径>
```

不要使用 `git add .`。

## 9. GitHub PR

```powershell
git push
```

使用 GitHub CLI：

```powershell
gh pr create `
  --base integration/fulltext-search `
  --head feat/search-frontend `
  --title "feat(search-ui): 资料搜索页面与交互" `
  --body "## 变更`n- /search 首页与结果页`n- 防抖联想、筛选和高亮`n- 加载、空、错误状态`n`n## 验证`n- [x] npm test`n- [x] npm run build`n- [x] 375/768/1440截图"
```

网页操作：

```text
Base: integration/fulltext-search
Compare: feat/search-frontend
```

PR 必须附：

- 首页截图。
- 结果页与高亮截图。
- 筛选截图。
- 空结果和错误截图。
- 375px 移动端截图。
- `npm test` 和 `npm run build` 结果。
- 真实接口联调通过项。
- 未完成项。

## 10. 验收证据

提交到：

```text
docs/00_项目管理/全文搜索_联调验收记录.md
docs/00_项目管理/evidence/fulltext-search/
├── 01-search-home.png
├── 02-search-results-highlight.png
├── 03-search-filter.png
├── 04-search-empty.png
├── 05-search-error.png
├── 06-mobile-search.png
├── search-api-result.json
└── frontend-build.txt
```

验收记录必须写测试日期、执行人、浏览器、环境、关键词、通过项和未通过项。

## 11. 完成标准

- 侧边栏能进入 `/search`。
- 搜索前和搜索后在同一路由切换。
- 300 ms 防抖和联想可用。
- URL 状态、筛选和排序可用。
- 高亮安全渲染。
- 加载、空、错误、无权限状态完整。
- 375、768、1440 宽度正常。
- 键盘可操作。
- 数一真实接口联调通过。
- 前端测试和构建通过。
- PR 已合并到 `integration/fulltext-search`。

## 12. 最终 PPT 验收责任

B 主责：

- 组件规范化和统一设计 token。
- 搜索首页、结果页和视觉层级。
- 筛选与 URL 状态。
- 加载、空、错误、无权限反馈。
- 375、768、1440 响应式。
- 对比度、键盘操作和无障碍。
- 页面截图和验收证据。

B 与 A 共同验收：

- 300 ms 防抖。
- 联想。
- 高亮。
- 拼写纠正。
- 服务端筛选排序。
- 游标分页。
