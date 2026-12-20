package com.group4.kaoyan.modules.chat.stream;

/**
 * 图片题消息内容的拼装口径：确认后的题干在前，学生自己的提问单独成段。
 *
 * <p>题干必须留在消息内容里——后续追问不带 {@code imageTaskId}，只能靠会话历史恢复题目；
 * 提问单独成段，模型与学生都能看出哪部分是题目、哪部分是要回答的问题。</p>
 */
public final class ChatQuestionContent {

    private static final String ASKED_PREFIX = "\n\n我的问题：";

    /** 图片题会话标题的兜底文案：识别题干不外泄给学生 */
    private static final String IMAGE_TITLE = "图片搜题";

    private ChatQuestionContent() {
    }

    public static String compose(String question, String asked) {
        if (asked == null || asked.isBlank()) {
            return question;
        }
        return question + ASKED_PREFIX + asked.trim();
    }

    /**
     * 图片题新建会话的标题：识别题干不出现在会话列表里，
     * 学生有自己的提问就用提问，否则用固定文案。
     */
    public static String conversationTitle(String asked) {
        if (asked == null || asked.isBlank()) {
            return IMAGE_TITLE;
        }
        return asked.trim();
    }
}
