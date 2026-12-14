package com.group4.kaoyan.modules.questionbank.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 相似度算法验收：归一化、Dice、包含关系、短题干拦截。
 */
class QuestionBankMatcherTest {

    @Test
    @DisplayName("归一化：全角转半角、去标点空白、统一小写")
    void normalizeShouldDropPunctuationAndWidth() {
        assertEquals("abc123", QuestionBankMatcher.normalize("ＡＢＣ １２３"));
        assertEquals("求页面置换次数", QuestionBankMatcher.normalize("求 页面置换次数？ "));
        assertEquals("", QuestionBankMatcher.normalize("   "));
        assertEquals("", QuestionBankMatcher.normalize(null));
    }

    @Test
    @DisplayName("完全一致得 1.0，且判定为精确命中")
    void identicalShouldScoreOne() {
        String text = QuestionBankMatcher.normalize("某系统采用 LRU 页面置换算法");
        Set<String> grams = QuestionBankMatcher.shingles(text);
        assertEquals(1.0, QuestionBankMatcher.score(text, grams, text, grams), 1e-9);
    }

    @Test
    @DisplayName("只拍到半句（包含关系）也能命中，但低于精确命中")
    void containmentShouldHitWithLowerScore() {
        String query = QuestionBankMatcher.normalize("页框数为 4 时缺页几次");
        String candidate = QuestionBankMatcher.normalize(
                "某系统采用 LRU 页面置换算法，页框数为 4 时缺页几次，请计算");
        double score = QuestionBankMatcher.score(query, QuestionBankMatcher.shingles(query),
                candidate, QuestionBankMatcher.shingles(candidate));
        assertTrue(score >= 0.92, "包含关系应命中，实际=" + score);
        assertTrue(score < 1.0);
    }

    @Test
    @DisplayName("完全无关的题给低分，低于默认阈值 0.86")
    void unrelatedShouldScoreLow() {
        String query = QuestionBankMatcher.normalize("进程调度算法中时间片轮转的特点是什么");
        String candidate = QuestionBankMatcher.normalize("TCP 三次握手中第二次握手携带哪些标志位");
        double score = QuestionBankMatcher.score(query, QuestionBankMatcher.shingles(query),
                candidate, QuestionBankMatcher.shingles(candidate));
        assertTrue(score < 0.86, "无关题不应命中，实际=" + score);
    }

    @Test
    @DisplayName("短题干不参与匹配，避免「求ASL」这类问法误命中整道大题")
    void shortQueryShouldNotBeMatchable() {
        assertFalse(QuestionBankMatcher.isMatchable(QuestionBankMatcher.normalize("求ASL")));
        assertTrue(QuestionBankMatcher.isMatchable(
                QuestionBankMatcher.normalize("对长度为 n 的顺序表进行顺序查找")));
    }

    @Test
    @DisplayName("Dice 对长度差异比 Jaccard 宽容：半包含仍有中等得分")
    void diceShouldBeTolerant() {
        Set<String> left = QuestionBankMatcher.shingles(QuestionBankMatcher.normalize("页面置换算法"));
        Set<String> right = QuestionBankMatcher.shingles(QuestionBankMatcher.normalize("页面置换算法LRU和FIFO"));
        double score = QuestionBankMatcher.dice(left, right);
        assertTrue(score > 0.4 && score < 1.0, "实际=" + score);
    }
}
