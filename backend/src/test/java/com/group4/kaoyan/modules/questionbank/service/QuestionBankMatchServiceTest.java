package com.group4.kaoyan.modules.questionbank.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.questionbank.dto.QuestionBankMatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 题库匹配服务验收：命中、未命中、关闭开关、短题干、知识点带出。
 *
 * <p>Mapper 全部 mock，不启动 Spring、不连库。</p>
 */
class QuestionBankMatchServiceTest {

    private static final String STEM = "某系统采用 LRU 页面置换算法，访问串为 0,1,2,7,0,5，页框数为 4，缺页置换次数为多少";

    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private AiProperties props;
    private QuestionBankMatchService service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        props = new AiProperties();
        // 每次查库，避免测试之间共享快照
        props.getQuestionBank().setCacheSeconds(0);
        service = new QuestionBankMatchService(questionMapper, questionKpMapper,
                knowledgePointMapper, props, new ObjectMapper());

        when(questionMapper.selectList(any())).thenReturn(List.of(
                question(9L, "Q_408_OS_032", STEM, "B", "LRU 淘汰最久未使用的页，共置换 5 次。"),
                question(10L, "Q_408_CN_033", "某信道带宽 8kHz，信噪比 30dB，采用 16 种码元传输，求最大数据率",
                        "A", "按香农公式计算。")));
        QuestionKnowledgePoint relation = new QuestionKnowledgePoint();
        relation.setQuestionId(9L);
        relation.setKnowledgePointId(31L);
        relation.setRelationType("PRIMARY");
        when(questionKpMapper.selectList(any())).thenReturn(List.of(relation));
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(31L);
        kp.setCode("KP_408_OS_005");
        kp.setName("虚拟内存与页面置换");
        when(knowledgePointMapper.selectBatchIds(any())).thenReturn(List.of(kp));
    }

    @Test
    @DisplayName("OCR 结果与题库题干一致：命中并带出答案、解析、知识点")
    void shouldMatchExactStem() {
        Optional<QuestionBankMatch> match = service.match(STEM);

        assertTrue(match.isPresent());
        QuestionBankMatch hit = match.get();
        assertEquals("Q_408_OS_032", hit.questionCode());
        assertEquals("B", hit.answer());
        assertTrue(hit.explanation().contains("LRU"));
        assertEquals(1.0, hit.score(), 1e-9);
        assertTrue(hit.exact());
        assertEquals(List.of(31L), hit.knowledgePointIds());
        assertEquals(List.of("KP_408_OS_005"), hit.knowledgePointCodes());
    }

    @Test
    @DisplayName("OCR 噪声（多余空格、标点、全角）：仍能命中同一道题")
    void shouldMatchWithOcrNoise() {
        String noisy = "某系统采用ＬＲＵ页面置换算法 ， 访问串为 0,1,2,7,0,5 ，页框数为４，缺页置换次数为多少？";

        Optional<QuestionBankMatch> match = service.match(noisy);

        assertTrue(match.isPresent());
        assertEquals("Q_408_OS_032", match.get().questionCode());
    }

    @Test
    @DisplayName("题库里没有这道题：返回空，交给大模型")
    void shouldReturnEmptyWhenNoCandidate() {
        Optional<QuestionBankMatch> match = service.match("请解释什么是进程与线程的区别，并说明线程共享哪些资源");

        assertFalse(match.isPresent());
    }

    @Test
    @DisplayName("题干太短：不查库，直接返回空")
    void shouldSkipShortQuestion() {
        Optional<QuestionBankMatch> match = service.match("求ASL");

        assertFalse(match.isPresent());
        verify(questionMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("开关关闭：即使有同款题也返回空")
    void shouldRespectDisabledSwitch() {
        props.getQuestionBank().setEnabled(false);

        assertFalse(service.match(STEM).isPresent());
        verify(questionMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("topK>1：按相似度倒序返回多条")
    void shouldReturnTopKOrdered() {
        List<QuestionBankMatch> hits = service.search(STEM, 2);

        assertFalse(hits.isEmpty());
        assertEquals("Q_408_OS_032", hits.get(0).questionCode());
        for (int i = 1; i < hits.size(); i++) {
            assertTrue(hits.get(i - 1).score() >= hits.get(i).score());
        }
    }

    private static Question question(Long id, String code, String stem, String answer, String explanation) {
        Question q = new Question();
        q.setId(id);
        q.setQuestionCode(code);
        q.setSubject("CS408");
        q.setType("SINGLE_CHOICE");
        q.setDifficulty("MEDIUM");
        q.setStem(stem);
        q.setOptionsJson("{\"A\":\"3 次\",\"B\":\"5 次\",\"C\":\"6 次\",\"D\":\"8 次\"}");
        q.setAnswer(answer);
        q.setExplanation(explanation);
        q.setSourceName("2019 年 408 统考真题·第 32 题");
        q.setReviewStatus("APPROVED");
        q.setPublishStatus("PUBLISHED");
        return q;
    }
}
