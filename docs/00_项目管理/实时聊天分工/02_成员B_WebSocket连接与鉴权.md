# 成员 B 工作指南：WebSocket 连接、鉴权与事件分发

> 基线：GitHub `HeyanAdam/SoftwareEngGroup4` 的 `main`，提交 `f8435e9`。
>
> 角色定位：负责建立通用 WebSocket 连接层，完成票据鉴权、多端连接管理、心跳、消息校验和聊天事件分发。

## 一、工作目标

交付 `/ws/chat` 的完整连接生命周期，并把成员 A 提供的 `Flux<ChatStreamEvent>` 推送到用户当前打开的浏览器或设备。

核心成果：

1. WebSocket 只在握手时使用一次性票据，不在 URL 中长期携带访问 Token。
2. 同一用户支持多个标签页和多台设备。
3. 支持心跳、空闲断开、客户端重连和消息格式校验。
4. 处理 `chat.send`，流式推送 `ack/meta/references/delta/done/error`。
5. 连接层可复用于任务进度、通知和后台告警。

## 二、负责范围

主要目录：

- `backend/src/main/java/com/group4/kaoyan/platform/realtime/`
- `backend/src/main/java/com/group4/kaoyan/modules/chat/realtime/`
- WebSocket 相关配置和测试
- `backend/pom.xml` 中的 WebSocket 依赖

共享文件修改点：

- 新增独立的票据 Controller，避免修改现有 SSE Controller。
- 新增独立的 WebSocket 配置，不覆盖现有 Web MVC 鉴权配置。
- A 负责 `ChatStreamService` 和消息表；B 只通过接口调用。
- C 负责前端 Socket 客户端；B 提供固定协议和连接地址。

## 三、WebSocket 协议

连接地址：

```text
/ws/chat?ticket=<一次性票据>
```

票据申请接口：

```text
POST /api/v1/chat/ws-ticket
权限：chat:send
```

返回：

```json
{
  "ticket": "random-one-time-ticket",
  "expiresIn": 60,
  "wsUrl": "/ws/chat"
}
```

客户端消息：

```json
{
  "version": 1,
  "type": "chat.send",
  "requestId": "request-uuid",
  "clientMessageId": "client-message-uuid",
  "data": {
    "conversationId": null,
    "kbId": null,
    "content": "这道题为什么选 B？"
  }
}
```

心跳：

```json
{ "version": 1, "type": "ping", "requestId": "ping-uuid" }
```

服务端回应：

```json
{ "version": 1, "type": "pong", "requestId": "ping-uuid" }
```

服务端业务事件直接使用 A 定义的 `ChatStreamEvent` 外层结构。

## 四、分支与 PR

### PR B-1：WebSocket 基础与票据鉴权

分支名：`feat/realtime-foundation`

创建方式：

```powershell
git fetch origin --prune
git switch main
git pull --ff-only origin main
git switch -c feat/realtime-foundation
git push -u origin feat/realtime-foundation
```

实现步骤：

1. 在 `backend/pom.xml` 增加 `spring-boot-starter-websocket`。
2. 开启 WebSocket 支持，注册 `/ws/chat` 和握手拦截器。
3. 新增票据接口，使用 Redis 保存一次性票据：
   - 键：`realtime:ticket:{ticket}`
   - 值：`userId`、`allowedChannels`、`issuedAt`
   - TTL：60 秒
   - 消费：Redis `GETDEL` 或等价原子操作
4. 握手时校验：
   - 票据存在且未使用。
   - 用户状态正常。
   - 用户拥有 `chat:send`。
   - Origin 与前端域名匹配。
5. 从 URL 读取票据后立即完成消费，后续业务日志不记录原始票据。
6. 新增 `RealtimeConnectionRegistry`：
   - `userId -> Set<WebSocketSession>`
   - 支持同一用户多标签页和多设备。
   - 连接关闭时准确移除。
   - 支持按用户和连接 ID 定向推送。
7. 新增统一消息解析器，校验：
   - JSON 格式。
   - `version`。
   - `type`。
   - 消息体大小，建议不超过 32 KB。
   - 文本长度和必填字段。
8. 实现应用层 `ping/pong`：
   - 客户端每 30 秒发送一次心跳。
   - 服务端记录最后活动时间。
   - 90 秒无活动关闭连接。
9. 定义错误码和关闭原因，例如票据无效、权限不足、消息过大、协议版本不支持。
10. 暴露 `RealtimeDeliveryPort`，供消息消费者和业务服务推送事件。
11. 增加测试：
   - 有效票据可握手。
   - 无效、过期、重复票据被拒绝。
   - 多标签页可同时在线。
   - 连接关闭后注册表无残留。

完成标准：

- `/ws/chat` 可以建立连接并完成心跳。
- 同一个票据只能成功使用一次。
- 连接列表不会泄漏已关闭 Session。
- 连接层不依赖聊天业务实现。

此 PR 由管理员优先安排审查，可独立合并。

### PR B-2：聊天消息处理与流式推送

分支名：`feat/realtime-chat-handler`

创建方式：

```powershell
git fetch origin --prune
git switch main
git pull --ff-only origin main
git switch -c feat/realtime-chat-handler
git push -u origin feat/realtime-chat-handler
```

前置：A-1 `feat/chat-stream-core` 与 B-1 已合并。

实现步骤：

1. 实现 `chat.send` 处理器。
2. 每次发消息重新校验会话归属和知识库访问范围。
3. 调用 `ChatStreamService.stream(command, context)`。
4. 收到用户问题后先推送 `ack`，包含 `requestId` 和 `conversationId`。
5. 订阅 `Flux<ChatStreamEvent>` 并推送 `meta/references/delta/done/error`。
6. 同一用户的多个在线连接接收同一回答事件。
7. 客户端断开时取消仅属于该连接的推送订阅，后台任务按 A 的可靠性设计继续执行。
8. 增加：
   - 单用户最大连接数。
   - 单连接最大同时生成数。
   - 发送频率限制。
9. 增加集成测试：
   - 双标签页同步收到事件。
   - 一个标签页关闭后另一个继续收到回答。
   - 越权访问会话被拒绝。
   - 超长文本和超频消息被拒绝。

完成标准：

- 客户端可以通过 WebSocket 完整完成一次 AI 问答。
- 同一用户多端可以同步看到回答。
- 断线不会影响后台回答任务完成。
- B 不需要读取或修改前端代码即可通过测试客户端验收。

## 五、推送复用方式

连接层按以下结构复用：

```text
platform/realtime/
├── config/          WebSocket 配置
├── ticket/          一次性票据
├── handshake/       握手鉴权
├── session/         多端连接注册表
├── protocol/        信封、错误码、序列化
├── heartbeat/       心跳和空闲清理
├── delivery/        按用户或频道推送
└── cluster/         Redis 跨实例转发
```

后续接入任务进度、通知或后台告警时，复用票据、连接注册表和推送端口，只新增业务事件处理。

## 六、每日提交要求

- 提交前执行 `git fetch origin` 并查看 `origin/main` 是否更新。
- PR 只修改本角色的文件范围。
- PR 描述列出：协议变化、鉴权方式、测试方法、连接示例。
- 提供 Postman、WebSocket 客户端或自动化测试的连接步骤。
- 将 PR 编号和前置 PR 编号发给仓库管理员。

## 七、最终验收清单

- [ ] 票据 60 秒过期且只能消费一次。
- [ ] 握手校验登录、账号状态和 `chat:send`。
- [ ] 同一用户多标签页均可在线。
- [ ] 心跳与空闲关闭正常。
- [ ] JSON、版本、大小、频率均有校验。
- [ ] `chat.send/ack/delta/done` 最小链路完整。
- [ ] 越权会话无法发送或读取。
- [ ] 连接层可以被其他业务复用。
- [ ] `mvn test` 通过。
