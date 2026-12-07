# 成员 C：知识库管理后台页面操作指南

> 角色：知识库管理后台页面负责人
>
> 目标：从路由、权限、API、状态管理到页面和测试，完整交付 `/admin/knowledge`
>
> 个人分支：`feat/kb-admin-knowledge`
>
> 分支基线：`integration/knowledge-base-math1`
>
> 协作对象：成员 B（后端 API）、成员 A（内容导入和验收）

---

## 0. 强制协作流程

唯一字段口径：

[知识库建设共同契约与集成分支流程](./知识库建设_00_共同契约与集成分支流程.md)

创建个人分支：

```powershell
git fetch origin
git switch integration/knowledge-base-math1
git pull --ff-only origin integration/knowledge-base-math1
git switch -c feat/kb-admin-knowledge
```

个人 PR 只能提交到：

```text
integration/knowledge-base-math1
```

不得直接向 `main` 提 PR。

B 的 PR 合入后，C 必须把 Mock 切换为真实 API 并完成联调。C 不能等待 A 的正式内容，页面可用 B 的测试数据和 A 的 3～5 份样例资料完成验收。

---

## 1. 你负责的完整部分

你负责知识库后台页面的全部前端工作：

1. 管理后台侧边栏入口。
2. 路由与权限守卫。
3. 知识库 API 客户端。
4. 知识库列表。
5. 文档管理。
6. 上传与状态轮询。
7. 文档详情和切片。
8. 知识点树。
9. 异步处理任务。
10. 检索测试。
11. 发布、撤回、重试和重建向量操作。
12. Loading、Empty、Error、权限状态。
13. 单元测试、组件测试和端到端验收。

你不负责：

- 后端数据表。
- 文档解析和向量化。
- 知识点内容是否正确。
- 题库和实时推荐算法。

---

## 2. 开始前契约对齐

与 B 确认并冻结：

```text
所有接口路径
分页字段
知识库对象
知识点树对象
文档对象
切片对象
状态枚举
错误码
上传是否支持批量
重建向量是否异步
检索测试返回结构
```

未冻结前可以先写 Mock，但字段必须来自共同契约。

---

## 3. 创建分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/kb-admin-knowledge
```

只提交前端页面相关文件：

```text
frontend/src/features/admin/knowledge/**
frontend/src/app/router/index.ts
frontend/src/features/admin/layout/**
frontend/src/features/admin/__tests__/**
```

如果菜单结构在独立组件中，只修改知识库菜单项。

---

## 4. 页面入口和权限

新增后台路由：

```text
/admin/knowledge
```

路由权限：

```text
kb:view
```

侧边栏名称：

```text
知识库管理
```

按钮显隐：

| 操作 | 权限 |
|---|---|
| 进入页面 | `kb:view` |
| 新建知识库 | `kb:create` |
| 删除知识库 | `kb:delete` |
| 上传文档 | `doc:upload` |
| 删除文档 | `doc:delete` |
| 重建向量 | `admin:vector:manage` |

前端显隐只改善体验，后端仍必须鉴权。

---

## 5. 页面整体布局

采用三栏工作台：

```text
顶部：
知识库管理
[刷新] [新建知识库]

左侧：
知识库列表和搜索

右侧：
当前知识库头部
[文档管理] [知识点] [题库] [处理任务] [检索测试]

内容区：
当前标签页
```

建议组件：

```text
AdminKnowledgePage.vue
components/KnowledgeBaseSidebar.vue
components/KnowledgeBaseHeader.vue
components/DocumentTable.vue
components/DocumentDetailDrawer.vue
components/UploadKnowledgeDocumentDialog.vue
components/KnowledgePointTree.vue
components/QuestionTable.vue
components/QuestionEditorDialog.vue
components/QuestionImportDialog.vue
components/ProcessingTaskPanel.vue
components/RetrievalTestPanel.vue
components/DocumentStatusTag.vue
api/knowledgeAdmin.api.ts
types.ts
```

页面状态由单一 Store 或页面组合式状态管理：

```text
knowledgeBases
activeKbId
documents
knowledgePointTree
processingTasks
activeTab
filters
loading
errors
```

避免每个组件各自重复请求同一份知识库数据。

---

## 6. 知识库列表

显示：

```text
名称
科目
公开/私有
文档数
已发布数
失败数
更新时间
```

操作：

- 选择知识库。
- 新建知识库。
- 编辑名称和描述。
- 删除知识库。

空状态：

```text
还没有知识库
[新建考研数学一知识库]
```

有 `kb:create` 权限才显示新建按钮。

---

## 7. 新建知识库对话框

字段：

```text
名称：必填，默认“考研数学一”
科目：必选，默认“数学一”
描述
可见性：默认公开
```

提交成功后：

1. 关闭对话框。
2. 刷新列表。
3. 自动选中新知识库。
4. 提示“知识库已创建”。

同名或重复创建返回错误时保留表单，允许用户修改。

---

## 8. 文档管理页

### 8.1 顶部操作

```text
[上传文档]
[批量导入]
[重建向量]
[刷新]
```

按钮按权限显示。

### 8.2 筛选

```text
关键词
处理状态
发布状态
知识点
文档类型
```

### 8.3 表格列

```text
文件名
文档类型
知识点
切片数
处理状态
发布状态
文件大小
更新时间
操作
```

### 8.4 空状态

```text
当前知识库还没有文档
[上传第一份资料]
```

### 8.5 批量选择

有删除权限时允许勾选，但删除必须显示影响文件数量。

---

## 9. 上传文档对话框

不要只提供一个文件选择框。

字段：

```text
文件：支持多选
科目：默认继承知识库
文档类型：大纲/教材/讲义/真题/知识卡
主要知识点：可多选
来源名称
来源链接
权威级别：官方/学校/团队整理
考试年度
备注
```

上传前校验：

- 文件类型。
- 单文件和总大小。
- 必填知识点。
- 名称长度。

上传中行内展示：

```text
文件名
上传进度
取消
重试
```

不能因为一个文件失败导致整批无反馈。分别显示每个文件的结果。

---

## 10. 处理状态和轮询

状态标签：

| 状态 | 文案 | 类型 |
|---|---|---|
| UPLOADED | 已上传 | INFO |
| PARSING | 解析中 | WARNING |
| SPLITTING | 切片中 | WARNING |
| EMBEDDING | 向量化中 | WARNING |
| READY | 已就绪 | SUCCESS |
| FAILED | 失败 | DANGER |

发布状态：

| 状态 | 文案 |
|---|---|
| DRAFT | 未发布 |
| PUBLISHED | 已发布 |
| ARCHIVED | 已归档 |

轮询要求：

1. 只在存在处理中任务时轮询。
2. 每 3～5 秒一次。
3. 页面隐藏时暂停。
4. 全部进入 READY/FAILED 后停止。
5. 组件卸载后清理定时器。
6. 防止前一次请求未完成时并发重复请求。

---

## 11. 文档详情抽屉

打开后显示：

```text
文档基本信息
来源和版权信息
绑定的知识点
处理状态
发布状态
解析全文
切片列表
错误详情
处理时间线
```

操作：

- 修改知识点绑定。
- 重新解析。
- 发布。
- 撤回。
- 删除。

切片列表字段：

```text
序号
章节
标题
知识点
页码
字符数
Milvus ID
内容预览
```

错误信息完整显示，不能只显示“处理失败”。

例如：

```text
Embedding API 超时
请检查 EMBEDDING_BASE_URL、API Key 和网络
```

---

## 12. 知识点标签页

使用树形控件展示：

```text
数学一
├── 高等数学
│   ├── 微分中值定理
│   │   ├── 罗尔定理
│   │   └── 拉格朗日中值定理
```

每个节点显示：

```text
知识点名称
稳定 ID
文档数
题目数
覆盖状态
```

覆盖状态：

```text
无资料
有资料无题
完整
```

有 `kb:create` 权限时可以：

- 新增知识点。
- 编辑名称和别名。
- 调整父节点。
- 导入知识点 YAML。

删除知识点前显示关联文档和题目，默认禁止删除已有引用的节点。

---

## 12.1 题库标签页

题库是实时推荐的候选来源，必须与知识库一起完成。

顶部操作：

```text
[新增题目] [批量导入] [刷新]
```

筛选：

```text
关键词
科目
知识点
题型
难度
审核状态
发布状态
```

表格列：

```text
题目编号
题干摘要
知识点
题型
难度
审核状态
发布状态
更新时间
操作
```

操作：

- 查看。
- 编辑。
- 审核通过。
- 发布。
- 撤回。
- 删除。

新增和编辑弹窗：

```text
题目编号
科目
题型
难度
题干
选项
答案
解析
主知识点
关联知识点
来源
```

题目只有 `APPROVED + PUBLISHED` 时显示“可用于推荐”。

批量导入支持 YAML/JSON，导入结果逐一显示：

```text
成功 30 条
跳过 2 条
失败 1 条
失败原因：知识点 ID 不存在
```

题库空状态：

```text
还没有题目
[新增题目] [查看导入模板]
```

---

## 13. 处理任务标签页

显示：

```text
文档名称
当前阶段
进度
重试次数
错误原因
开始时间
更新时间
```

操作：

- 查看错误。
- 重试文档。
- 取消异步任务。
- 刷新。

当前后端如果有 RabbitMQ/Outbox 指标，可以复用；没有时显示文档状态即可，不要伪造进度。

---

## 14. 检索测试页

这是发布前最重要的功能。

输入：

```text
问题
科目
TopK：默认 5
相似度阈值：使用服务端默认或高级设置
```

按钮：

```text
测试检索
```

结果卡片：

```text
知识点名称
知识点 ID
文档名称
章节和页码
相似度
切片摘要
```

无结果：

```text
没有达到阈值的切片
请补充资料、调整知识点或检查切片质量
```

服务错误和真正的“零命中”必须区分。

---

## 15. 危险操作确认

### 删除文档

```text
确认删除《文件名》？
将同时删除原文、切片和向量，操作不可恢复。
```

### 重建向量

```text
确认重建“考研数学一”的全部向量？
重建期间学生检索可能暂时不可用。
```

### 删除知识库

必须输入知识库名称确认，不能只点一次按钮。

---

## 16. 状态与错误处理

每个区域独立处理状态：

```text
Loading
Empty
Error
Forbidden
Success
```

要求：

- 知识库列表失败不显示假空态。
- 文档失败仍能操作知识库。
- 检索测试失败不影响文档列表。
- 403 进入现有无权限页。
- 401 由全局请求层处理。
- 所有提交按钮防重复点击。

---

## 17. API 客户端

集中在：

```text
frontend/src/features/admin/knowledge/api/knowledgeAdmin.api.ts
```

不要在每个组件里直接写 URL。

建议路径常量：

```ts
export const KNOWLEDGE_ADMIN_PATHS = {
  bases: '/knowledge-bases',
  base: (id: number) => `/knowledge-bases/${id}`,
  documents: (kbId: number) => `/knowledge-bases/${kbId}/documents`,
  document: (id: number) => `/knowledge-documents/${id}`,
  chunks: (id: number) => `/knowledge-documents/${id}/chunks`,
  publish: (id: number) => `/knowledge-documents/${id}/publish`,
  unpublish: (id: number) => `/knowledge-documents/${id}/unpublish`,
  reparse: (id: number) => `/knowledge-documents/${id}/reparse`,
  rebuild: (kbId: number) => `/knowledge-bases/${kbId}/rebuild-vectors`,
  retrievalTest: (kbId: number) => `/knowledge-bases/${kbId}/retrieval-test`,
  questions: '/questions',
  question: (id: number) => `/questions/${id}`,
  questionImport: '/questions/import',
  approveQuestion: (id: number) => `/questions/${id}/approve`,
  publishQuestion: (id: number) => `/questions/${id}/publish`,
}
```

必须使用后台 Token。不要让管理页调用学生端临时 Token。

---

## 18. 第一阶段可以先做 Mock

与 B 联调前准备：

```text
2 个知识库
1 组 6 层知识点树
6 个不同状态的文档
20 道不同知识点、难度和发布状态的题目
3 个失败任务
5 个测试检索结果
```

Mock 必须覆盖：

- 正常。
- 空状态。
- 403。
- 500。
- 长文件名。
- 中文乱码。
- 处理中超时。
- 零命中检索。

页面通过 Mock 验收后再替换真实 API。

---

## 19. 测试

至少覆盖：

### 路由和权限

- 有 `kb:view` 可进入。
- 没有权限不显示菜单。
- 直接访问无权限地址不执行数据请求。

### 上传

- 单文件成功。
- 批量部分失败。
- 超大文件拦截。
- 未绑定知识点拦截。

### 状态

- 轮询只在处理中启动。
- 完成后停止。
- 页面隐藏时暂停。
- 卸载后不继续请求。

### 操作

- 发布、撤回。
- 重试。
- 重建向量。
- 删除确认。

### 展示

- 长文件名不撑破。
- 中文正常。
- 空状态和错误状态不混淆。

运行：

```powershell
cd frontend
npm test -- --run
npm run build
```

---

## 20. 页面验收顺序

1. 管理员登录后台。
2. 内容运营登录后台。
3. 菜单出现“知识库管理”。
4. 新建“考研数学一”。
5. 上传 A 提供的知识卡。
6. 导入 A 提供的题库样例。
7. 审核并发布题目。
8. 查看处理状态。
9. 打开文档详情检查切片。
10. 修改知识点绑定。
11. 检索测试命中正确资料。
12. 发布文档。
13. 撤回后不再被检索。
14. 重试失败文档。
15. 重建向量。
16. 数据审计员只能查看。
17. 学生无法进入后台知识库。
18. 1440、1024、768、375 宽度无横向溢出。

---

## 21. 完成标准

- [ ] `/admin/knowledge` 路由和菜单完成。
- [ ] 权限码与按钮显隐正确。
- [ ] 知识库列表和新建完成。
- [ ] 文档上传、状态轮询和详情完成。
- [ ] 切片和知识点绑定完成。
- [ ] 知识点树和导入完成。
- [ ] 题库列表、编辑、导入、审核和发布完成。
- [ ] 发布、撤回、重试和重建完成。
- [ ] 检索测试完成。
- [ ] 所有 Loading/Empty/Error/Forbidden 状态完成。
- [ ] 真实 API 联调通过。
- [ ] 前端测试和构建通过。
- [ ] 与 A、B 完成真实上传—发布—检索验收。
- [ ] 提供桌面和移动端验收截图。

向团队交付时提供：

```text
页面路由：
使用的 API：
权限实现：
测试数量：
构建结果：
验收截图位置：
已知问题：
```
