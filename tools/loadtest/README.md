# JMeter 压测 / 安全测试说明（考研 AI 导学系统）

> 工具：Apache JMeter 5.6.3（LoadRunner 等价开源负载工具）。
> 被测后端：本机 `http://localhost:8080`，接口前缀 `/api/v1`，后台 `/api/v1/admin`。
> 认证头：`Authorization: Bearer <token>`；统一响应体 `{code,message,data}`。

## 一、目录与文件

| 文件 | 说明 | 是否入库 |
|---|---|---|
| `kaoyan-loadtest.jmx` | 测试计划：A 未授权 / B 正向 / C 垂直越权 / D 并发可用性 | 入库 |
| `tokens.csv.example` | 令牌模板（占位） | 入库 |
| `tokens.csv` | 真实令牌，**本地填写，不提交 Git** | 忽略 |
| `results/` | 运行产物（jtl / HTML 报告） | 忽略 |

## 二、跑之前准备

1. 确认后端已启动、8080 可访问（`http://localhost:8080/api/v1/health`）。
2. 取两个令牌：
   - 学生端：浏览器打开前端 `http://localhost:8088` 登录 → F12 → 应用/Application → 本地存储/Local Storage → 复制 `sa_token` 的值。
   - 后台端：后台管理页登录后 → 复制 `sa_admin_token` 的值。
3. 把 `tokens.csv.example` 复制为 `tokens.csv`，填入：

   ```csv
   student_token,admin_token
   <学生token>,<后台token>
   ```

   > 登录有图形验证码，脚本无法自动登录；令牌有效期内复用，过期重新取。

## 三、怎么跑

### 方式 1：命令行（非 GUI，压测用这个）

在本目录 `tools/loadtest/` 下执行：

```powershell
# JMeter 安装目录（本机）
$jmeter = "C:\Users\毕美灵\tools\apache-jmeter-5.6.3\bin\jmeter.bat"

# 跑完整计划，结果落 results/kaoyan-summary.jtl
& $jmeter -n -t "kaoyan-loadtest.jmx" -l "results\kaoyan-summary.jtl"

# 跑完生成 HTML 报告（目录需为空或不存在）
& $jmeter -g "results\kaoyan-summary.jtl" -o "results\report"
```

### 方式 2：图形界面（调试 / 看结果树）

```powershell
& "C:\Users\毕美灵\tools\apache-jmeter-5.6.3\bin\jmeter.bat"
```

打开 `kaoyan-loadtest.jmx`，点绿色运行按钮；「查看结果树」可逐请求看响应体与断言。

## 四、场景与预期结果

| 场景 | 线程组 | 携带令牌 | 探测内容 | 预期（安全通过） |
|---|---|---|---|---|
| A 未授权拦截 | `A-未授权访问拦截` | 无 | 学生业务接口 + 后台接口 | HTTP **401**，业务码 **10001** |
| B 正向访问 | `B-正向访问(学生token)` | 学生 token | 学生本人业务数据 | HTTP **200**，业务码 **0** |
| C 垂直越权 | `C-垂直越权(学生token打后台)` | 学生 token | 后台用户/角色/权限/日志 | HTTP **403**，业务码 **10008**（无接口权限） |
| D 并发可用性 | `D-并发可用性(学生token)` | 学生 token | 今日概览 / 推荐 / 未读数 | 观察响应时间、错误率、系统拐点 |

业务码对照：`0` 成功 · `10001` 未登录 · `10008` 无接口权限 · `10009` 无权访问该数据 · `10010` 限流 · `90000` 服务器异常。

### 并发参数（D 组，可按机器调整）

- 线程数 `num_threads`：当前 10；`ramp_time`：10 秒；持续 `duration`：60 秒；每线程循环 3 次。
- 加压建议：先 10 → 30 → 50 逐步加，记录响应时间 / 错误率拐点；不要一上来压到很高。

## 五、结果怎么看

- **汇总报告（Summary Report）**：Average（平均响应时间）、Throughput（吞吐）、Error %（错误率）、Max（最大响应时间）。
- **jtl 关键列**：`responseCode`（HTTP 码）、`success`（是否通过断言）、`elapsed`（耗时 ms）。
- **HTML 报告**：响应时间分布、并发曲线、错误明细；答辩截图取「Transactions per Second」「Response Time」两张图。
- 判定口径：
  - A 组全部 401/10001 → 认证边界有效；
  - C 组全部 403/10008 → 垂直越权被拦；
  - B/D 组不应出现 10001/10008/10009/90000；出现 10010 说明触发限流，记录限流阈值。

## 六、安全测试边界（答辩务必说清）

JMeter（含 LoadRunner）是**负载 / 并发测试工具**，不是漏洞扫描器。它在安全侧只能从并发角度验证：认证拦截、越权隔离、限流防爆破、高并发可用性。

以下项**不在 JMeter 覆盖范围**，需用其他手段补充手测，报告中单独列：

| 类别 | 补充手段 |
|---|---|
| 水平越权（A 用户读 B 用户数据） | Postman / 浏览器双账号手工改资源 ID 对照 |
| SQL 注入 / XSS / 路径穿越 | Postman 构造 payload 观察报错与堆栈；OWASP ZAP 粗扫 |
| 文件上传安全 | 手工上传改后缀 / 魔数，检查类型校验 |
| CSRF / 敏感信息泄露 | 核对响应体是否带密码、token、堆栈、内网地址 |
| 依赖组件漏洞 | 依赖清单扫描（如 OWASP Dependency-Check） |
| 单元 / 接口逻辑覆盖 | JUnit 单测、Diffblue Cover 覆盖率（本组其他成员负责） |

## 七、常见问题

- **B/C/D 全是 401**：`tokens.csv` 没填或 token 已过期；重新取 token 再跑。
- **断言失败**：先在「查看结果树」看响应体实际业务码，对照第四节表格调整断言文案。
- **压测把本机压崩**：降低 D 组线程数和循环次数；先小批量验证再逐步加压。
