# AI 答疑与拍照搜题：无模型电脑开发与联调操作文档

> 版本：2026-12-09  
> 适用对象：暂时没有部署本地 LLM、Embedding 和视觉模型的电脑  
> 开发目标：先完成拍照搜题的真实业务流程，用 Mock 替代模型推理  
> 分支建议：`feature/image-question-mock`

## 1. 文档目标

本机没有部署本地模型，仍然可以完成以下工作：

- 聊天页拍照、相册选择、图片预览、旋转和裁剪。
- 题目图片上传到 MinIO。
- 图片题目异步识别任务。
- 任务状态查询、失败、重试和取消。
- 识别结果展示和人工修改。
- 图片与聊天消息关联。
- 多轮追问和会话历史恢复。
- 引导式解题 Prompt。
- Mock 视觉识别、Mock 检索和 Mock LLM 流式回答。
- 前后端接口测试、异常状态测试和端到端演示。

不能在本机最终证明：

- 真实视觉模型对数学公式和手写题的准确率。
- 本地模型的响应速度、并发能力和显存占用。
- 真实 Embedding 与 Milvus 的维度兼容。
- 真实 LLM 的讲解质量和稳定性。

本阶段的目标不是“假造功能”，而是：

```text
真实页面
+ 真实文件上传
+ 真实数据库任务
+ 真实会话持久化
+ Mock 视觉识别
+ Mock 检索上下文
+ Mock LLM 流式回答
```

模型部署完成后，只替换三个适配器并做真实效果验收。

## 2. 最终业务链路

```text
用户拍照或选择图片
→ 浏览器压缩图片
→ 上传到 MinIO，场景为 QUESTION_IMAGE
→ 创建拍照搜题识别任务
→ 异步任务状态：QUEUED / PROCESSING / SUCCEEDED / FAILED
→ Mock 视觉识别返回题干、公式、选项、知识点和置信度
→ 用户确认识别结果，可修改识别文本
→ 通过现有聊天接口发送图片题
→ 后端把图片与用户消息关联
→ 使用引导式解题 Prompt
→ Mock LLM 流式返回“思路、步骤、方法”
→ 答案落库
→ 用户继续追问，读取同一会话历史
→ 刷新页面后恢复原图、题目和回答
```

## 3. 无模型电脑环境要求

### 3.1 必需软件

- JDK 17
- Maven 3.9+
- Node.js 20+
- npm
- Docker Desktop
- Git
- IntelliJ IDEA 或 VS Code

不需要 GPU、CUDA、本地模型权重或模型服务地址。

### 3.2 克隆和建立分支

```powershell
git clone <仓库地址>
cd SoftwareEngGroup4
git switch -c feature/image-question-mock
```

如果通过压缩包复制项目，也要确认 `.git` 目录存在；没有 Git 历史时至少建立独立工作目录，避免覆盖其他成员代码。

### 3.3 准备环境配置

```powershell
cd deploy
Copy-Item .env.example .env
```

本阶段可以留空：

```text
LLM_API_KEY
LLM_BASE_URL
LLM_MODEL
EMBEDDING_API_KEY
EMBEDDING_BASE_URL
EMBEDDING_MODEL
```

真实密钥不能提交到 Git，也不能写死在 `application.yml`。

### 3.4 启动本阶段需要的基础设施

拍照搜题至少需要：

- MySQL：任务、图片元数据和聊天消息。
- Redis：登录会话和异步事件。
- RabbitMQ：图片识别任务和 AI 回答任务。
- MinIO：保存题目原图。

Milvus、Elasticsearch、Kafka、Flink 和 Mailpit 在本阶段不是必需服务。

当前 `deploy/docker-compose.yml` 中业务 MinIO 服务默认被注释。开发照片上传前必须先启用该服务，并确认：

- 业务 MinIO 与 Milvus 内部 MinIO 不混用。
- 端口与 `.env` 一致。
- bucket 名称与后端配置一致。

启用后执行：

```powershell
docker compose up -d mysql redis rabbitmq minio
docker compose ps
```

如果后端启动时仍然强依赖 Kafka，可以临时补启动：

```powershell
docker compose up -d kafka
```

不要为了开发拍照搜题先启动 Milvus。Mock 检索模式应允许完全不依赖 Milvus。

## 4. 先建立 Mock AI 运行模式

### 4.1 目标

新增 `mock-ai` Spring Profile。使用该 Profile 时：

- 不调用真实 LLM。
- 不调用真实 Embedding。
- 不连接 Milvus。
- 不调用真实视觉模型。
- 图片上传、数据库、任务和会话仍然使用真实实现。

建议启动方式：

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev,mock-ai'
cd backend
mvn spring-boot:run
```

### 4.2 AI 端口拆分

新增或整理以下接口：

#### 视觉题目识别

```java
public interface QuestionVisionClient {
    Recognition recognize(RecognitionInput input);
}
```

输入至少包含：

```text
fileId
bucketName
objectKey
contentType
imageSize
extraQuestion
```

输出：

```json
{
  "subject": "MATH",
  "questionText": "已知函数 f(x)=...，求...",
  "formulas": ["f(x)=x^2+2x+1"],
  "options": [
    {"key": "A", "text": "..."},
    {"key": "B", "text": "..."}
  ],
  "knowledgePoints": ["函数的单调性"],
  "confidence": 0.92
}
```

#### 文本生成

继续使用现有 `LlmClient`，新增：

```text
MockLlmClient
LocalLlmClient
```

`MockLlmClient` 的流式回答必须按若干小段返回，以验证现有 SSE/WebSocket 链路。

#### 知识检索

不要让 `ChatStreamService` 直接依赖具体的 Milvus 检索实现。建议抽出：

```java
public interface KnowledgeRetrievalPort {
    List<Retrieved> retrieve(Query query);
    String buildContext(List<Retrieved> items);
}
```

实现：

```text
RealKnowledgeRetrievalAdapter     → 现有 RetrievalService
MockKnowledgeRetrievalAdapter     → 返回固定 100 字资料片段
```

`mock-ai` Profile 使用 Mock 版本，因此不启动 Milvus。

### 4.3 Bean 选择规则

使用 `@Profile` 或 `@ConditionalOnProperty`，只允许一个实现生效。

建议配置：

```yaml
kaoyan:
  ai:
    provider: mock
    vision-provider: mock
    retrieval-provider: mock
```

真实模型部署后切换：

```yaml
kaoyan:
  ai:
    provider: local
    vision-provider: local
    retrieval-provider: local
```

不要通过修改 Java 源码切换模型。

### 4.4 Mock 识别场景

至少准备五种确定性结果：

| 场景 | 输出 |
| --- | --- |
| MathNormal | 清晰数学题，置信度 0.93 |
| EnglishNormal | 英语长难句，置信度 0.88 |
| LowConfidence | 模糊图片，置信度 0.42，要求用户修改 |
| Timeout | 模拟识别超时，可重试 |
| Unsupported | 无法识别，提示更换清晰图片 |

不要在生产环境让用户随意选择 Mock 场景。可以由测试代码注入场景，或仅通过本地配置切换。

## 5. 冻结图片搜题 API

### 5.1 上传题目图片

建议新增专用接口：

```http
POST /api/v1/question-images
Content-Type: multipart/form-data
```

表单字段：

```text
file (必填)
```

权限：

```text
file:upload
```

后端必须校验：

- MIME 为 `image/jpeg` 或 `image/png`。
- 文件头魔数与 MIME 一致。
- 最大 10MB。
- 最大边长 4096px。
- 拒绝 SVG、GIF、WebP 和可执行文件；WebP 可在以后引入可靠的图像解码库后再开放。
- 保存场景固定为 `QUESTION_IMAGE`。

响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "fileId": 101,
    "previewUrl": "临时预签名地址",
    "expiresInMinutes": 60,
    "width": 1600,
    "height": 1200,
    "contentType": "image/jpeg",
    "fileSize": 384512
  }
}
```

可复用 `FileService` 的 MinIO 存储，但不能直接使用通用上传接口而不做图片校验。

### 5.2 创建识别任务

```http
POST /api/v1/image-question-tasks
```

请求：

```json
{
  "fileId": 101,
  "extraQuestion": "这道题第三步为什么这样变形？"
}
```

说明：

- `fileId` 必须属于当前用户。
- `extraQuestion` 可空，最长 500 字。
- 同一用户重复点击使用 `Idempotency-Key`。

响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "taskId": 501,
    "status": "QUEUED"
  }
}
```

### 5.3 查询识别任务

```http
GET /api/v1/image-question-tasks/{taskId}
```

处理中：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "taskId": 501,
    "status": "PROCESSING",
    "progress": 40,
    "retryCount": 0,
    "errorMessage": null
  }
}
```

成功：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "taskId": 501,
    "status": "SUCCEEDED",
    "progress": 100,
    "fileId": 101,
    "recognition": {
      "subject": "MATH",
      "questionText": "已知函数……",
      "formulas": ["f(x)=..."],
      "options": [],
      "knowledgePoints": ["函数的单调性"],
      "confidence": 0.92
    }
  }
}
```

失败：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "taskId": 501,
    "status": "FAILED",
    "progress": 100,
    "errorMessage": "图片内容无法识别，请上传更清晰的照片",
    "retryable": true
  }
}
```

注意：

- 任务查询本身成功时仍返回 `code=0`。
- 识别失败体现在 `data.status`，不要混成接口 500。
- 前端根据 `status` 展示排队、处理中、成功和失败。

### 5.4 重试和取消

```http
POST /api/v1/image-question-tasks/{taskId}/retry
POST /api/v1/image-question-tasks/{taskId}/cancel
```

只有失败且 `retryable=true` 的任务允许重试；只有排队中或处理中任务允许取消。

## 6. 数据模型

### 6.1 复用通用异步任务表

`sys_async_task` 已经支持任务状态、payload、结果、重试和错误信息。

新增常量：

```java
public static final String TYPE_IMAGE_QUESTION = "IMAGE_QUESTION";
public static final String BIZ_IMAGE_QUESTION = "IMAGE_QUESTION";
```

任务记录：

```text
task_type = IMAGE_QUESTION
biz_type = IMAGE_QUESTION
biz_id = task 自身或 fileId
user_id = 当前用户
payload_json = {fileId, extraQuestion, objectKey}
result_json = {recognition...}
```

### 6.2 新增聊天附件关联表

不要用 `references_json` 保存图片关系。新增：

```sql
CREATE TABLE IF NOT EXISTS chat_message_attachment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  file_id BIGINT NOT NULL,
  image_task_id BIGINT NOT NULL,
  attachment_type VARCHAR(32) NOT NULL DEFAULT 'QUESTION_IMAGE',
  recognized_text_snapshot LONGTEXT NULL,
  create_time DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_chat_attachment_message_file (message_id, file_id),
  KEY idx_chat_attachment_user (user_id),
  KEY idx_chat_attachment_task (image_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

`recognized_text_snapshot` 用于刷新后恢复用户确认的题目文本，避免原任务结果改变导致历史不一致。

### 6.3 迁移版本

不要自行假设 `V27` 或 `V28` 可用。Persona 模块可能同时占用迁移版本。

步骤：

1. 找到当前最新迁移号。
2. 在团队集成负责人处登记新版本。
3. 只新增迁移，不修改已合并迁移。
4. 同一功能只建立一个迁移 PR，避免多人抢版本号。

## 7. 后端实现步骤

### 7.1 新建图片题目模块

建议目录：

```text
backend/src/main/java/com/group4/kaoyan/modules/imagequestion/
├── controller/
├── dto/
├── entity/
├── mapper/
├── service/
├── job/
└── client/
```

至少包含：

```text
QuestionImageController
ImageQuestionTaskService
ImageQuestionTaskMapper
ImageQuestionTaskConsumer
QuestionVisionClient
MockQuestionVisionClient
LocalQuestionVisionClient
QuestionImageValidator
```

### 7.2 实现图片上传和验证

步骤：

1. 接收 `MultipartFile`。
2. 检查空文件和大小。
3. 读取文件前 16 字节检查图片魔数。
4. 使用 `ImageIO` 读取宽高，确认不是损坏图片。
5. 拒绝 SVG、GIF 和无法解析的文件。
6. 调用现有 `StorageService` 以 `QUESTION_IMAGE` 场景保存。
7. 写入 `file_object`。
8. 返回 `fileId` 和短期预览 URL。

前端已经压缩时仍要执行后端校验，不能信任浏览器。

### 7.3 创建异步任务

`ImageQuestionTaskService.create` 必须在一个本地事务中完成：

1. 校验 `fileId` 属于当前用户。
2. 校验文件场景为 `QUESTION_IMAGE`。
3. 写入 `sys_async_task`。
4. 写入 `sys_message_outbox`。
5. 返回任务 ID。

Outbox：

```text
exchange_name = kaoyan.direct
routing_key = image.question.task
message_type = IMAGE_QUESTION_TASK
biz_key = IMAGE_QUESTION:{taskId}
```

### 7.4 增加 RabbitMQ 队列

在 Rabbit 拓扑中新增：

```text
kaoyan.image.question.queue
kaoyan.image.question.retry.queue
kaoyan.image.question.dlq
```

参考现有聊天回答队列：

- 主队列绑定 `image.question.task`。
- 失败进入 30 秒延迟重试队列。
- 超过重试上限进入死信。
- 消费日志按 messageId + consumerName 幂等。

### 7.5 实现识别消费者

处理顺序：

1. 根据 taskId 查询任务。
2. 将任务置为 RUNNING。
3. 校验任务仍属于图片题类型。
4. 获取 MinIO 图片流。
5. 调用 `QuestionVisionClient.recognize`。
6. 校验返回 JSON 的字段、类型和置信度范围。
7. 将识别结果写回 `result_json`。
8. 任务置为 SUCCEEDED。
9. 失败时按指数退避进入 RETRY_WAIT。
10. 超限置为 FAILED，并写可读错误。

消费者不得依赖 `StpUtil`。所有身份信息从任务载荷读取，与现有后台任务保持一致。

### 7.6 查询和权限

任务查询必须同时校验：

```text
task.id = taskId
task.user_id = 当前用户
task.task_type = IMAGE_QUESTION
```

管理员也不能通过普通查询接口任意读取学生图片，除非另有明确的数据范围设计。

### 7.7 关联聊天消息

扩展聊天请求：

```java
public record ChatReq(
    Long conversationId,
    Long kbId,
    String question,
    String clientMessageId,
    Long imageTaskId
) {}
```

规则：

1. `imageTaskId` 可空；为空时完全是普通文字答疑。
2. 非空时必须是当前用户已成功完成的图片任务。
3. 后端读取 `recognized_text_snapshot` 或任务识别结果。
4. 用户确认后的 `question` 优先于原始识别文本。
5. 用户消息保存成功后，写 `chat_message_attachment`。
6. 图片关联失败时不能让用户消息变成“已发送但无附件”，应回滚。
7. 后续追问不再传 `imageTaskId`，依靠聊天历史恢复题目。

`ChatAnswerTaskDTO` 和 `ChatStreamCommand` 同步增加 `imageTaskId`，否则异步聊天消费者无法重建完整上下文。

## 8. 引导式解题

### 8.1 新增图片题 Prompt

不要直接复用当前 `rag-system.txt` 的“先给结论”规则。

新增：

```text
backend/src/main/resources/prompts/question-tutor-system.txt
```

核心规则：

1. 先复述题意，确认已知与所求。
2. 先给思路，不公布最终答案。
3. 分层给步骤，每一步说明依据。
4. 指出常见错误。
5. 要求用户尝试下一步。
6. 用户明确说“请核对我的答案”后才检查答案。
7. 用户连续追问时逐层展开，不一次倾倒完整答案。
8. 识别置信度低或题干不完整时，先要求确认题目。
9. 数学内容使用 KaTeX 兼容公式。

### 8.2 不直接给答案的边界

“不直接给答案”不等于永远不能核对答案。

- 首次讲解：思路、步骤、方法。
- 用户追问：继续解释当前步骤。
- 用户提交自己的结果：核对并指出错误。
- 用户明确请求最终答案：先给判断依据，再提供答案。

### 8.3 Mock LLM 输出

`MockLlmClient` 应返回一段可验证的引导式回答，例如：

```text
先确定题目要求的是函数单调区间。

第一步，先求导数，并判断导数为零的点。
你尝试写出 f'(x)，再判断它在区间内的符号。

这里暂不公布最终区间。完成第一步后，我会继续检查你的符号表。
```

不能返回“这是演示回答”后立即给出完整答案，否则前端无法验证引导交互。

## 9. 前端实现步骤

### 9.1 新增图片选择组件

建议：

```text
frontend/src/features/chat/components/QuestionImagePicker.vue
```

功能：

- 相册选择。
- 手机拍照，使用 `capture="environment"`。
- 拖拽或粘贴图片。
- 预览。
- 旋转。
- 裁剪。
- 删除。
- 上传进度。
- 识别进度。

移动端相机输入示例：

```html
<input
  type="file"
  accept="image/jpeg,image/png"
  capture="environment"
/>
```

### 9.2 浏览器压缩图片

上传前使用 Canvas：

1. 最大边长压缩到 1600px。
2. 保持宽高比。
3. JPEG 质量约 0.82。
4. 重新编码后再上传，减少 EXIF 和超大照片。

前端压缩不能替代后端校验。

### 9.3 修改 ChatComposer

在现有文字输入框旁增加拍照按钮。

状态：

```text
IDLE
SELECTED
UPLOADING
RECOGNIZING
CONFIRMING
READY_TO_SEND
ERROR
```

禁用规则：

- 上传或识别时不能重复提交同一图片。
- 文字正在流式回答时不允许并发发送新图片题。
- 识别失败时允许重试或更换图片。

### 9.4 识别结果确认

识别完成后不要直接发送，先显示：

- 原图缩略图。
- 可编辑题干。
- 科目。
- 知识点。
- 置信度提示。

低置信度必须显示：

```text
识别结果可能不准确，请确认题干和公式后再发送。
```

### 9.5 发送图片题

用户确认后：

1. 调用现有聊天发送入口。
2. 请求携带 `imageTaskId`。
3. 用户消息显示图片缩略图和确认后的题目文字。
4. 回答继续使用现有流式组件。
5. 完成后清除输入区图片草稿。

### 9.6 历史消息显示图片

扩展 `ChatMessageRecord` 和 `ChatViewMessage`：

```ts
attachments?: Array<{
  type: 'QUESTION_IMAGE'
  fileId: number
  previewUrl: string
}>
```

`ChatMessageItem.vue` 在用户消息正文旁展示缩略图：

- 点击放大。
- 加载失败显示占位图。
- 图片地址过期时调用新预览接口刷新。
- 不把内部 bucket/objectKey 返回给前端。

## 10. 无模型端到端验收

### 10.1 正常场景

1. 启动 MySQL、Redis、RabbitMQ、MinIO。
2. 使用 `mock-ai` Profile 启动后端。
3. 启动前端。
4. 登录学生账号。
5. 在聊天页选择一张清晰数学题。
6. 确认图片上传成功。
7. 确认识别任务从 QUEUED 变成 PROCESSING。
8. 确认返回 Mock 题干和知识点。
9. 修改一处识别文本并发送。
10. 确认 AI 先给思路，不直接公布答案。
11. 追问“第二步为什么”。
12. 刷新页面，确认图片、题目和两轮回答都恢复。

### 10.2 异常场景

| 场景 | 预期 |
| --- | --- |
| 上传 12MB 图片 | 400，提示最大 10MB |
| 伪装成 JPG 的 TXT | 400，不得写 MinIO |
| 模糊图片 | SUCCEEDED 但低置信度，要求确认 |
| 无法识别 | FAILED + retryable |
| RabbitMQ 断连 | 任务保持 QUEUED/PENDING，恢复后重投 |
| Redis 断连 | 登录相关错误，不产生半条图片任务 |
| MinIO 断连 | 上传失败，不写 file_object |
| 重复点击创建任务 | 同一 Idempotency-Key 返回同一任务 |
| 用户刷新任务页 | 可继续查询任务 |
| 用户访问他人 fileId/taskId | 403/404，不泄露资源是否存在 |
| 关闭浏览器再打开 | 会话和附件历史仍可读 |

### 10.3 自动测试

后端至少增加：

```text
QuestionImageValidatorTest
ImageQuestionTaskServiceTest
MockQuestionVisionClientTest
ImageQuestionApiContractTest
ChatAttachmentServiceTest
QuestionTutorPromptTest
```

前端至少增加：

```text
QuestionImagePicker.spec.ts
imageQuestion.api.spec.ts
imageQuestion.task.spec.ts
ChatMessageAttachment.spec.ts
guidedAnswer.spec.ts
```

执行：

```powershell
cd backend
mvn test
```

```powershell
cd frontend
npm test
npm run build
```

## 11. 建议五天安排

| 日期 | 工作 | 验收 |
| --- | --- | --- |
| 第 1 天 | Mock AI Profile、AI 端口、MinIO 启用、图片上传校验 | 无模型可启动，能上传并预览图片 |
| 第 2 天 | 异步任务、Rabbit 队列、Mock 视觉识别 | 能查询任务并拿到固定识别结果 |
| 第 3 天 | 聊天附件、`imageTaskId`、历史和权限 | 图片消息可落库并在刷新后恢复 |
| 第 4 天 | 前端拍照、压缩、裁剪、识别确认、失败重试 | 手机和桌面主流程可用 |
| 第 5 天 | 引导式 Prompt、Mock LLM、多轮追问、异常测试 | 无模型完整演示和测试记录完成 |

## 12. 模型部署后的交接

无模型电脑完成后，交给模型电脑以下内容：

1. 真实 API 契约和请求响应样例。
2. `QuestionVisionClient` 接口和 Mock 实现。
3. `LlmClient` 的 Mock 实现和流式协议。
4. `KnowledgeRetrievalPort` 接口。
5. 测试图片和五种 Mock 场景。
6. 后端测试报告。
7. 前端构建结果。
8. 已知限制列表。

模型电脑只做：

1. 实现 `LocalQuestionVisionClient`。
2. 实现本地 `LocalLlmClient` 或确认 OpenAI 兼容适配器可用。
3. 接通真实 Embedding 和 Milvus。
4. 配置模型地址、模型名、超时、并发和维度。
5. 校准识别 JSON 和引导式 Prompt。
6. 使用同一套 API 契约执行真实端到端验收。

## 13. 最终交付标准

无模型电脑的交付不是“等模型”，而是以下内容全部完成：

- 无模型 Profile 可以独立启动。
- 图片可以真实上传到 MinIO。
- 识别任务真实进入 RabbitMQ。
- 任务状态、重试、失败和取消可验证。
- Mock 识别返回固定且结构化的题目。
- 用户可以确认识别结果。
- 图片与聊天消息真实关联。
- 刷新页面后可以恢复原图和答疑历史。
- 引导式回答不会首轮直接公布答案。
- 多轮追问可以围绕同一图片题继续。
- 权限、大小、格式和越权测试通过。
- 前后端测试和构建通过。
- 模型适配接口、Mock 场景和交接说明完整。

完成这些后，真实模型接入属于“替换适配器 + 调优”，不需要重写拍照搜题的页面、任务、存储和会话业务。
