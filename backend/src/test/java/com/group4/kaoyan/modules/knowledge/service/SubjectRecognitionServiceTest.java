package com.group4.kaoyan.modules.knowledge.service;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 科目识别单测：知识点词命中、关键词兜底、识别不到返回 null、短词不误判、异常不炸、字典有缓存。
 */
@DisplayName("科目识别")
class SubjectRecognitionServiceTest {

    private KnowledgePointMapper knowledgePointMapper;
    private KnowledgePointAliasMapper aliasMapper;
    private SubjectRecognitionService service;

    @BeforeEach
    void setUp() {
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        aliasMapper = mock(KnowledgePointAliasMapper.class);
        service = new SubjectRecognitionService(knowledgePointMapper, aliasMapper);
    }

    private void giveDictionary() {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(7L);
        kp.setSubject("数学一");
        kp.setName("拉格朗日中值定理");
        when(knowledgePointMapper.selectEnabled()).thenReturn(List.of(kp));

        List<KnowledgePointAlias> aliases = new ArrayList<>();
        aliases.add(alias(7L, "中值定理"));
        aliases.add(alias(7L, "LMT"));
        when(aliasMapper.selectAllAliases()).thenReturn(aliases);
    }

    private KnowledgePointAlias alias(Long kpId, String text) {
        KnowledgePointAlias a = new KnowledgePointAlias();
        a.setKnowledgePointId(kpId);
        a.setAlias(text);
        return a;
    }

    @Test
    @DisplayName("问题里出现知识点别名时识别出科目")
    void recognizesByAlias() {
        giveDictionary();
        assertEquals("数学一", service.recognize("中值定理这道题怎么用"));
    }

    @Test
    @DisplayName("问题里出现知识点名称时识别出科目")
    void recognizesByName() {
        giveDictionary();
        assertEquals("数学一", service.recognize("拉格朗日中值定理的几何意义是什么"));
    }

    @Test
    @DisplayName("字典没命中时按关键词兜底")
    void recognizesByKeyword() {
        when(knowledgePointMapper.selectEnabled()).thenReturn(List.of());
        when(aliasMapper.selectAllAliases()).thenReturn(List.of());
        assertEquals("数学一", service.recognize("矩阵的特征值怎么求"));
    }

    @Test
    @DisplayName("通词问题不误判：考研总分多少识别不到科目")
    void commonQuestionIsNotGuessed() {
        giveDictionary();
        assertNull(service.recognize("考研总分多少"));
    }

    @Test
    @DisplayName("单字别名不参与匹配，避免误命中")
    void shortAliasIgnored() {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(7L);
        kp.setSubject("数学一");
        kp.setName("定理");
        when(knowledgePointMapper.selectEnabled()).thenReturn(List.of(kp));
        when(aliasMapper.selectAllAliases()).thenReturn(List.of(alias(7L, "值")));

        assertNull(service.recognize("这个值是多少"));
    }

    @Test
    @DisplayName("字典加载异常时返回 null，不影响答疑")
    void dictionaryFailureIsSafe() {
        when(knowledgePointMapper.selectEnabled()).thenThrow(new RuntimeException("db down"));
        when(aliasMapper.selectAllAliases()).thenThrow(new RuntimeException("db down"));
        // 这句不含任何数学关键词，字典挂了就只能识别不到，而不是乱猜
        assertNull(service.recognize("这个知识点怎么理解"));
    }

    @Test
    @DisplayName("空问题直接返回 null")
    void blankQuestionReturnsNull() {
        giveDictionary();
        assertNull(service.recognize(null));
        assertNull(service.recognize("   "));
    }

    @Test
    @DisplayName("字典有缓存，重复提问不重复查库")
    void dictionaryIsCached() {
        giveDictionary();
        service.recognize("中值定理");
        service.recognize("拉格朗日中值定理");
        verify(knowledgePointMapper, times(1)).selectEnabled();
        verify(aliasMapper, times(1)).selectAllAliases();
    }
}
