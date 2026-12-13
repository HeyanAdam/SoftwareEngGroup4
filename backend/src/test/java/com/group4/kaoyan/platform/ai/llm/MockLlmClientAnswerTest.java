package com.group4.kaoyan.platform.ai.llm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mock LLM 的回答必须落在 408 内，且不再出现数学例题。 */
class MockLlmClientAnswerTest {

    private static String answerFor(String question) {
        return MockLlmClient.answerFor(question);
    }

    @Test
    void stackQuestionShouldUseDataStructureTemplate() {
        String a = answerFor("已知一个初始为空的栈，依次执行 push(1), push(2), pop()，写出出栈序列");
        assertTrue(a.contains("数据结构"));
        assertFalse(a.contains("f(x)"));
        assertFalse(a.contains("求导"));
    }

    @Test
    void cacheQuestionShouldUseComputerOrgTemplate() {
        String a = answerFor("Cache 采用直接映射，块大小 16B，求地址中的标记位和块号");
        assertTrue(a.contains("计算机组成原理"));
        assertFalse(a.contains("f(x)"));
    }

    @Test
    void pageReplacementShouldUseOperatingSystemTemplate() {
        String a = answerFor("物理页框数为 3，用 LRU 计算缺页次数");
        assertTrue(a.contains("操作系统"));
        assertFalse(a.contains("f(x)"));
    }

    @Test
    void subnetQuestionShouldUseNetworkTemplate() {
        String a = answerFor("给定子网掩码 255.255.255.224，求子网数与可用主机数");
        assertTrue(a.contains("计算机网络"));
        assertFalse(a.contains("f(x)"));
    }

    @Test
    void unknownQuestionShouldFallbackTo408WithoutMath() {
        String a = answerFor("随便问一句");
        assertTrue(a.contains("408"));
        assertFalse(a.contains("f(x)"));
        assertFalse(a.contains("单调区间"));
    }

    @Test
    void splitShouldKeepEveryLine() {
        List<String> chunks = MockLlmClient.split("a\nb\nc");
        assertTrue(chunks.size() == 3);
        assertTrue(chunks.get(0).equals("a\n"));
        assertTrue(chunks.get(2).equals("c"));
    }
}