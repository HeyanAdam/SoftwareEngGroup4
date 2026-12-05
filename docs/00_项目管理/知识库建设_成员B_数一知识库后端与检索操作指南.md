# 成员 B：数一知识库后端与检索操作指南

> 角色：数一知识库技术负责人
>
> 目标：完成知识点数据模型、文档入库流水线、Milvus 元数据、后端管理接口和检索测试能力
>
> 个人分支：`feat/kb-math1-backend`
>
> 分支基线：`integration/knowledge-base-math1`
>
> 协作对象：成员 A（内容负责人）、成员 C（后台页面负责人）

---

## 0. 强制协作流程

唯一字段口径：

[知识库建设共同契约与集成分支流程](./知识库建设_00_共同契约与集成分支流程.md)

合并顺序：

```text
B 后端
→ C 页面
→ A 内容
→ integration/knowledge-base-math1
→ main
```

B 是第一个合入集成分支的人，必须最先提供：

- Flyway 迁移。
- DTO 和枚举。
- Swagger 地址。
- 请求响应样例。
- 最小可运行 API。

在 B 的 PR 合入前，C 只能基于契约写 Mock，不能自行改字段。

创建个人分支：

```powershell
git fetch origin
git switch integration/knowledge-base-math1
git pull --ff-only origin integration/knowledge-base-math1
git switch -c feat/kb-math1-backend
```

不得直接向 `main` 提 PR。

---

## 1. 你负责的完整部分

你负责知识库从数据库到检索接口的完整技术链路：

1. 知识点数据模型。
2. 文档和切片的扩展元数据。
3. 文档、切片和知识点映射。
4. Milvus Collection 升级。
5. 文档上传、解析、切片、向量化和发布流程。
6. 管理端知识库接口。
7. 检索测试接口。
8. 删除、重试和重建向量。
9. 权限、审计和自动化测试。
10. 向 C 提供稳定 API 契约，向 A 提供导入与验收入口。

你不负责：

- 整理数一内容。
- 编写知识卡和题目。
- 决定知识点内容是否正确。
- 制作后台页面。

---

## 2. 开始条件

开始编码前必须：

1. 从最新 `main` 获取代码。
2. 确认当前最大 Flyway 版本号。
3. 与 A 确定知识点 ID 和内容清单格式。
4. 与 C 确定后台 API 契约。
5. 确认 MinIO、MySQL、RabbitMQ、Milvus 和 Embedding Key 可用。

不要猜测下一个迁移版本号。如果当前最大是 V15，则从 V16 开始；如果有人同时占用，升级为最新连续版本。

---

## 3. 创建分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/kb-math1-backend
```

只提交自己拥有的后端文件和迁移：

```text
backend/src/main/resources/db/migration/**
backend/src/main/java/com/group4/kaoyan/modules/knowledge/**
backend/src/main/java/com/group4/kaoyan/modules/admin/knowledge/**
backend/src/main/resources/mapper/knowledge/**
backend/src/test/java/com/group4/kaoyan/modules/knowledge/**
backend/src/test/java/com/group4/kaoyan/modules/admin/knowledge/**
```

不要修改：

- A 的知识内容文件。
- C 的前端页面。
- 通知和定时任务。
- 无关的认证、文件和管理模块。

---

## 4. 第一步：数据库迁移

建议拆成两个迁移，名称按实际版本号调整。

### 4.1 知识点与关系

```sql
CREATE TABLE knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(64) NOT NULL,
  subject VARCHAR(32) NOT NULL,
  parent_id BIGINT NULL,
  name VARCHAR(128) NOT NULL,
  description VARCHAR(1000) NULL,
  exam_requirement VARCHAR(1000) NULL,
  difficulty VARCHAR(16) NULL,
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_kp_code (code),
  KEY idx_kp_subject_parent (subject, parent_id, status)
);

CREATE TABLE knowledge_point_alias (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  knowledge_point_id BIGINT NOT NULL,
  alias VARCHAR(128) NOT NULL,
  UNIQUE KEY uk_kp_alias (knowledge_point_id, alias),
  KEY idx_kp_alias_text (alias)
);
```

### 4.2 文档、切片和题库元数据

```sql
ALTER TABLE kb_knowledge_base
  ADD COLUMN subject VARCHAR(32) NULL,
  ADD COLUMN publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT';

ALTER TABLE kb_document
  ADD COLUMN subject VARCHAR(32) NULL,
  ADD COLUMN doc_type VARCHAR(32) NULL,
  ADD COLUMN source_name VARCHAR(255) NULL,
  ADD COLUMN source_url VARCHAR(1000) NULL,
  ADD COLUMN authority VARCHAR(32) NULL,
  ADD COLUMN exam_year INT NULL,
  ADD COLUMN publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT';

ALTER TABLE kb_document_chunk
  ADD COLUMN knowledge_point_id BIGINT NULL,
  ADD COLUMN page_no INT NULL,
  ADD COLUMN chapter VARCHAR(255) NULL,
  ADD COLUMN heading VARCHAR(255) NULL,
  ADD COLUMN content_type VARCHAR(32) NULL;
```

新增关系：

```sql
CREATE TABLE kb_document_knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  document_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  relation_type VARCHAR(20) NOT NULL DEFAULT 'PRIMARY',
  weight DECIMAL(5,4) NOT NULL DEFAULT 1,
  UNIQUE KEY uk_doc_kp (document_id, knowledge_point_id),
  KEY idx_kp_doc (knowledge_point_id, document_id)
);

CREATE TABLE question (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_code VARCHAR(64) NOT NULL,
  subject VARCHAR(32) NOT NULL,
  type VARCHAR(32) NOT NULL,
  difficulty VARCHAR(16) NOT NULL,
  stem TEXT NOT NULL,
  options_json JSON NULL,
  answer TEXT NOT NULL,
  explanation TEXT NOT NULL,
  source_name VARCHAR(255) NULL,
  review_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
  publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_question_code (question_code),
  KEY idx_question_subject_status (subject, review_status, publish_status)
);

CREATE TABLE question_knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  relation_type VARCHAR(20) NOT NULL DEFAULT 'PRIMARY',
  weight DECIMAL(5,4) NOT NULL DEFAULT 1,
  UNIQUE KEY uk_question_kp (question_id, knowledge_point_id),
  KEY idx_question_kp_kp (knowledge_point_id, question_id)
);
```

状态建议：

```text
文档处理：
UPLOADED
PARSING
SPLITTING
EMBEDDING
READY
FAILED

发布状态：
DRAFT
PUBLISHED
ARCHIVED
```

`READY` 只表示向量化完成；只有 `PUBLISHED` 才能被学生答疑检索。

---

## 5. 第二步：升级 Milvus Collection

当前 Collection 需要增加：

```text
subject
knowledge_point_id
page_no
chapter
content_type
```

要求：

1. 启动时检查字段是否齐全。
2. 字段不完整时不能悄悄复用旧 Collection。
3. 配置新的 Collection 版本名，例如 `doc_chunk_v2`。
4. 重解析所有已发布数一文档。
5. 验证新旧维度一致。
6. 验证向量数量、MySQL 切片数量和发布文档数量一致。

检索时先过滤：

```text
subject == "数学一"
&& knowledge_point_id in [...]
```

再执行余弦相似度检索。

---

## 6. 第三步：实现后端管理 API

建议管理接口统一放在：

```text
/api/v1/admin/knowledge-bases/**
```

内部复用现有 `KnowledgeService`、`DocumentProcessService`、`EmbeddingClient` 和 `VectorStore`。

### 6.1 知识库

```http
GET    /api/v1/admin/knowledge-bases
POST   /api/v1/admin/knowledge-bases
GET    /api/v1/admin/knowledge-bases/{id}
PUT    /api/v1/admin/knowledge-bases/{id}
DELETE /api/v1/admin/knowledge-bases/{id}
```

### 6.2 知识点

```http
GET  /api/v1/admin/knowledge-points?subject=数学一&tree=true
POST /api/v1/admin/knowledge-points
PUT  /api/v1/admin/knowledge-points/{id}
POST /api/v1/admin/knowledge-points/import
```

导入支持 YAML 或 JSON 清单，返回：

```json
{
  "created": 12,
  "updated": 3,
  "skipped": 1,
  "errors": []
}
```

### 6.3 文档

```http
GET    /api/v1/admin/knowledge-bases/{kbId}/documents
POST   /api/v1/admin/knowledge-bases/{kbId}/documents
GET    /api/v1/admin/knowledge-documents/{docId}
PUT    /api/v1/admin/knowledge-documents/{docId}/knowledge-points
POST   /api/v1/admin/knowledge-documents/{docId}/reparse
POST   /api/v1/admin/knowledge-documents/{docId}/publish
POST   /api/v1/admin/knowledge-documents/{docId}/unpublish
DELETE /api/v1/admin/knowledge-documents/{docId}
```

上传请求应同时接收：

```text
file
subject
docType
knowledgePointIds
sourceName
sourceUrl
authority
examYear
```

### 6.4 切片

```http
GET /api/v1/admin/knowledge-documents/{docId}/chunks
PUT /api/v1/admin/knowledge-documents/{docId}/chunks/{chunkId}
```

切片详情至少返回：

```text
chunkIndex
content
knowledgePointId
knowledgePointName
pageNo
chapter
heading
contentType
milvusId
```

### 6.5 题库

```http
GET    /api/v1/admin/questions
POST   /api/v1/admin/questions
GET    /api/v1/admin/questions/{questionId}
PUT    /api/v1/admin/questions/{questionId}
POST   /api/v1/admin/questions/import
POST   /api/v1/admin/questions/{questionId}/approve
POST   /api/v1/admin/questions/{questionId}/publish
DELETE /api/v1/admin/questions/{questionId}
```

导入接口接收 A 维护的 YAML 或 JSON 清单，必须返回：

```json
{
  "created": 20,
  "updated": 2,
  "skipped": 1,
  "errors": []
}
```

题目只有同时满足以下条件才可进入推荐候选：

```text
review_status = APPROVED
publish_status = PUBLISHED
至少一个 PRIMARY 知识点
```

### 6.6 重建与检索测试

```http
POST /api/v1/admin/knowledge-bases/{kbId}/rebuild-vectors
POST /api/v1/admin/knowledge-bases/{kbId}/retrieval-test
```

检索测试请求：

```json
{
  "query": "高数中值定理怎么用",
  "topK": 5,
  "subject": "数学一"
}
```

响应：

```json
{
  "items": [
    {
      "knowledgePointId": 7,
      "knowledgePointName": "拉格朗日中值定理",
      "documentId": 12,
      "documentName": "数学一知识卡",
      "pageNo": 12,
      "score": 0.87,
      "snippet": "..."
    }
  ]
}
```

---

## 7. 第四步：修改检索服务

现有 `RetrievalService` 要支持：

1. 只检索 `PUBLISHED` 文档。
2. 学生和管理员数据权限不变。
3. 支持按科目过滤。
4. 支持按知识点 ID 过滤。
5. 返回知识点 ID 和页码。
6. 不允许因为元数据缺失而回退到无条件全库检索。

学生答疑的逻辑：

```text
问题
→ 科目识别
→ Embedding
→ Milvus 检索已发布切片
→ 返回知识点与来源
```

后台检索测试可以使用相同检索核心，但允许指定科目和知识点。

---

## 8. 第五步：完善文档处理流水线

当前流水线要增加：

```text
解析
→ 全文清洗
→ 标题识别
→ 按章节切片
→ 章节和知识点绑定
→ Embedding
→ Milvus 写入
→ 检查切片数
→ READY
→ 人工发布
```

失败时必须写入 `error_msg`：

```text
PDF 无文本
OCR 未启用
Embedding 超时
向量维度不一致
Milvus 写入失败
切片为空
```

重试原则：

- 重新解析前清理旧切片和旧向量。
- 操作可重复执行。
- 不能产生重复向量。
- 已发布文档重试时暂时保持旧版本可用，成功后原子切换。

---

## 9. 第六步：权限与审计

接口权限：

| 接口 | 权限 |
|---|---|
| 查看知识库、文档、切片、检索测试 | `kb:view` |
| 新建知识库、知识点 | `kb:create` |
| 删除知识库 | `kb:delete` |
| 上传、发布、重新解析 | `doc:upload` |
| 删除文档 | `doc:delete` |
| 重建向量 | `admin:vector:manage` |

写操作全部挂审计：

```text
CREATE_KB
UPDATE_KB
DELETE_KB
IMPORT_KNOWLEDGE_POINTS
UPLOAD_DOCUMENT
UPDATE_DOCUMENT_METADATA
PUBLISH_DOCUMENT
UNPUBLISH_DOCUMENT
REPARSE_DOCUMENT
REBUILD_VECTORS
DELETE_DOCUMENT
```

普通学生无 `kb:view`，不能浏览原文、切片和向量。

---

## 10. 第七步：自动化测试

必须覆盖：

### 知识点

- 相同 code 不能重复。
- 导入幂等。
- 父子关系不能成环。
- 非法 subject 拒绝。

### 文档

- 无知识点不能发布。
- 解析失败可重试。
- 删除文档清理切片和向量。
- 发布和撤回成功。

### 检索

- 只返回 PUBLISHED 文档。
- 学生不能检索私有或未发布库。
- 按 subject 过滤。
- 按 knowledge_point_id 过滤。
- TopK 和阈值正确。

### 权限

- `CONTENT_OPERATOR` 可写。
- `DATA_AUDITOR` 只读。
- `STUDENT` 不能访问管理接口。
- 无权限返回 403 + 10008。

运行：

```powershell
cd backend
mvn test
mvn -DskipTests package
```

---

## 11. 第八步：与 C 的接口联调

在页面开工前给 C：

1. Swagger 路径。
2. 请求和响应样例。
3. 错误码。
4. 分页结构。
5. 文档状态枚举。
6. 处理进度字段。
7. 是否支持批量上传。
8. 检索测试响应。

不能等 C 写完页面才告诉字段变化。

接口发生变更时：

```text
先改契约说明
→ 通知 C
→ 同时更新后端测试
→ 再合并
```

---

## 12. 第九步：真实环境验收

必须启动：

```text
MySQL
Redis
RabbitMQ
MinIO
Milvus
后端
前端
```

验收顺序：

1. 内容运营登录。
2. 创建“考研数学一”。
3. 导入知识点。
4. 上传一份知识卡。
5. 查看处理状态。
6. 查看切片和知识点。
7. 检索测试命中正确。
8. 发布文档。
9. 学生端提问能引用。
10. 撤回文档后学生端不再检索。
11. 删除文档后原件、切片和向量均清理。
12. 重建向量后数量一致。

---

## 13. 完成标准

- [ ] 知识点、别名的数据表和 API 完成。
- [ ] 知识文档和切片具备知识点元数据。
- [ ] Milvus 支持科目和知识点过滤。
- [ ] 只有 PUBLISHED 文档参与学生检索。
- [ ] 文档解析、失败重试和重建向量可用。
- [ ] 后台所需 API 全部与 C 联调。
- [ ] 权限和审计通过。
- [ ] 全量测试通过。
- [ ] 真实环境上传—解析—发布—检索链路通过。
- [ ] 与 A 的 30 个评测问题联调通过。

向团队交付时提供：

```text
迁移版本：
接口清单：
Collection 名称：
Embedding 维度和模型：
测试通过数量：
真实环境验收记录：
已知问题：
```
