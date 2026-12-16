package com.group4.kaoyan.modules.today.dto;

/**
 * 后端统一生成的跳转描述（契约 §5.2，前端只用 {@code resolveDeepLink()} 消费）。
 *
 * <p>路径里的 ID 必须与 {@code id} 完全一致，前端会逐条校验；
 * 只允许契约冻结的六种类型，本模块用到的三种在这里给出静态工厂，
 * 避免在 Controller / Service 里手拼字符串。</p>
 *
 * @param type  固定枚举：KNOWLEDGE_POINT / QUESTION / TASK
 * @param id    对应业务主键
 * @param path  站内路径
 * @param label 按钮文案
 */
public record DeepLinkVO(String type, Long id, String path, String label) {

    public static final String TYPE_KNOWLEDGE_POINT = "KNOWLEDGE_POINT";
    public static final String TYPE_QUESTION = "QUESTION";
    public static final String TYPE_TASK = "TASK";

    /** 知识点答疑：{@code /learn/qa?kp={id}}。 */
    public static DeepLinkVO knowledgePoint(Long knowledgePointId) {
        if (knowledgePointId == null || knowledgePointId <= 0) {
            return null;
        }
        return new DeepLinkVO(TYPE_KNOWLEDGE_POINT, knowledgePointId,
                "/learn/qa?kp=" + knowledgePointId, "去搞懂该知识点");
    }

    /** 题目练习：{@code /practice/question/{id}}。 */
    public static DeepLinkVO question(Long questionId) {
        if (questionId == null || questionId <= 0) {
            return null;
        }
        return new DeepLinkVO(TYPE_QUESTION, questionId,
                "/practice/question/" + questionId, "去做这道题");
    }

    /** 今日任务：{@code /today?task={id}}。 */
    public static DeepLinkVO task(Long taskId) {
        if (taskId == null || taskId <= 0) {
            return null;
        }
        return new DeepLinkVO(TYPE_TASK, taskId,
                "/today?task=" + taskId, "去完成任务");
    }

    /**
     * 任务跳转优先级（手册 §8.5）：题目 → 知识点 → 任务本身。
     * 不根据任务标题或知识点名称猜路径。
     */
    public static DeepLinkVO forTask(Long taskId, Long questionId, Long knowledgePointId) {
        DeepLinkVO byQuestion = question(questionId);
        if (byQuestion != null) {
            return byQuestion;
        }
        DeepLinkVO byPoint = knowledgePoint(knowledgePointId);
        if (byPoint != null) {
            return byPoint;
        }
        return task(taskId);
    }
}