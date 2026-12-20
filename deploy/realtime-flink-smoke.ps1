param(
    [long]$UserId = 7,
    [long]$KnowledgePointId = 18,
    [string]$SubjectCode = "MATH1"
)

# 【仅回滚用】本脚本针对 pc0 的 deploy\docker-compose.yml 全量栈。
# 正式部署里 Kafka / Flink 跑在服务器（pc1），用 server\scripts\submit-flink-job.ps1。

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $PSScriptRoot "docker-compose.yml"
$envFile = Join-Path $PSScriptRoot ".env.example"

docker compose --env-file $envFile -f $composeFile up -d mysql redis kafka flink-jobmanager flink-taskmanager
docker compose --env-file $envFile -f $composeFile ps

$deadline = (Get-Date).AddMinutes(3)
do {
    $health = docker inspect --format "{{.State.Health.Status}}" kaoyan-kafka 2>$null
    if ($health -eq "healthy") { break }
    Start-Sleep -Seconds 3
} while ((Get-Date) -lt $deadline)
if ($health -ne "healthy") {
    throw "Kafka 未在 3 分钟内 healthy"
}

foreach ($topic in @("kaoyan.learning-events.v1", "kaoyan.profile-updated.v1")) {
    docker exec kaoyan-kafka /opt/kafka/bin/kafka-topics.sh `
        --bootstrap-server localhost:9092 `
        --create --if-not-exists `
        --topic $topic `
        --partitions 3 `
        --replication-factor 1
}

$eventId = "evt-smoke-$([Guid]::NewGuid().ToString('N'))"
$occurredAt = Get-Date -Format "yyyy-MM-dd'T'HH:mm:sszzz"
$payload = @{
    eventId = $eventId
    userId = $UserId
    sessionId = "session-smoke"
    eventType = "CHAT_QUESTION_ASKED"
    occurredAt = $occurredAt
    subjectCode = $SubjectCode
    knowledgePointId = $KnowledgePointId
    messageId = 200
    resourceType = "MESSAGE"
    resourceId = 200
    durationMs = 0
    metadata = @{ scene = "SMOKE_TEST" }
} | ConvertTo-Json -Compress -Depth 5

$line = "$UserId`:$payload"
$line | docker exec -i kaoyan-kafka /opt/kafka/bin/kafka-console-producer.sh `
    --bootstrap-server localhost:9092 `
    --topic kaoyan.learning-events.v1 `
    --property parse.key=true `
    --property key.separator=:

Write-Host "已发送 eventId=$eventId，等待 Flink 生成画像..."
Start-Sleep -Seconds 8

$redisKey = "learning:profile:$UserId`:$SubjectCode`:$KnowledgePointId"
docker exec kaoyan-redis redis-cli GET $redisKey

$mysqlUser = (Get-Content $envFile |
    Where-Object { $_ -match '^MYSQL_USER=' } |
    Select-Object -First 1) -replace '^MYSQL_USER=', ''
$mysqlPass = (Get-Content $envFile |
    Where-Object { $_ -match '^MYSQL_PASSWORD=' } |
    Select-Object -First 1) -replace '^MYSQL_PASSWORD=', ''
docker exec -e "MYSQL_PWD=$mysqlPass" kaoyan-mysql mysql "-u$mysqlUser" kaoyan_ai -e `
    "SELECT user_id, subject_code, knowledge_point_id, mastery_score, confusion_score, question_count_5m, wrong_count_30m, profile_version FROM realtime_user_profile WHERE user_id=$UserId AND knowledge_point_id=$KnowledgePointId;"

$jobs = docker exec kaoyan-flink-jobmanager wget -qO- http://localhost:8081/jobs/overview |
    ConvertFrom-Json
$jobs.jobs | Select-Object name, state, 'last-modification' | Format-Table -AutoSize

if (-not ($jobs.jobs | Where-Object { $_.state -eq "RUNNING" })) {
    Write-Warning "Flink 作业未运行，请先执行 .\deploy\start-realtime.ps1"
}

Write-Host "Smoke 测试完成。重复发送同一 eventId 时，Flink 1 小时去重 State 不应再次加困惑度。"
