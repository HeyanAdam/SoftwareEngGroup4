# 成员 A 工作指南：AI 流式核心与消息可靠性

> 基线：GitHub `HeyanAdam/SoftwareEngGroup4` 的 `main`，提交 `f8435e9`。
>
> 角色定位：负责把现有 SSE 问答改造成传输无关的事件流，并补齐消息幂等、异步任务、失败重试和断线恢复的数据基础。

## 一、工作目标

交付一个可被 SSE 和 WebSocket 共同调用的 AI 流式核心，以及支持重复发送、断网恢复和多实例运行的消息可靠性层。

核心成果：

1. `RagChatService` 从“直接操作 `SseEmitter`”重构为返回 `Flux<ChatStreamEvent>`。
2. 原有 SSE 接口保持兼容。
3. 消息具备状态、流 ID、序号、幂等键和失败信息。
4. AI 回答通过 RabbitMQ 异步执行，支持重试、死信和断网后继续完成。
5. Redis 保存生成中片段和恢复游标。

## 二、负责范围

主要目录：

- `backend/src/main/java/com/group4/kaoyan/modules/chat/service/`
- `backend/src/main/java/com/group4/kaoyan/modules/chat/entity/`
- `backend/src/main/java/com/group4/kaoyan/modules/chat/mapper/`
- `backend/src/main/java/com/group4/kaoyan/platform/ai/llm/`
- `backend/src/main/java/com/group4/kaoyan/platform/messaging/` 中新增的聊天任务代码
- `backend/src/main/resources/db/migration/`
- `backend/src/main/resources/mapper/` 中与聊天相关的 SQL
- 与上述代码对应的后端测试

协作边界：

- 成员 B 负责 WebSocket 连接、握手和推送，A 向 B 提供统一的 `Flux<ChatStreamEvent>`。
- 成员 C 负责前端调用和页面，A 保证 SSE/WebSocket 使用同一业务语义。
- 数据库迁移由 A 统一新增，成员 B 和 C 不各自修改聊天表结构。

## 三、统一事件契约

在开始编码前，先与 B、C 冻结以下字段。所有事件使用同一外层结构：

```json
{
  "version": 1,
  "type": "delta",
  "requestId": "客户端请求 ID",
  "streamId": "一次回答的流 ID",
  "sequence": 12,
  "serverTime": "2026-11-22T12:30:00+08:00",
  "data": {
    "content": "新增文本"
  }
}
```

业务事件类型：

| type | 用途 | 关键字段 |
|---|---|---|
| `meta` | 会话和模型信息 | `conversationId`、`model` |
| `references` | 知识库引用 | 脱敏后的文件名、摘要、相似度 |
| `delta` | 增量回答 | `content`、`sequence` |
| `done` | 回答完成 | `messageId`、token 用量 |
| `error` | 回答失败 | `code`、`message`、`retryable` |

约束：

- 每个用户问题分配一个稳定的 `streamId`。
- `sequence` 从 1 连续递增，供前端断线恢复。
- `requestId` 和 `clientMessageId` 分开，前者用于日志追踪，后者用于业务幂等。
- 普通学生只获取脱敏引用，避免暴露内部文档和切片 ID。

## 四、分支与 PR

### PR A-1：流式核心与 SSE 兼容

分支名：`feat/chat-stream-core`

创建方式：

```powershell
git fetch origin --prune
git switch main
git pull --ff-only origin main
git switch -c feat/chat-stream-core
git push -u origin feat/chat-stream-core
```

实现步骤：

1. 新增 `ChatStreamEvent`、`ChatStreamCommand` 和 `AiRequestContext`。
2. 把会话归属、角色、知识库可见范围显式放入 `AiRequestContext`，后台任务不再依赖 HTTP 线程中的 `StpUtil`。
3. 新建 `ChatStreamService`，核心方法返回 `Flux<ChatStreamEvent>`。
4. 将现有检索、Prompt 组装、LLM 生成和引用转换迁入新服务。
5. 在 `ChatController` 增加 SSE 适配器，将 `Flux<ChatStreamEvent>` 映射为原有 `meta/references/delta/done`。
6. 保留现有两个 SSE 路径，保证老前端仍可调用。
7. 调整 `OpenAiLlmClient`：
   - 按标准 SSE 事件解析 `data:` 内容。
   - 使用配置中的连接和读取超时。
   - 将 401、429、超时和上游断流映射为明确错误。
8. 增加单元测试：
   - 事件顺序与序号连续。
   - SSE 输出兼容。
   - LLM 分块、结束、异常和取消。
   - 无检索结果时仍可正常生成。

完成标准：

- `mvn test` 通过。
- 原有 SSE 地址可继续返回流式内容。
- `ChatStreamService` 不引用 `SseEmitter`。
- B、C 可以只依赖事件契约开发，不依赖具体 Controller。

先合并此 PR。它是 B-2 WebSocket 聊天处理和 C-2 实时客户端的前置依赖。

### PR A-2：幂等、异步任务与重连恢复

分支名：`feat/chat-reliability`

创建方式：

```powershell
git fetch origin --prune
git switch main
git pull --ff-only origin main
git switch -c feat/chat-reliability
git push -u origin feat/chat-reliability
```

实现步骤：

1. 新增 Flyway 迁移，为 `chat_message` 增加：
   - `client_message_id`
   - `reply_to_id`
   - `stream_id`
   - `status`
   - `last_sequence`
   - `error_message`
   - `completed_at`
2. 对 `(conversation_id, user_id, client_message_id)` 建唯一约束。
3. 用户消息先以 `PENDING` 落库，AI 回答进入 `STREAMING`，完成后更新为 `COMPLETED` 或 `FAILED`。
4. 复用 `sys_async_task`，增加 `AI_CHAT` 任务类型。
5. 在 RabbitMQ 增加：
   - `kaoyan.chat.answer.queue`
   - `chat.answer.task` 路由键
   - 重试队列或延迟重试机制
   - 聊天死信队列
6. 用户发送问题时，在同一事务中写用户消息、任务记录和 Outbox。
7. 消费者执行 `ChatStreamService`，将事件写入 Redis Stream，同时定期更新数据库中的回答状态。
8. Redis 键建议：
   - `chat:stream:{streamId}`：事件列表。
   - `chat:stream:meta:{streamId}`：会话、用户、状态和最后序号。
   - `chat:user:{userId}:streams`：用户当前生成中的流。
9. 提供恢复查询：根据 `streamId + lastSequence` 返回遗漏事件。
10. 测试重复 `clientMessageId` 只创建一个问题和一条任务。

完成标准：

- 重复提交不会生成重复问题或重复 AI 任务。
- WebSocket 断开后 AI 任务继续运行并完成落库。
- RabbitMQ 消费失败可重试，超过上限进入死信。
- 重连时可以补发缺失 `delta`。

此 PR 需要 B-1 的推送接口和 B-2 的聊天处理已合并。

## 五、每日提交要求

- 每天从远程 `main` 同步一次，避免长期偏离。
- 一个提交只处理一个清晰主题，例如“新增流事件契约”或“增加消息幂等迁移”。
- PR 描述必须写：变更目标、接口影响、迁移号、测试命令、已知待联调项。
- 提交 PR 后把分支名、PR 编号和依赖项发给仓库管理员。

## 六、最终验收清单

- [ ] SSE 兼容接口仍可用。
- [ ] 同一问题重复发送只生成一次回答。
- [ ] 回答过程可停止、失败可重试。
- [ ] 断线后任务继续执行。
- [ ] 重连后按 `lastSequence` 补齐片段。
- [ ] RabbitMQ 有重试和死信记录。
- [ ] 数据迁移可在干净数据库和已有数据库上执行。
- [ ] `mvn test` 通过。
- [ ] 接口与迁移说明已写入 PR。
