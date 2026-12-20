package com.group4.kaoyan.modules.chat.stream;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 图片题消息内容：题干必须原样保留，提问单独成段（前端按同一口径拼本地气泡）。 */
class ChatQuestionContentTest {

    @Test
    void askedQuestionAppendedAfterQuestion() {
        assertEquals("题干\n\n我的问题：为什么？",
                ChatQuestionContent.compose("题干", " 为什么？ "));
    }

    @Test
    void blankAskedQuestionKeepsQuestionUntouched() {
        assertEquals("题干", ChatQuestionContent.compose("题干", null));
        assertEquals("题干", ChatQuestionContent.compose("题干", "   "));
    }
}
