# 文件上传引擎（B）

> 维护人：B（前端上传引擎）　消费者：D（页面接入）　评审：A（接口参数）、C（认证接入）

接口前缀 `/api/v1/files`，请求走统一请求层 `shared/api/request.ts`（Token 存 `sa_token`，401 统一清登录态并派发 `auth:unauthorized`）。

> **当前接入现状（2026-12-19）**：文件模块不再提供独立的文件管理页面与上传 UI 组件——原 `FilePage.vue`、`upload/UploadEntry.vue`、`components/FileTable.vue` 已删除，学生端菜单里的 `/learn/files` 重定向到 `/learn/docs`（见 `app/router/index.ts`）。
> 前端真正接入分片上传的业务入口是 `features/interview/lib/upload.ts`：复试录制文件 ≤50MB 走 `uploadSmall` 直传，超过 50MB 才实例化 `UploadEngine` 走分片，完成后取 `FileObject.id` 提交到 `POST /interview/sessions/{id}/media`。

## 1. 文件清单

| 文件 | 职责 |
| --- | --- |
| `file.api.ts` | 全部文件接口（上传 / 会话 / 列表 / 详情 / 删除 / 下载地址） |
| `file.error.ts` | `FileApiError` 与 `ApiError` 的归一化（保留 `retriable` / `httpStatus`） |
| `types.ts` | 文件与上传任务类型（字段对齐后端 `FileObject` / `FileUploadSession`） |
| `hash.worker.ts` | Worker 内增量 SHA-256；分片哈希优先 `crypto.subtle`，非安全上下文回落纯 JS |
| `uploader.ts` | 上传状态机：小文件 / 批量 / 分片 / 重试 / 暂停续传 / 本地会话记录 |

## 2. 业务接入方式

`features/interview/lib/upload.ts` 的 `uploadRecording` 把录制 Blob 包装成 `File` 后：

- `file.size <= 50MB`：调 `uploadSmall(file, 'interview', onProgress)` 直传；
- 超过 50MB：新建 `UploadEngine`，`addFiles([file], 'interview')` + `start()`，通过 `onCompleted` 拿 `FileObject`；
- 页面只需要传入进度回调并接收最终的 `FileObject.id`。

引擎本身对外 API：

- `engine.addFiles(files, scene)` / `engine.start()` 入队并开始上传；
- `engine.tasks` 是响应式任务列表，调用方可直接渲染；
- 通过 `engine` 调用 `pauseTask / resumeTask / cancelTask / retryTask`；
- 本地记录由引擎读写；若要做“刷新后续传”，用户需重新选择原文件，由 `resumeWithFiles` 按指纹匹配并复用会话。

## 3. 行为约定

- 阈值：`file.size <= 50MB` 走直传；超过走分片（分片 5MB，与后端一致）。
- 批量：同场景小文件按 **≤20 个/批 且 ≤50MB/批** 拆批，调 `POST /files/upload`。
- 分片：并发 3；失败按 1s / 2s / 4s 重试，最多 3 次；401 / 403 / 400 / 409 立即失败不重试。
- 暂停：不再启动新分片，在途分片结束，保留服务端会话；继续时先查会话再补缺失分片。
- 取消：取消服务端会话并删本地记录。
- 刷新续传：本地记录键 `kaoyan.file.upload-sessions.v1`，指纹 `文件名:大小:最后修改时间`（哈希算完后再核对）；
  用户重新选择文件后按名称/大小/最后修改时间匹配，再比对 SHA-256，一致才复用会话。

## 4. 请求与错误

- 所有接口走 `shared/api/request.ts`；上传类请求单独设置 120s 超时（默认 15s 不够传大文件）。
- 统一请求层抛出的 `ApiError` 在 `file.error.ts` 归一化为 `FileApiError`：
  - `httpStatus=401/403`：上传引擎停止后续任务并提示重新登录/无权限；
  - 无响应（网络/超时）或 502/503/504：`retriable=true`，分片会自动重试；
  - 400/409 等业务错误：`retriable=false`，直接失败。

## 5. 测试

```bash
npm test          # 一次性跑完
npm run test:watch
```

`src/features/file/__tests__/uploader.spec.ts` 共 11 条，覆盖：

- 50MB 阈值判定（50MB 直传 / 50MB+1 分片）
- 拆批规则（25 个 → 20+5；20MB×3 → 2+1）
- 指纹格式（名称:大小:最后修改时间[:哈希]）
- 小文件直传全流程与 `completed(file)` 事件
- 51MB 分片：11 片、并发峰值 ≤3、合并成功、本地记录清空
- 25 个小文件按批上传（两批）
- 暂停 → 继续，仍能完成
- 取消 → `CANCELLED` 且调用服务端取消会话
- 401 → `FAILED` 并提示重新登录
- 分片 503 自动重试用例
- 本地续传记录的损坏降级与按 sessionId 删除

引擎依赖通过构造参数注入（`api` / `hasher` / `retryDelays`），所以单测不打网络、不起 Worker；
生产代码默认用真实 `file.api.ts` 和 Worker 哈希。
