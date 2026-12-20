package com.group4.kaoyan.modules.imagequestion.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 引导式解题 Prompt：占位符必须全部替换，且不能退化成“先给答案”。 */
class QuestionTutorPromptTest {

    private static QuestionTutorPromptLoader loader() throws Exception {
        QuestionTutorPromptLoader loader = new QuestionTutorPromptLoader();
        loader.afterPropertiesSet();
        return loader;
    }

    @Test
    void shouldReplaceAllPlaceholders() throws Exception {
        String prompt = loader().render("资料片段", "历史对话", "求单调区间", "温柔模式",
                "已知 f(x)=x^2", 0.93, "为什么先求导？");
        assertFalse(prompt.contains("{context}"));
        assertFalse(prompt.contains("{history}"));
        assertFalse(prompt.contains("{question}"));
        assertFalse(prompt.contains("{persona}"));
        assertFalse(prompt.contains("{recognized}"));
        assertFalse(prompt.contains("{confidence}"));
        assertFalse(prompt.contains("{asked}"));
        assertTrue(prompt.contains("0.93"));
        assertTrue(prompt.contains("求单调区间"));
        assertTrue(prompt.contains("为什么先求导？"));
    }

    @Test
    void shouldKeepGuidedRules() throws Exception {
        String prompt = loader().render("", "", "题目", "", "", 0.5, null);
        assertTrue(prompt.contains("先给思路"));
        assertTrue(prompt.contains("不公布最终答案"));
        assertTrue(prompt.contains("请核对我的答案"));
        assertTrue(prompt.contains("KaTeX"));
        // 低置信度必须要求先确认题目
        assertTrue(prompt.contains("确认题干"));
    }

    @Test
    void blankQuestionShouldFallBackToRecognizedText() throws Exception {
        String prompt = loader().render("", "", "  ", "", "识别出的题干", 0.8, null);
        assertTrue(prompt.contains("识别出的题干"));
    }

    @Test
    void blankAskedQuestionShouldNotLeaveHole() throws Exception {
        String prompt = loader().render("", "", "题目", "", "识别题干", 0.8, "   ");
        assertFalse(prompt.contains("{asked}"));
        assertTrue(prompt.contains("（无）"));
    }
}