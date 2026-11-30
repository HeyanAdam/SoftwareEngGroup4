package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.service.SubjectRecognitionService;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("知识点识别")
class KnowledgePointResolverTest {

    private KnowledgePointMapper kpMapper;
    private KnowledgePointAliasMapper aliasMapper;
    private SubjectRecognitionService subjectRecognitionService;
    private KnowledgePointResolver resolver;

    @BeforeEach
    void setUp() {
        kpMapper = mock(KnowledgePointMapper.class);
        aliasMapper = mock(KnowledgePointAliasMapper.class);
        subjectRecognitionService = mock(SubjectRecognitionService.class);
        resolver = new KnowledgePointResolver(kpMapper, aliasMapper, subjectRecognitionService);
    }

    @Test
    @DisplayName("检索命中知识点 → confidence 0.90,并识别困惑类型")
    void resolvesReferencedKnowledgePoint() {
        KnowledgePoint kp = kp(5L, "全概率公式");
        when(kpMapper.selectById(5L)).thenReturn(kp);

        Optional<KnowledgePointClassification> result =
                resolver.resolve("全概率公式为什么要分类?", List.of(5L));

        assertTrue(result.isPresent());
        assertEquals(5L, result.get().knowledgePointId());
        assertEquals(0, new java.math.BigDecimal("0.90").compareTo(result.get().confidence()));
        assertEquals(ConfusionType.CONDITION_CONFUSED.name(), result.get().intent());
    }

    @Test
    @DisplayName("引用的知识点不存在或停用 → 退化到文本匹配")
    void skipsDisabledReferencedPoint() {
        KnowledgePoint disabled = kp(5L, "全概率公式");
        disabled.setStatus(0);
        when(kpMapper.selectById(5L)).thenReturn(disabled);
        when(kpMapper.selectEnabled()).thenReturn(List.of());
        when(aliasMapper.selectAllAliases()).thenReturn(List.of());

        assertTrue(resolver.resolve("普通问题", List.of(5L)).isEmpty());
    }

    @Test
    @DisplayName("问题文本命中知识点名称 → confidence 0.85")
    void resolvesByText() {
        KnowledgePoint kp = kp(7L, "拉格朗日中值定理");
        when(kpMapper.selectEnabled()).thenReturn(List.of(kp));
        when(aliasMapper.selectAllAliases()).thenReturn(List.of());

        Optional<KnowledgePointClassification> result =
                resolver.resolve("拉格朗日中值定理怎么用?", null);

        assertTrue(result.isPresent());
        assertEquals(7L, result.get().knowledgePointId());
        assertEquals(0, new java.math.BigDecimal("0.85").compareTo(result.get().confidence()));
    }

    @Test
    @DisplayName("别名词命中 → 归到对应知识点")
    void resolvesByAlias() {
        KnowledgePoint kp = kp(9L, "全概率公式");
        KnowledgePointAlias alias = new KnowledgePointAlias();
        alias.setId(1L);
        alias.setKnowledgePointId(9L);
        alias.setAlias("全概率");
        when(kpMapper.selectEnabled()).thenReturn(List.of(kp));
        when(aliasMapper.selectAllAliases()).thenReturn(List.of(alias));

        Optional<KnowledgePointClassification> result = resolver.resolve("全概率没看懂", null);

        assertTrue(result.isPresent());
        assertEquals(9L, result.get().knowledgePointId());
    }

    @Test
    @DisplayName("科目下只有一个知识点 → confidence 0.60")
    void resolvesSinglePointBySubject() {
        KnowledgePoint only = kp(11L, "极限");
        when(kpMapper.selectEnabled()).thenReturn(List.of(only));
        when(aliasMapper.selectAllAliases()).thenReturn(List.of());
        when(subjectRecognitionService.recognize(anyString())).thenReturn("数学一");

        Optional<KnowledgePointClassification> result = resolver.resolve("高数题", null);

        assertTrue(result.isPresent());
        assertEquals(11L, result.get().knowledgePointId());
        assertEquals(0, new java.math.BigDecimal("0.60").compareTo(result.get().confidence()));
    }

    @Test
    @DisplayName("科目下有多个知识点 → 不猜,返回空")
    void refusesAmbiguousSubject() {
        when(kpMapper.selectEnabled()).thenReturn(List.of(kp(11L, "极限"), kp(12L, "导数")));
        when(aliasMapper.selectAllAliases()).thenReturn(List.of());
        when(subjectRecognitionService.recognize(anyString())).thenReturn("数学一");

        assertTrue(resolver.resolve("高数题", null).isEmpty());
    }

    @Test
    @DisplayName("困惑类型关键词映射")
    void mapsConfusionKeywords() {
        assertEquals(ConfusionType.CONDITION_CONFUSED, KnowledgePointResolver.confusionOf("适用条件是什么"));
        assertEquals(ConfusionType.METHOD_UNKNOWN, KnowledgePointResolver.confusionOf("这一步怎么算"));
        assertEquals(ConfusionType.CALCULATION_ERROR, KnowledgePointResolver.confusionOf("结果不对"));
        assertEquals(ConfusionType.CONCEPT_MISSING, KnowledgePointResolver.confusionOf("没看懂"));
        assertEquals(ConfusionType.FOLLOW_UP, KnowledgePointResolver.confusionOf("再问一下"));
        assertEquals(ConfusionType.UNKNOWN, KnowledgePointResolver.confusionOf("全概率公式"));
    }

    private KnowledgePoint kp(Long id, String name) {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(id);
        kp.setName(name);
        kp.setSubject("数学一");
        kp.setStatus(1);
        return kp;
    }
}
