package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.modules.today.dto.PageResult;
import com.group4.kaoyan.modules.today.dto.WeakKnowledgePointVO;
import com.group4.kaoyan.modules.today.entity.KnowledgeStateRow;
import com.group4.kaoyan.modules.today.mapper.KnowledgeStateQueryMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("知识点掌握度查询")
class KnowledgeStateQueryServiceTest {

    private static final Long USER_ID = 10001L;

    private KnowledgeStateQueryMapper mapper;
    private KnowledgeStateQueryService service;

    @BeforeEach
    void setUp() {
        mapper = mock(KnowledgeStateQueryMapper.class);
        service = new KnowledgeStateQueryService(mapper);
    }

    @Test
    @DisplayName("只返回当前用户：userId 始终来自入参，不读其它条件")
    void queriesOnlyCurrentUser() {
        when(mapper.count(USER_ID, null, false)).thenReturn(1L);
        when(mapper.selectPage(USER_ID, null, false, 0, 20)).thenReturn(List.of(row()));

        service.page(USER_ID, null, null, null, null);

        verify(mapper).count(USER_ID, null, false);
        verify(mapper).selectPage(USER_ID, null, false, 0, 20);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    @DisplayName("weakOnly=true 与 subject 原样传给 Mapper，不拼 SQL")
    void passesWeakOnlyAndSubject() {
        when(mapper.count(USER_ID, "数学一", true)).thenReturn(0L);

        PageResult<WeakKnowledgePointVO> result =
                service.page(USER_ID, " 数学一 ", true, 2, 50);

        assertTrue(result.items().isEmpty());
        assertEquals(0L, result.total());
        verify(mapper).count(USER_ID, "数学一", true);
        verify(mapper, never()).selectPage(anyLong(), any(), anyBoolean(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("分页归一化：page<1 → 1，size 上限 100，默认 20")
    void normalizesPagination() {
        when(mapper.count(anyLong(), any(), anyBoolean())).thenReturn(3L);
        when(mapper.selectPage(anyLong(), any(), anyBoolean(), anyInt(), anyInt()))
                .thenReturn(List.of(row()));

        service.page(USER_ID, null, false, 0, 500);
        verify(mapper).selectPage(USER_ID, null, false, 0, 100);

        service.page(USER_ID, null, false, null, null);
        verify(mapper).selectPage(USER_ID, null, false, 0, 20);

        service.page(USER_ID, null, false, 3, 10);
        verify(mapper).selectPage(USER_ID, null, false, 20, 10);
    }

    @Test
    @DisplayName("掌握度两位小数、薄弱标签与 deepLink 路径正确")
    void mapsRowToVO() {
        when(mapper.count(USER_ID, null, true)).thenReturn(1L);
        when(mapper.selectPage(USER_ID, null, true, 0, 3)).thenReturn(List.of(row()));

        WeakKnowledgePointVO vo = service.weakest(USER_ID, 3).get(0);

        assertEquals(5L, vo.knowledgePointId());
        assertEquals("级数的敛散性", vo.name());
        assertEquals("数学一", vo.subject());
        assertEquals(new BigDecimal("0.32"), vo.masteryScore());
        assertEquals("针对练习", vo.weaknessLabel());
        assertEquals(5, vo.wrongCount7d());
        assertEquals(7, vo.questionCount7d());
        assertTrue(vo.lastEventAt().toString().endsWith("+08:00"));
        assertEquals("KNOWLEDGE_POINT", vo.deepLink().type());
        assertEquals("/learn/qa?kp=5", vo.deepLink().path());
        assertEquals(5L, vo.deepLink().id());
    }

    @Test
    @DisplayName("证据不足不贴薄弱标签，掌握度低于 0.30 为继续巩固")
    void labelRules() {
        assertNull(KnowledgeStateQueryService.label(new BigDecimal("0.10"), 1));
        assertNull(KnowledgeStateQueryService.label(null, 5));
        assertEquals("继续巩固", KnowledgeStateQueryService.label(new BigDecimal("0.29"), 2));
        assertEquals("专项突破", KnowledgeStateQueryService.label(new BigDecimal("0.90"), 4));
    }

    private KnowledgeStateRow row() {
        KnowledgeStateRow row = new KnowledgeStateRow();
        row.setKnowledgePointId(5L);
        row.setName("级数的敛散性");
        row.setSubject("数学一");
        row.setMasteryScore(new BigDecimal("0.3167"));
        row.setEvidenceCount(6);
        row.setWrongCount7d(5);
        row.setQuestionCount7d(7);
        row.setLastEventAt(LocalDateTime.of(2026, 12, 16, 9, 30));
        return row;
    }
}