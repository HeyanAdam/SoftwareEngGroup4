# JUnit 全流程测试执行报告

- 项目：SoftwareEngGroup4（kaoyan 考研助手）
- 执行时间：2026-12-19 11:39–11:49（UTC+8）
- 代码基线：commit `27332a5`（main），工作区有未跟踪文件（仅 `.idea/runConfigurations/*.xml`），源码无改动
- 执行环境：Windows 11 / JDK 17.0.12 (Oracle, E:\tool\JDK 17) / Apache Maven 3.9.16 / 本地 Maven 镜像 aliyunmaven
- 约束：代码仓库只读，未修改任何源码、pom.xml、测试文件；所有产物写在 `E:\SoftwareEngGroup4-report\`

---

## 一、总体结论

| 指标 | 后端 kaoyan-backend | 流处理 realtime-recommendation |
|---|---|---|
| 测试类 | 103 | 1 |
| 用例数 | **605** | **4** |
| 通过 | 592 | 4 |
| 失败 (failure) | **0** | 0 |
| 错误 (error) | **0** | 0 |
| 跳过 (skipped) | **13** | 0 |
| 构建 | BUILD SUCCESS | BUILD SUCCESS |
| 用例耗时 | 16.1 s | 0.05 s |

**判定：清洁构建下全部已执行用例 100% 通过，无断言失败、无异常退出。** 但 13 个用例（占 2.1%）因本地缺少中间件被自动跳过，这部分功能链路**未被验证**，不能计入"通过"。

---

## 二、执行步骤与每步结果

| # | 步骤 | 命令（工作目录 backend） | 结果 |
|---|---|---|---|
| 1 | 基线记录 | `git rev-parse --short HEAD` / `git status` | 27332a5；仅 .idea 未跟踪文件 |
| 2 | 中间件端口探测 | 6379/5672/9200/9092/9000 | **全部 False**（无 Redis/RabbitMQ/ES/Kafka/MinIO） |
| 3 | 增量构建全量测试 | `mvn -B -Dmaven.test.failure.ignore=true test` | 605 用例，**1 失败**、13 跳过（见第四节） |
| 4 | 覆盖率采集 | `mvn org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent test ...:report` | BUILD SUCCESS，行覆盖 50.1% |
| 5 | 流处理模块测试 | `mvn -B test`（stream-jobs/realtime-recommendation） | 4 用例全通过 |
| 6 | **clean 后重跑** | `mvn -B clean test -Dmaven.test.failure.ignore=true` | 605 用例，**0 失败**、13 跳过，BUILD SUCCESS |
| 7 | 覆盖率重生成 | 同上 jacoco 命令 | 行覆盖 50.1%，HTML 报告已归档 |
| 8 | 报告汇总 | 解析 `target/surefire-reports/*.xml` | 本文件 |

> 说明：步骤 3 的 1 个失败在步骤 6 的 clean 构建中消失，定位结论见第四节，属于**构建卫生问题**而非业务缺陷。

---

## 三、分层结果（clean 构建）

| 层级 | 测试类 | 用例 | 失败 | 跳过 | 耗时 |
|---|---|---|---|---|---|
| `common`（mybatis/security/web 基础设施） | 7 | 46 | 0 | 0 | 2.4 s |
| `platform`（AI/实时/缓存/监控/迁移） | 20 | 92 | 0 | 0 | 3.6 s |
| `modules`（auth/chat/knowledge/learning/search…业务） | 74 | 462 | 0 | 11 | 9.8 s |
| 根包（MqTest、MqIntegrationTest） | 2 | 5 | 0 | 2 | 0.2 s |
| **合计** | **103** | **605** | **0** | **13** | **16.1 s** |

### 契约测试（接口形状回归）
`AuthApiContractTest`(9)、`StudyAndRecommendationApiContractTest`(15)、`NotificationApiContractTest`、`PersonaApiContractTest`、`ImageQuestionApiContractTest`(3)、`KnowledgeAdminApiContractTest`(10)、`AdminDashboardApiContractTest`(5)、`AdminDashboardContractTest`(4) —— **全部通过**，前后端协议层稳定。

### 用例最多的模块
`StudyAndRecommendationApiContractTest` 15、`DocumentAdminServiceTest` 13、`RealtimeMessageParserTest` 12、`ChatStreamServiceTest` 11、`PermissionCatalogTest` 11。

### 耗时 Top5（拖慢 CI 的元凶，单类 >0.7 s）
1. `SystemHealthMetricsServiceTest` 2.43 s
2. `AccountStatusGuardTest` 1.75 s
3. `AdminDashboardApiContractTest` 1.25 s
4. `CaptchaServiceTest` 0.80 s
5. `DocumentAdminServiceTest` 0.75 s

---

## 四、跳过的 13 个用例（环境阻塞，非通过）

| 测试类 | 跳过数 | 依赖 | 原因 |
|---|---|---|---|
| `SearchEsIntegrationTest` | 10 | Elasticsearch 9200 | 本地无 ES 实例，`@EnabledIf` 前置条件不满足自动跳过 |
| `MqIntegrationTest` | 2 | RabbitMQ 5672 / Kafka | 同上 |
| `SaTokenRedisIntegrationTest` | 1 | Redis 6379 | 同上 |

**影响**：搜索索引链路、消息队列投递链路、Sa-Token 会话共享链路**在本轮完全没有被验证**。项目未引入 Testcontainers，这三条依赖无法自愈，只能人工起中间件或依赖 CI 环境。

---

## 五、唯一一次失败：`FlywayMigrationVersionTest.migrationVersionsMustBeUnique`

**增量构建下报错**：

```
Flyway 迁移版本必须唯一，发现重复版本: 24
  -> V24__flink_realtime_recommendation.sql, V24__search_index_sync.sql
```

**根因定位（已证实）**：
- 测试用 `PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/V*__*.sql")` 扫描**类路径**；
- 源码目录 `backend/src/main/resources/db/migration/` 下**只有** `V24__flink_realtime_recommendation.sql`，全仓库检索也只有一个 V24；
- `V24__search_index_sync.sql` 只存在于 `backend/target/classes/db/migration/` —— 是历史构建残留（源码中该脚本已改名/删除，`target` 未被清理）；
- 执行 `mvn clean test` 后该用例**通过**，605 用例全绿。

**结论与建议（这是真实的技术债，不是假问题）**：
1. 本仓库存在"增量构建产生假失败"的陷阱：**跑测试必须带 `clean`**，CI 应固定为 `mvn clean test`（当前 `.github/workflows/backend-ci.yml` 用的是裸 `mvn test`，若 runner 复用缓存目录会出现同类假红/假绿）。
2. 该测试扫描的是构建输出而非源码，属于"间接断言"，建议改为直接扫描 `src/main/resources` 目录，避免被残留物污染。
3. 删除/重命名迁移脚本后，开发者本地必须 `mvn clean`，否则 Flyway 会读到已废弃的脚本。

---

## 六、覆盖率（JaCoCo 0.8.12，行覆盖）

**总体：行 50.1%（5882/11740）、分支 40.8%、方法 52.9%**

| 包 | 行覆盖 | 分支覆盖 | 方法覆盖 |
|---|---|---|---|
| `dto` | 70.0% | 0% | 57.1% |
| `modules` | 53.0% | 42.4% | 56.1% |
| `common` | 46.7% | 31.5% | 43.0% |
| `platform` | 37.5% | 34.3% | 45.5% |

**高覆盖样板（可作团队标杆）**
`TextSplitter` 96.5%（85 行）、`SubjectRecognitionService` 96.2%、`DashboardSummaryService` 95.7%、`DashboardStatisticsService` 94.6%、`SearchService` 93.2%（322 行）、`KnowledgePointResolver` 92.2%、`SearchCorrectionService` 91.0%、`PersonaSettingsService` 90.4%。

**零覆盖且体量较大的核心类（风险点，优先补测）**

| 类 | 未覆盖行 | 风险说明 |
|---|---|---|
| `ChatService` | 151 | 会话主流程，纯靠集成/手工验证 |
| `UserProfileService` | 102 | 用户资料读写 |
| `RealtimeChatHandler` | 93 | WebSocket 生成主链路 |
| `RbacInitializer` | 91 | 权限初始化，出错影响全局鉴权 |
| `MinioStorageService` | 83 | 附件存储 |
| `LocalQuestionVisionClient` | 79 | 拍照搜题视觉兜底 |
| `IdempotencyService` | 77 | 幂等控制，重复提交防线 |
| `QuestionFileTextExtractor` | 74 | 题库文件解析 |
| `ImageQuestionTaskHandler` | 66 | 拍题任务调度 |
| `AuthIdempotencyService` / `SearchIndexSyncConsumer` | 55 / 55 | 认证幂等、索引同步消费 |

> 覆盖率口径说明：50.1% 是"被测到的行占比"，其中 `controller`/`config`/`dto` 等胶水代码天然低覆盖，不必强刷；但上表 11 个类合计约 950 行**属于业务核心**，零覆盖是实打实的缺口。

---

## 七、技术债与风险清单

1. **无 Testcontainers**：3 个集成测试只能靠人工起中间件，CI 上若未配置则长期跳过，等于没有集成验证。
2. **CI 未 clean**：`backend-ci.yml` 用 `mvn test`，存在第五节所述的残留污染风险，建议改 `mvn clean test`。
3. **pom 未配置 surefire**：无超时约束（挂起用例会让 CI 卡满时长）、无并行执行、无 `@Tag` 分层（unit / integration 无法一键分离）。
4. **无覆盖率门禁**：JaCoCo 未进 pom，覆盖率只能命令行临时生成，无法在 PR 上阻止覆盖率下降。
5. **前端 vitest 不在本轮范围**：`frontend` 使用 vitest（`npm test` → `vitest run`），与 JUnit 报告分开统计，未执行。
6. **13 个跳过用例应显式可见**：建议在 CI 里输出 skipped 列表并设阈值，防止"跳过当通过"。

---

## 八、产物清单

| 文件 | 内容 |
|---|---|
| `E:\SoftwareEngGroup4-report\JUnit测试执行报告.md` | 本报告 |
| `E:\SoftwareEngGroup4-report\clean-test.log` | clean 全量测试原始日志（最终结论依据） |
| `E:\SoftwareEngGroup4-report\full-test.log` | 增量构建日志（含唯一失败现场） |
| `E:\SoftwareEngGroup4-report\jacoco-run.log` | 覆盖率采集日志 |
| `E:\SoftwareEngGroup4-report\stream-jobs-test.log` | 流处理模块测试日志 |
| `E:\SoftwareEngGroup4-report\jacoco\index.html` | JaCoCo 覆盖率 HTML（可从包→类→行下钻） |
| `E:\SoftwareEngGroup4\backend\target\surefire-reports\*.xml` | 原始 XML 报告（被下次 clean 覆盖，如需长期留存请另存） |

---

## 九、复现命令（可直接粘贴执行）

```powershell
cd E:\SoftwareEngGroup4\backend
mvn -B clean test "-Dmaven.test.failure.ignore=true"
mvn -B "-Dmaven.test.failure.ignore=true" org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.12:report

cd E:\SoftwareEngGroup4\stream-jobs\realtime-recommendation
mvn -B test
```

单类/单方法定位：

```powershell
mvn -B test "-Dtest=FlywayMigrationVersionTest"
mvn -B test "-Dtest=FlywayMigrationVersionTest#migrationVersionsMustBeUnique"
```

若要先跑通集成测试，需先启动 Redis(6379)、RabbitMQ(5672)、Elasticsearch(9200)，再执行：

```powershell
mvn -B test "-Dtest=SaTokenRedisIntegrationTest"
mvn -B test "-Dtest=MqIntegrationTest"
mvn -B test "-Dtest=SearchEsIntegrationTest"
```
