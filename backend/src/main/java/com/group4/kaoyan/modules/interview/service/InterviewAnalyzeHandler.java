package com.group4.kaoyan.modules.interview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.entity.InterviewReport;
import com.group4.kaoyan.modules.interview.entity.InterviewSession;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewReportMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewSessionMapper;
import com.group4.kaoyan.platform.ai.llm.LlmClient;
import com.group4.kaoyan.platform.ai.llm.LlmClient.Msg;
import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 复试分析任务执行体：取媒体 → 本地 ASR 转写 → Java 侧算口语指标 → LLM 严格 schema 评分
 * → INSERT IGNORE 报告 → 会话 FINISHED → 任务 SUCCEEDED。
 *
 * <p>照抄图片题 Handler 范式：在 RabbitMQ 监听线程里跑，不读任何登录态，
 * 身份全部来自任务载荷；幂等靠 {@code markRunning} 条件 UPDATE +
 * 「报告已存在直接成功收口」双保险，重复消费不再调模型。</p>
 *
 * <p>降级红线：LLM 输出解析失败重试 2 次后降级为「四维默认 60 + 一条降级建议」，
 * 绝不因为模型抽风把任务打成 500/FAILED；转写为空/过短才是不可重试失败。
 * 日志只记 sessionId/taskId/异常类型，不打印音频地址、Token 与转写全文。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewAnalyzeHandler {

    /** 转写少于该字数视为无效作答（不可重试失败）。 */
    static final int MIN_TRANSCRIPT_CHARS = 10;
    /** LLM 评分最多尝试次数：1 次正常 + 2 次重试，仍失败则降级。 */
    static final int MAX_LLM_ATTEMPTS = 3;
    /** 降级报告的默认分数（契约：四维默认 60）。 */
    static final BigDecimal DEGRADED_SCORE = new BigDecimal("60.00");
    static final String DEGRADED_SUGGESTION = "分析降级，仅给总分：本次模型评分不可用，总分按默认规则给出，建议重新发起分析。";
    static final int MAX_SUGGESTIONS = 3;
    /** Prompt 里最多带的转写片段数，防止超长请求。 */
    private static final int MAX_PROMPT_SEGMENTS = 60;
    private static final String MODEL_NAME_FALLBACK = "local-transcribe";

    private final AsyncTaskMapper asyncTaskMapper;
    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final InterviewSessionService sessionService;
    private final FileService fileService;
    private final StorageService storageService;
    private final LocalTranscribeClient transcribeClient;
    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;

    /** LLM 评分结果（解析成功或降级产物），degraded 标记是否走了降级。 */
    record Scoring(BigDecimal totalScore, BigDecimal logic, BigDecimal completeness,
                   BigDecimal expression, BigDecimal professional,
                   List<Map<String, Object>> sentenceFeedback, List<String> suggestions,
                   boolean degraded) {
    }

    public void handle(Long taskId) {
        AsyncTask task = asyncTaskMapper.selectById(taskId);
        if (task == null) {
            throw new InterviewAnalyzeException("任务不存在：" + taskId, false);
        }
        if (!InterviewSessionService.TASK_TYPE.equals(task.getTaskType())) {
            throw new InterviewAnalyzeException("任务类型不是复试分析：" + task.getTaskType(), false);
        }
        if (AsyncTask.STATUS_CANCELLED.equals(task.getStatus())) {
            log.info("任务已取消，跳过 taskId={}", taskId);
            return;
        }
        if (asyncTaskMapper.markRunning(taskId, 10) == 0) {
            // 已被其他实例处理或已终态：重复投递直接忽略
            log.info("任务状态不可执行，跳过 taskId={} status={}", taskId, task.getStatus());
            return;
        }

        Map<String, Object> payload = sessionService.payloadMap(task);
        Long sessionId = toLong(payload.get("sessionId"));
        Long fileId = toLong(payload.get("fileId"));
        String objectKey = string(payload.get("objectKey"));
        String contentType = string(payload.get("contentType"));
        if (sessionId == null || objectKey == null || objectKey.isBlank()) {
            throw new InterviewAnalyzeException("任务载荷缺少 sessionId/objectKey", false);
        }

        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new InterviewAnalyzeException("会话不存在：" + sessionId, false);
        }

        // 重复消费：报告已存在 → 直接成功收口，不再调转写与模型
        InterviewReport existing = reportMapper.selectBySessionId(sessionId);
        if (existing != null) {
            sessionMapper.markFinished(sessionId);
            asyncTaskMapper.finish(taskId, AsyncTask.STATUS_SUCCEEDED,
                    Map.of("sessionId", sessionId, "duplicate", true), null);
            log.info("报告已存在，重复消费直接收口 sessionId={} taskId={}", sessionId, taskId);
            return;
        }

        InterviewQuestion question = questionMapper.selectById(session.getQuestionId());
        if (question == null) {
            throw new InterviewAnalyzeException("题目不存在：" + session.getQuestionId(), false);
        }

        // 防任务伪造：媒体必须仍属于会话所有者（getOwned 对非本人/不存在一律 404）
        FileObject file = fileService.getOwned(session.getUserId(), fileId);
        byte[] media = download(objectKey, file);

        LocalTranscribeClient.Transcription transcription;
        try {
            transcription = transcribeClient.transcribe(media, contentType);
        } catch (LocalTranscribeClient.TranscribeException e) {
            throw new InterviewAnalyzeException(e.getMessage(), e.isRetryable(), e);
        }

        String text = transcription.text() == null ? "" : transcription.text().trim();
        int charCount = transcription.charCount() > 0 ? transcription.charCount() : text.length();
        if (text.isEmpty() || charCount < MIN_TRANSCRIPT_CHARS) {
            // 音频里没有人声/转写过短：重试也不会变好，直接不可重试失败
            throw new InterviewAnalyzeException("转写内容为空或过短，请重新录制作答", false);
        }

        BigDecimal speakRate = InterviewMetricsCalculator.speakRate(charCount,
                transcription.durationSeconds());
        int fillerCount = InterviewMetricsCalculator.fillerCount(text);
        int longPauseCount = InterviewMetricsCalculator.longPauseCount(transcription.segments());

        Scoring scoring = scoreWithRetry(question, text, transcription.segments(),
                speakRate, fillerCount, longPauseCount, sessionId);

        InterviewReport report = buildReport(session, transcription, text,
                speakRate, fillerCount, longPauseCount, scoring);
        // INSERT IGNORE + uk_report_session：并发/重跑兜底，绝不产生第二份报告
        reportMapper.insertIgnore(report);
        sessionMapper.markFinished(sessionId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionId", sessionId);
        result.put("degraded", scoring.degraded());
        asyncTaskMapper.finish(taskId, AsyncTask.STATUS_SUCCEEDED, result, null);
        log.info("复试分析完成 sessionId={} taskId={} degraded={}",
                sessionId, taskId, scoring.degraded());
    }

    // ============ 下载 ============

    private byte[] download(String objectKey, FileObject file) {
        try (InputStream in = storageService.download(objectKey)) {
            if (in == null) {
                throw new InterviewAnalyzeException("媒体文件已丢失，请重新上传", false);
            }
            return in.readAllBytes();
        } catch (InterviewAnalyzeException e) {
            throw e;
        } catch (Exception e) {
            log.warn("读取媒体失败 fileId={} type={}", file == null ? null : file.getId(),
                    e.getClass().getSimpleName());
            throw new InterviewAnalyzeException("读取媒体失败：" + e.getMessage(), true, e);
        }
    }

    // ============ LLM 评分 ============

    /** 最多 {@link #MAX_LLM_ATTEMPTS} 次；全部失败降级为默认分 + 一条降级建议，绝不抛出。 */
    Scoring scoreWithRetry(InterviewQuestion question, String transcript,
                           List<LocalTranscribeClient.Segment> segments,
                           BigDecimal speakRate, int fillerCount, int longPauseCount,
                           Long sessionId) {
        List<Msg> messages = List.of(
                Msg.system("你是资深的考研复试面试评委，擅长对考生的口头作答做结构化评分。"
                        + "严格按 JSON schema 输出，分数为 0~100 的数字，建议用中文、最多 3 条。"),
                Msg.user(buildPrompt(question, transcript, segments,
                        speakRate, fillerCount, longPauseCount)));
        for (int attempt = 1; attempt <= MAX_LLM_ATTEMPTS; attempt++) {
            try {
                String raw = llmClient.chatJson(messages, "interview_scoring", scoreSchema(), 0.2);
                Scoring parsed = parseScoring(raw);
                if (parsed != null) {
                    return parsed;
                }
                log.warn("复试评分输出不合法 sessionId={} attempt={}", sessionId, attempt);
            } catch (Exception e) {
                log.warn("复试评分调用失败 sessionId={} attempt={} type={}",
                        sessionId, attempt, e.getClass().getSimpleName());
            }
        }
        log.warn("复试评分降级 sessionId={}：使用默认分与降级建议", sessionId);
        return degradedScoring();
    }

    String buildPrompt(InterviewQuestion question, String transcript,
                       List<LocalTranscribeClient.Segment> segments,
                       BigDecimal speakRate, int fillerCount, int longPauseCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("【面试题目】\n").append(question.getContent()).append('\n');
        sb.append("科目：").append(question.getSubject())
                .append("；类别：").append(question.getCategory()).append('\n');
        // reference_points 只作为评分依据进入 Prompt，任何对外接口都不得返回
        sb.append("【评分参考要点（仅用于评分，绝不返回给学生）】\n")
                .append(question.getReferencePoints() == null ? "（无）" : question.getReferencePoints())
                .append('\n');
        sb.append("【考生作答转写全文】\n").append(transcript).append('\n');
        sb.append("【时间轴片段（start/end 为毫秒）】\n");
        if (segments != null) {
            int limit = Math.min(segments.size(), MAX_PROMPT_SEGMENTS);
            for (int i = 0; i < limit; i++) {
                LocalTranscribeClient.Segment seg = segments.get(i);
                sb.append('[').append(seg.start()).append('-').append(seg.end()).append("ms] ")
                        .append(seg.text()).append('\n');
            }
        }
        sb.append("【口语指标（Java 侧已算好，评分时参考）】\n")
                .append("语速(字/分钟)：").append(speakRate)
                .append("；口头禅次数：").append(fillerCount)
                .append("；长停顿(>2s)次数：").append(longPauseCount).append('\n');
        sb.append("请给出：totalScore 总分，logicScore 逻辑、completenessScore 完整性、")
                .append("expressionScore 表达、professionalScore 专业度四个维度分（0~100），")
                .append("sentenceFeedback 逐段反馈（startMs/endMs/text/issue/level，")
                .append("level 取 INFO/WARN/ERROR，不超过 8 段），suggestions 不超过 3 条中文改进建议。")
                .append("只输出 JSON。");
        return sb.toString();
    }

    /** json_schema strict：全部字段 required + additionalProperties=false。 */
    Map<String, Object> scoreSchema() {
        Map<String, Object> feedbackProps = new LinkedHashMap<>();
        feedbackProps.put("startMs", Map.of("type", "number"));
        feedbackProps.put("endMs", Map.of("type", "number"));
        feedbackProps.put("text", Map.of("type", "string"));
        feedbackProps.put("issue", Map.of("type", "string"));
        feedbackProps.put("level", Map.of("type", "string", "enum", List.of("INFO", "WARN", "ERROR")));
        Map<String, Object> feedbackItem = new LinkedHashMap<>();
        feedbackItem.put("type", "object");
        feedbackItem.put("properties", feedbackProps);
        feedbackItem.put("required", List.copyOf(feedbackProps.keySet()));
        feedbackItem.put("additionalProperties", false);

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("totalScore", Map.of("type", "number"));
        props.put("logicScore", Map.of("type", "number"));
        props.put("completenessScore", Map.of("type", "number"));
        props.put("expressionScore", Map.of("type", "number"));
        props.put("professionalScore", Map.of("type", "number"));
        props.put("sentenceFeedback", Map.of("type", "array", "maxItems", 8, "items", feedbackItem));
        props.put("suggestions", Map.of("type", "array", "maxItems", MAX_SUGGESTIONS,
                "items", Map.of("type", "string")));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "object");
        root.put("properties", props);
        root.put("required", List.copyOf(props.keySet()));
        root.put("additionalProperties", false);
        return root;
    }

    /** 解析模型输出；缺分数、结构不对都返回 null（触发重试/降级），不抛异常。 */
    Scoring parseScoring(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(text.substring(start, end + 1));
            if (!root.path("totalScore").isNumber() || !root.path("logicScore").isNumber()
                    || !root.path("completenessScore").isNumber()
                    || !root.path("expressionScore").isNumber()
                    || !root.path("professionalScore").isNumber()) {
                return null;
            }
            List<Map<String, Object>> feedback = new ArrayList<>();
            JsonNode feedbackNode = root.path("sentenceFeedback");
            if (feedbackNode.isArray()) {
                for (JsonNode item : feedbackNode) {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("startMs", item.path("startMs").asLong(0));
                    entry.put("endMs", item.path("endMs").asLong(0));
                    entry.put("text", item.path("text").asText(""));
                    entry.put("issue", item.path("issue").asText(""));
                    entry.put("level", normalizeLevel(item.path("level").asText("INFO")));
                    feedback.add(entry);
                }
            }
            List<String> suggestions = new ArrayList<>();
            JsonNode suggestionsNode = root.path("suggestions");
            if (suggestionsNode.isArray()) {
                for (JsonNode item : suggestionsNode) {
                    String value = item.asText("").trim();
                    if (!value.isEmpty()) {
                        suggestions.add(value);
                    }
                }
            }
            return new Scoring(
                    BigDecimal.valueOf(root.path("totalScore").asDouble()),
                    BigDecimal.valueOf(root.path("logicScore").asDouble()),
                    BigDecimal.valueOf(root.path("completenessScore").asDouble()),
                    BigDecimal.valueOf(root.path("expressionScore").asDouble()),
                    BigDecimal.valueOf(root.path("professionalScore").asDouble()),
                    feedback, suggestions, false);
        } catch (Exception e) {
            log.warn("复试评分 JSON 解析失败：{}", e.getClass().getSimpleName());
            return null;
        }
    }

    static Scoring degradedScoring() {
        return new Scoring(DEGRADED_SCORE, DEGRADED_SCORE, DEGRADED_SCORE, DEGRADED_SCORE,
                DEGRADED_SCORE, List.of(), List.of(DEGRADED_SUGGESTION), true);
    }

    // ============ 报告落库 ============

    private InterviewReport buildReport(InterviewSession session,
                                        LocalTranscribeClient.Transcription transcription,
                                        String transcript, BigDecimal speakRate,
                                        int fillerCount, int longPauseCount, Scoring scoring) {
        InterviewReport report = new InterviewReport();
        report.setSessionId(session.getId());
        report.setUserId(session.getUserId());
        report.setTotalScore(clamp(scoring.totalScore()));
        report.setLogicScore(clamp(scoring.logic()));
        report.setCompletenessScore(clamp(scoring.completeness()));
        report.setExpressionScore(clamp(scoring.expression()));
        report.setProfessionalScore(clamp(scoring.professional()));
        report.setTranscript(transcript);
        report.setSentenceFeedback(scoring.sentenceFeedback());
        List<String> suggestions = scoring.suggestions() == null
                ? List.of() : scoring.suggestions();
        if (suggestions.size() > MAX_SUGGESTIONS) {
            suggestions = suggestions.subList(0, MAX_SUGGESTIONS);
        }
        if (suggestions.isEmpty()) {
            suggestions = List.of("整体表达尚可，建议围绕评分参考要点组织答案结构，减少口头禅。");
        }
        report.setSuggestions(new ArrayList<>(suggestions));
        report.setSpeakRate(speakRate);
        report.setFillerCount(fillerCount);
        report.setLongPauseCount(longPauseCount);
        report.setModelName(transcription.model() == null || transcription.model().isBlank()
                ? MODEL_NAME_FALLBACK : transcription.model());
        report.setCreateTime(LocalDateTime.now());
        return report;
    }

    /** 分数 clamp 到 0~100，两位小数。 */
    static BigDecimal clamp(BigDecimal value) {
        if (value == null) {
            return DEGRADED_SCORE;
        }
        BigDecimal clamped = value.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
        return clamped.setScale(2, RoundingMode.HALF_UP);
    }

    private static String normalizeLevel(String level) {
        if (level == null) {
            return "INFO";
        }
        String upper = level.trim().toUpperCase();
        return switch (upper) {
            case "WARN", "ERROR" -> upper;
            default -> "INFO";
        };
    }

    private static String string(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
