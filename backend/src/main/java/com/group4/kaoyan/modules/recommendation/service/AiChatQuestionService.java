package com.group4.kaoyan.modules.recommendation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.platform.ai.llm.LlmClient;
import com.group4.kaoyan.platform.ai.llm.LlmClient.Msg;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 基于本次答疑问题实时生成 3 道单选题，并落库为可练习的题目。
 *
 * <p>与固定题库不同，这里把学生原问题交给大模型，生成概念辨析、条件判断、基础应用三类题，
 * 每题都有 4 个选项、正确答案和解析；题目写入 question/question_knowledge_point，
 * 练习弹窗仍走现有取题、创建 attempt、提交作答链路。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatQuestionService {

    private static final List<String> ANSWERS = List.of("A", "B", "C", "D");
    private static final List<String> DIFFICULTIES = List.of("EASY", "MEDIUM", "HARD");

    private final LlmClient llmClient;
    private final KnowledgePointMapper knowledgePointMapper;
    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    public record GeneratedQuestion(Question question, String focus) {
    }

    public record GeneratedSet(KnowledgePoint knowledgePoint, List<GeneratedQuestion> questions) {
    }

    /**
     * 生成并持久化题目。失败或解析不出合法题目时返回 null，由调用方退回题库/知识复习。
     */
    public GeneratedSet generateAndPersist(Long messageId, String studentQuestion,
                                           KnowledgePoint existingKp, String subject, int count) {
        if (studentQuestion == null || studentQuestion.isBlank()) {
            return null;
        }
        int wanted = Math.min(Math.max(count, 1), 3);
        List<String> angles = new ArrayList<>(List.of(
                "概念辨析", "条件判断", "基础应用", "易错陷阱", "对比辨析", "场景推理"));
        java.util.Collections.shuffle(angles, java.util.concurrent.ThreadLocalRandom.current());

        // 本地模型是单并发：并行请求会排队并触发 60 秒读超时，改为逐题串行生成。
        // 单题约 15~25 秒，三题总耗时反而更稳定，不会出现“等三分钟还没有结果”。
        List<Draft> drafts = new ArrayList<>();
        for (int i = 0; i < wanted; i++) {
            Draft draft = generateOne(messageId, studentQuestion, angles.get(i), i + 1);
            if (draft != null && drafts.stream().noneMatch(d -> d.stem().equals(draft.stem()))) {
                drafts.add(draft);
            }
        }
        // 个别题不合格时串行补齐，角度换新的。
        for (int attempt = 0; drafts.size() < wanted && attempt < 4; attempt++) {
            Draft draft = generateOne(messageId, studentQuestion,
                    angles.get((wanted + attempt) % angles.size()), drafts.size() + 1);
            if (draft != null && drafts.stream().noneMatch(d -> d.stem().equals(draft.stem()))) {
                drafts.add(draft);
            }
        }
        if (drafts.size() < wanted) {
            log.warn("AI 动态出题不足 messageId={} got={} wanted={}", messageId, drafts.size(), wanted);
            return null;
        }
        drafts = new ArrayList<>(drafts.subList(0, wanted));

        String topic = drafts.get(0).knowledgePoint();
        KnowledgePoint kp = existingKp;
        if (kp == null) {
            String safeSubject = subject == null || subject.isBlank() ? "综合" : subject;
            kp = knowledgePointMapper.selectByNameAndSubject(safeSubject, topic);
            if (kp == null) {
                kp = createKnowledgePoint(safeSubject, topic);
            }
        }

        List<GeneratedQuestion> generated = new ArrayList<>();
        java.util.Set<String> usedFocus = new java.util.HashSet<>();
        String batch = Long.toString(System.currentTimeMillis(), 36)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        for (int i = 0; i < drafts.size(); i++) {
            Draft draft = drafts.get(i);
            // 三题并行时模型可能给同一“考点”标题；用各自角度补足，保证卡片标题不重复。
            String focus = draft.focus();
            if (!usedFocus.add(focus)) {
                focus = (focus + "·" + draft.angle());
                if (!usedFocus.add(focus)) {
                    focus = focus + (i + 1);
                    usedFocus.add(focus);
                }
            }
            Question q = new Question();
            q.setQuestionCode("Q_AI_" + messageId + "_" + batch + "_" + (i + 1));
            q.setSubject(kp.getSubject());
            q.setType("SINGLE_CHOICE");
            q.setDifficulty(draft.difficulty());
            q.setStem(draft.stem());
            q.setOptionsJson(writeOptions(draft.options()));
            q.setAnswer(draft.answer());
            q.setExplanation(draft.explanation());
            q.setSourceName("AI 实时出题（基于本次提问）");
            q.setReviewStatus("APPROVED");
            q.setPublishStatus("PUBLISHED");
            q.setVersion(0);
            LocalDateTime now = LocalDateTime.now(studyClock);
            q.setCreateTime(now);
            q.setUpdateTime(now);
            questionMapper.insert(q);

            QuestionKnowledgePoint link = new QuestionKnowledgePoint();
            link.setQuestionId(q.getId());
            link.setKnowledgePointId(kp.getId());
            link.setRelationType("PRIMARY");
            link.setWeight(BigDecimal.ONE);
            questionKpMapper.insert(link);
            generated.add(new GeneratedQuestion(q, focus));
        }
        return new GeneratedSet(kp, List.copyOf(generated));
    }

    private Draft generateOne(Long messageId, String question, String angle, int index) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                String prompt = buildPrompt(question, angle, index, attempt > 0);
                String raw = llmClient.chatJson(List.of(
                        Msg.system("你是严谨的考研专业课助教。先独立推导正确答案，再检查四个选项只有一项成立，最后只输出 JSON。"),
                        Msg.user(prompt)), "single_choice_question", questionSchema(), 0.2);
                List<Draft> parsed = parseDrafts(raw, angle);
                if (!parsed.isEmpty()) {
                    return parsed.get(0);
                }
            } catch (Exception e) {
                log.warn("AI 动态出题失败 messageId={} index={} attempt={} err={}",
                        messageId, index, attempt, e.getMessage());
            }
        }
        return null;
    }

    private KnowledgePoint createKnowledgePoint(String subject, String name) {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setCode("KP_AI_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        kp.setSubject(subject);
        kp.setName(name);
        kp.setDescription("AI 根据当前答疑问题动态生成的知识点");
        kp.setDifficulty("EASY");
        kp.setSort(0);
        kp.setStatus(1);
        kp.setVersion(0);
        LocalDateTime now = LocalDateTime.now(studyClock);
        kp.setCreateTime(now);
        kp.setUpdateTime(now);
        knowledgePointMapper.insert(kp);
        return kp;
    }

    private String buildPrompt(String question, String angle, int index, boolean retry) {
        return "学生刚问：" + question + "\n"
                + "请围绕这个问题，只出 1 道单选题，考查「" + angle + "」。"
                + "必须换新情境，不能照抄教材原题；题干 60 字内，每个选项 40 字内，解析 80 字内。\n"
                + "出题要求：只出概念辨析或条件判断题，考查教材中确定的知识结论；"
                + "不要出“设计索引、选择方案、哪种做法最快/最好/最合适”这类缺少唯一标准答案的应用题。"
                + "题干必须自包含，把判断所需的定义、条件或场景写清楚，不能依赖题干之外的前提。\n"
                + "出题步骤：先在内部推导出唯一正确答案，再写 4 个互不相同的选项；"
                + "三个干扰项必须明显错误，不能把正确答案的关键做法写进干扰项；"
                + "answer 必须是唯一正确选项的字母；解析第一句固定写“正确答案是X：”，"
                + "随后说明该选项为什么成立、其他选项错在哪，解析内容不得与答案矛盾。\n"
                + "返回 JSON 对象格式：{\"questions\":[{\"stem\":\"完整题干\","
                + "\"options\":{\"A\":\"选项A\",\"B\":\"选项B\",\"C\":\"选项C\",\"D\":\"选项D\"},"
                + "\"answer\":\"A\",\"explanation\":\"为什么选它、其他项错在哪\","
                + "\"difficulty\":\"EASY|MEDIUM|HARD\",\"knowledgePoint\":\"知识点名\",\"focus\":\"4到6字考点\"}]}。"
                + "题干不能包含 A/B/C/D 选项文字；这是本批第 " + index + " 题，不能和其他题重复。"
                + (retry ? "上一题不合格，请换一个情境重出。" : "");
    }

    private Map<String, Object> questionSchema() {
        Map<String, Object> optionProps = new LinkedHashMap<>();
        for (String key : ANSWERS) {
            optionProps.put(key, Map.of("type", "string", "maxLength", 60));
        }
        Map<String, Object> optionSchema = new LinkedHashMap<>();
        optionSchema.put("type", "object");
        optionSchema.put("properties", optionProps);
        optionSchema.put("required", ANSWERS);
        optionSchema.put("additionalProperties", false);

        Map<String, Object> itemProps = new LinkedHashMap<>();
        itemProps.put("stem", Map.of("type", "string", "maxLength", 140));
        itemProps.put("options", optionSchema);
        itemProps.put("answer", Map.of("type", "string", "enum", ANSWERS));
        itemProps.put("explanation", Map.of("type", "string", "maxLength", 180));
        itemProps.put("difficulty", Map.of("type", "string", "enum", DIFFICULTIES));
        itemProps.put("knowledgePoint", Map.of("type", "string", "maxLength", 40));
        itemProps.put("focus", Map.of("type", "string", "maxLength", 12));
        Map<String, Object> itemSchema = new LinkedHashMap<>();
        itemSchema.put("type", "object");
        itemSchema.put("properties", itemProps);
        itemSchema.put("required", List.copyOf(itemProps.keySet()));
        itemSchema.put("additionalProperties", false);

        Map<String, Object> questions = new LinkedHashMap<>();
        questions.put("type", "array");
        questions.put("minItems", 1);
        questions.put("maxItems", 1);
        questions.put("items", itemSchema);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "object");
        root.put("properties", Map.of("questions", questions));
        root.put("required", List.of("questions"));
        root.put("additionalProperties", false);
        return root;
    }

    private List<Draft> parseDrafts(String raw, String angle) {
        List<Draft> result = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        String text = raw.trim();
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        try {
            JsonNode root;
            if (start >= 0 && end > start) {
                root = objectMapper.readTree(text.substring(start, end + 1));
            } else {
                int objStart = text.indexOf('{');
                int objEnd = text.lastIndexOf('}');
                if (objStart < 0 || objEnd <= objStart) {
                    return result;
                }
                root = objectMapper.readTree(text.substring(objStart, objEnd + 1));
            }
            JsonNode array = root.isArray() ? root : root.path("questions");
            if (!array.isArray()) {
                return result;
            }
            for (JsonNode node : array) {
                Draft draft = toDraft(node, angle);
                if (draft != null) {
                    result.add(draft);
                }
            }
        } catch (Exception e) {
            log.warn("AI 出题 JSON 解析失败：{}", e.getMessage());
        }
        return result;
    }

    private Draft toDraft(JsonNode node, String angle) {
        String stem = text(node, "stem");
        String explanation = text(node, "explanation");
        String answer = text(node, "answer").toUpperCase();
        String difficulty = text(node, "difficulty").toUpperCase();
        String topic = text(node, "knowledgePoint");
        String focus = text(node, "focus");
        JsonNode optionsNode = node.get("options");
        if (stem.isBlank() || stem.length() < 10 || isPlaceholder(stem)
                || isAmbiguousStem(stem)
                || explanation.isBlank() || explanation.length() < 8 || isPlaceholder(explanation)
                || !ANSWERS.contains(answer) || !optionsNode.isObject()) {
            return null;
        }
        Map<String, String> options = new LinkedHashMap<>();
        for (String key : ANSWERS) {
            String value = optionsNode.path(key).asText("").trim();
            if (value.isBlank() || value.length() < 1 || isPlaceholder(value)
                    || ("选项" + key).equals(value)) {
                return null;
            }
            options.put(key, value);
        }
        if (new java.util.HashSet<>(options.values()).size() != options.size()) {
            return null;
        }
        if (!DIFFICULTIES.contains(difficulty)) {
            difficulty = "EASY";
        }
        if (topic.isBlank()) {
            topic = "本次提问";
        }
        if (topic.length() > 60) {
            topic = topic.substring(0, 60);
        }
        if (focus.isBlank()) {
            focus = "知识点练习";
        }
        if (focus.length() > 12) {
            focus = focus.substring(0, 12);
        }
        return new Draft(stem.trim(), options, answer, explanation.trim(), difficulty, topic.trim(),
                focus.trim(), angle);
    }

    private String text(JsonNode node, String field) {
        return node == null ? "" : node.path(field).asText("").trim();
    }

    private boolean isPlaceholder(String value) {
        String normalized = value.replace(" ", "").replace("　", "");
        return normalized.contains("题干")
                || normalized.equals("解析")
                || normalized.equals("示例")
                || normalized.startsWith("选项")
                || normalized.contains("请填写")
                || normalized.contains("...");
    }

    private boolean isAmbiguousStem(String stem) {
        return stem.contains("最合适") || stem.contains("最快") || stem.contains("最好")
                || stem.contains("最优") || stem.contains("更合适") || stem.contains("更优")
                || stem.contains("哪种索引") || stem.contains("如何设计") || stem.contains("应选择");
    }

    private String writeOptions(Map<String, String> options) {
        try {
            return objectMapper.writeValueAsString(options);
        } catch (Exception e) {
            throw new IllegalStateException("选项序列化失败", e);
        }
    }

    private record Draft(String stem, Map<String, String> options, String answer,
                         String explanation, String difficulty, String knowledgePoint,
                         String focus, String angle) {
    }
}
