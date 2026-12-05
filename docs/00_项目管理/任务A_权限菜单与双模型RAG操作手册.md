# 任务 A：权限菜单与双模型 RAG 操作手册

> 负责人：1 人  
> 建议分支：`feat/permission-menu-rag`  
> 目标仓库：`HeyanAdam/SoftwareEngGroup4`  
> 目标分支：`main`

## 1. 任务目标

本任务只包含两部分：

1. 权限菜单：
   - 没有学习计划权限时，页面不再显示“学习计划”入口。
   - 非管理员不显示“控制台”入口。
   - 直接输入无权限地址时仍然返回 403。
2. 双模型 RAG：
   - 千问 Embedding 模型负责把知识库文档和用户问题转向量。
   - Milvus 根据向量检索相关文档片段。
   - DeepSeek 对话模型根据检索结果生成最终回答。
   - 回答继续通过现有 WebSocket 实时流式返回前端。

本任务**不实现**“DeepSeek 回答/千问回答”两个聊天模型切换器。当前确定的是检索与生成分工，不是两个对话模型同时生成答案。

## 2. 开始前必须了解的原理

完整链路如下：

```text
用户问题
→ 千问 Embedding 模型转向量
→ Milvus 检索相关文档片段
→ 文档片段 + 对话历史 + 用户问题组成 Prompt
→ DeepSeek 对话模型生成回答
→ WebSocket 流式返回前端
```

两个模型不是同时生成一段回答：

- 千问 Embedding 只输出向量，不直接面对用户。
- DeepSeek 只接收检索到的文本片段和用户问题，不读取向量本身。
- 最终回答使用的是 DeepSeek。
- 如果知识库没有检索到内容，系统仍可尝试使用 DeepSeek 直接回答，但不能宣称回答已经引用了知识库。

## 3. 当前代码位置

开始修改前先阅读以下文件，确认远程 `main` 没有新的实现：

| 作用 | 文件 |
|---|---|
| 左侧菜单 | `frontend/src/app/layouts/MainLayout.vue` |
| 路由及路由守卫 | `frontend/src/app/router/index.ts` |
| 菜单权限工具 | `frontend/src/shared/utils/permission.ts` |
| 权限指令 | `frontend/src/app/directives/permission.ts` |
| 登录权限快照 | `frontend/src/app/stores/auth.ts` |
| 当前用户接口 | `backend/src/main/java/com/group4/kaoyan/modules/auth/controller/AuthController.java` |
| RBAC 快照缓存 | `backend/src/main/java/com/group4/kaoyan/common/security/RbacSnapshotCache.java` |
| 模型配置 | `backend/src/main/resources/config/application.yml` |
| 聊天生成客户端 | `backend/src/main/java/com/group4/kaoyan/platform/ai/llm/OpenAiLlmClient.java` |
| 向量化客户端 | `backend/src/main/java/com/group4/kaoyan/platform/ai/embedding/OpenAiEmbeddingClient.java` |
| WebSocket 聊天入口 | `backend/src/main/java/com/group4/kaoyan/modules/chat/realtime/ChatRealtimeCommandHandler.java` |
| 聊天流服务 | `backend/src/main/java/com/group4/kaoyan/modules/chat/stream/ChatStreamService.java` |

## 4. 从 GitHub 创建分支

不要直接在当前 `feat/file-chunk-reliability` 或其他成员的分支上开发。

### 4.1 本地命令行方式

先确认工作区没有未提交的重要内容：

```powershell
git status
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/permission-menu-rag
```

如果本地有未提交改动，不要直接执行 `git reset` 或覆盖文件。先与改动人确认，必要时单独提交或备份。

### 4.2 GitHub 网页方式

1. 打开仓库：`https://github.com/HeyanAdam/SoftwareEngGroup4`
2. 确认当前分支是 `main`。
3. 点击分支下拉框。
4. 输入新分支名 `feat/permission-menu-rag`。
5. 选择从 `main` 创建。
6. 在本地切换到该分支，或使用 GitHub Codespaces 编辑。

## 5. 权限菜单实现步骤

### 5.1 学习计划菜单按权限显示

当前路由已经配置了：

```ts
meta: { permission: ['study-plan:view', 'study-plan:create'] }
```

因此不需要新增后端权限码。

在 `MainLayout.vue` 的 `script setup` 中增加：

```ts
const STUDY_PLAN_PERMISSIONS = ['study-plan:view', 'study-plan:create']
```

将学习计划菜单改为：

```vue
<el-menu-item
  v-if="hasAnyPermission(STUDY_PLAN_PERMISSIONS)"
  index="/study-plans"
>
  学习计划
</el-menu-item>
```

文件菜单也统一使用 `v-if`：

```vue
<el-menu-item
  v-if="hasPermission('file:view')"
  index="/files"
>
  文件
</el-menu-item>
```

不要在菜单上继续使用 `v-permission`。当前 `v-permission` 只在元素挂载时删除 DOM，权限动态变化后不会自动恢复，不适合动态菜单。

### 5.2 非管理员不显示“控制台”

当前学生壳层中存在：

```vue
<el-menu-item index="/dashboard">控制台</el-menu-item>
```

当前真正的管理员后台入口是 `/admin/dashboard`。建议删除学生侧“控制台”入口，保留按权限显示的“管理后台”入口。

同时修改根路由默认跳转，不能继续把学生统一送到 `/dashboard`。可采用以下策略：

- 有 `study-plan:view` 或 `study-plan:create`：跳转 `/study-plans`。
- 否则有 `file:view`：跳转 `/files`。
- 否则：跳转 `/chat`。

如果产品仍要求所有人使用 `/dashboard`，应把菜单名称改为“系统状态”，不要继续使用“控制台”。

“管理后台”入口继续使用现有权限判断：

```vue
<el-menu-item
  v-if="hasAnyPermission(['admin:user:list', 'admin:role:list'])"
  index="/admin/dashboard"
>
  管理后台
</el-menu-item>
```

### 5.3 必须保留的安全措施

菜单隐藏只改善用户体验，不能代替权限控制。

以下两道防线必须保留：

1. `router.beforeEach` 继续根据 `meta.permission` 返回 403。
2. 后端 Controller 继续使用 `@SaCheckPermission` 或等价 RBAC 校验。

禁止使用以下方式“隐藏”按钮：

```css
display: none;
visibility: hidden;
opacity: 0;
```

也禁止只在前端判断而删除后端鉴权。

## 6. 配置千问 Embedding 与 DeepSeek 回答

### 6.1 配置位置

真实配置只写入本地 `deploy/.env`，不能提交到 Git。

需要确认以下变量：

```dotenv
# DeepSeek 负责回答
LLM_BASE_URL=https://api.deepseek.com/v1
LLM_API_KEY=<填入真实 DeepSeek Key>
LLM_MODEL=deepseek-chat

# 千问负责 Embedding
EMBEDDING_BASE_URL=<千问控制台提供的 OpenAI 兼容 Base URL>
EMBEDDING_API_KEY=<填入真实千问 Key>
EMBEDDING_MODEL=<千问当前可用的文本向量模型>
EMBEDDING_DIMENSION=<该向量模型实际输出维度>
```

Base URL、模型名和维度必须以当前千问控制台/官方文档为准。不要从其他项目复制过期的模型名。

### 6.2 修改示例配置

可以在 `deploy/.env.example` 中把注释改清楚，但只能放占位符：

```dotenv
# DeepSeek：聊天生成
LLM_BASE_URL=https://api.deepseek.com/v1
LLM_API_KEY=sk-替换成DeepSeekKey
LLM_MODEL=deepseek-chat

# 千问：文本向量化
EMBEDDING_BASE_URL=<千问OpenAI兼容地址>
EMBEDDING_API_KEY=sk-替换成千问Key
EMBEDDING_MODEL=<千问Embedding模型名>
EMBEDDING_DIMENSION=<模型实际维度>
```

必须检查：

- `deploy/.env` 仍被 `.gitignore` 忽略。
- PR 中不能出现真实 API Key。
- 聊天接口返回中不能暴露 Embedding Key 或 DeepSeek Key。

### 6.3 判断代码是否需要改

先测试千问 Embedding 是否兼容当前 `OpenAiEmbeddingClient`：

```text
POST {EMBEDDING_BASE_URL}/embeddings
```

请求体：

```json
{
  "model": "EMBEDDING_MODEL",
  "input": ["测试文本"]
}
```

需要满足：

- 返回 JSON 中存在 `data[0].embedding`。
- 返回向量维度等于 `EMBEDDING_DIMENSION`。
- 鉴权方式为 `Authorization: Bearer <API_KEY>`。

如果完全兼容，不需要新写向量化客户端，只改配置即可。

如果千问接口路径、鉴权或响应结构不兼容：

1. 新增 `QwenEmbeddingClient implements EmbeddingClient`。
2. 保留 `OpenAiEmbeddingClient` 供其他兼容供应商使用。
3. 通过配置选择实现，不要在业务代码中写死供应商。

### 6.4 维度变更与 Milvus

切换 Embedding 模型后，向量维度可能改变。

只要 `EMBEDDING_DIMENSION` 或 Embedding 模型发生变化：

1. 旧 Milvus collection 不能继续混用不同维度的向量。
2. 删除或新建 `doc_chunk` collection。
3. 重新解析并向量化全部知识库文档。
4. 确认数据库中旧文档状态允许重新处理。

否则会出现：

- 向量维度不匹配。
- 检索结果异常。
- 旧文档能检索、新文档不能检索。
- 回答看似由 DeepSeek 生成，但实际没有正确引用知识库。

## 7. 端到端验收

### 7.1 数据准备

1. 启动 MySQL、Redis、RabbitMQ、MinIO、Milvus。
2. 启动后端和前端。
3. 使用管理员登录。
4. 上传一份可解析的知识库文档。
5. 等待文档解析和向量化完成。

### 7.2 权限验收

| 编号 | 操作 | 预期结果 |
|---|---|---|
| AUTH-1 | 管理员取消学生的学习计划权限，学生重新登录 | 左侧没有“学习计划” |
| AUTH-2 | 学生手动访问 `/study-plans` | 显示 403，不能看到业务内容 |
| AUTH-3 | 恢复学习计划权限并重新登录 | “学习计划”重新出现 |
| AUTH-4 | 学生登录 | 看不到“控制台” |
| AUTH-5 | 学生访问 `/admin/dashboard` | 被拒绝或跳转 403 |
| AUTH-6 | 管理员登录 | 可以看到“管理后台” |

### 7.3 AI 验收

| 编号 | 操作 | 预期结果 |
|---|---|---|
| AI-1 | 上传文档 | Embedding 请求发往千问，而不是 DeepSeek |
| AI-2 | 提问文档中的问题 | Milvus 返回相关片段 |
| AI-3 | 观察聊天 | DeepSeek 流式返回回答 |
| AI-4 | 查看引用列表 | 展示本次检索到的文档或摘要 |
| AI-5 | 查看回答记录 | `modelName` 为 DeepSeek 实际模型 |
| AI-6 | 关闭页面再打开 | 历史对话仍存在 |
| AI-7 | 点击停止生成 | 已生成片段保存，状态为取消或对应终态 |
| AI-8 | 检查浏览器 Network | 看不到任何 API Key |

## 8. 本地验证命令

前端：

```powershell
cd frontend
npm test
npm run build
```

后端：

```powershell
cd backend
mvn test
```

如果部分测试依赖真实 MySQL、Redis、RabbitMQ 或 Milvus，按要求启动基础设施后再跑。不能因为测试需要外部服务就直接删除测试。

检查 Git 变更：

```powershell
git status
git diff
```

PR 中不得包含：

- `deploy/.env`
- 真实 API Key
- `frontend/dist`
- `node_modules`
- `target`
- 与任务无关的文档或格式化改动

## 9. 提交代码

只暂存自己修改的文件，不要使用 `git add .` 把别人的未提交内容一起提交。

建议拆成两个逻辑提交：

```powershell
git add frontend/src/app/layouts/MainLayout.vue
git add frontend/src/app/router/index.ts
git commit -m "feat(auth): hide unauthorized menu entries"

git add backend/src/main/resources/config/application.yml
git add deploy/.env.example
git add <新增或修改的Embedding客户端文件，如果有>
git commit -m "feat(ai): use qwen embeddings with deepseek chat"
```

推送：

```powershell
git push -u origin feat/permission-menu-rag
```

## 10. 在 GitHub 创建 PR

1. 打开仓库的 **Pull requests**。
2. 点击 **New pull request**。
3. `base` 选择 `main`。
4. `compare` 选择 `feat/permission-menu-rag`。
5. 标题建议：

```text
feat: 完善权限菜单并接入千问 Embedding 与 DeepSeek 回答
```

6. PR 描述使用以下模板。

```markdown
## 变更
- 学习计划菜单按有效权限显示
- 非管理员不显示控制台入口
- 无权限直接访问仍返回 403
- 千问负责 Embedding，DeepSeek 负责生成回答

## 验证
- [ ] 取消权限后菜单消失
- [ ] 恢复权限后菜单出现
- [ ] 直接访问无权限路由返回 403
- [ ] 文档向量化请求发往千问
- [ ] 回答通过 DeepSeek 流式返回
- [ ] 回答记录 modelName 正确
- [ ] `npm test`、`npm run build`、`mvn test` 通过

## 风险
- [ ] 是否已重建 Milvus collection 并重新向量化旧文档
- [ ] 是否确认 PR 中没有任何真实密钥
```

7. 指定至少 1 名熟悉前端权限、1 名熟悉后端 AI 的成员审核。

## 11. 审核人检查清单

审核人不要只看页面截图，需要检查代码和验证结果。

### 权限部分

- [ ] 菜单使用 `v-if` 或响应式判断，不是 CSS 隐藏。
- [ ] 学习计划权限码与后端、数据库一致。
- [ ] 路由守卫仍然存在。
- [ ] 后端接口权限校验仍然存在。
- [ ] 非管理员没有任何后台入口。

### AI 部分

- [ ] 千问只用于 Embedding，DeepSeek 用于回答。
- [ ] 没有将 API Key 传给前端。
- [ ] Embedding 维度与 Milvus collection 一致。
- [ ] 文档重新向量化流程可执行。
- [ ] DeepSeek 流式回答、取消生成和历史记录仍正常。
- [ ] PR 没有混入真实配置或无关文件。

## 12. 合并顺序

推荐采用低风险的串行分支流程：

- 任务 B 可以现在先采集 P0 历史基线、写报告提纲、准备 Nginx 草案，但暂时不创建正式开发分支。
- 任务 A 合并后，任务 B 再从最新 `main` 新建 `perf/nginx-performance`。
- 这样 B 不存在旧基线分支，也就不需要 rebase。

本任务应先于“Nginx 部署与性能报告”合并，原因：

1. 权限菜单会改变最终页面入口。
2. AI 配置会改变最终运行参数。
3. 性能报告应针对最终版本重新采集数据。

推荐顺序：

1. 完成任务 A 的 PR 审核。
2. 确认 CI 通过。
3. 将任务 A 合并到 `main`。
4. 任务 B 执行 `git fetch origin`。
5. 任务 B 从最新 `main` 新建 `perf/nginx-performance`。
6. 任务 B 完成 Nginx、性能数据和报告。
7. 最后审核并合并任务 B。

命令示例：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c perf/nginx-performance
```

只有在任务 B 已经提前建立分支并产生提交时，才需要执行：

```powershell
git fetch origin
git switch perf/nginx-performance
git rebase origin/main
```

rebase 是否冲突取决于 A、B 是否修改了同一文件的同一区域。当前分工下主要文件基本不重叠，但不保证绝对无冲突。若发生冲突，停止操作并与冲突文件原负责人确认后手工解决，不要强制覆盖。

## 13. 完成定义

以下条件全部满足才算完成：

- 无权限菜单不显示。
- 直接访问无权限页面仍返回 403。
- 非管理员没有“控制台”。
- 千问 Embedding 完成真实向量化。
- DeepSeek 完成真实流式回答。
- 知识库检索和引用链路可演示。
- PR 已审核、CI 通过并合并到 `main`。
