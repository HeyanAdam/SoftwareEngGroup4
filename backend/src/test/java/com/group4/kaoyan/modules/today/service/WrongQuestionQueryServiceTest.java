package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.today.dto.MarkMasteredResult;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.today.dto.WrongQuestionVO;
import com.group4.kaoyan.modules.today.entity.WrongQuestionRow;
import com.group4.kaoyan.modules.today.mapper.WrongQuestionQueryMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("错题查询与已掌握")
class WrongQuestionQueryServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long QUESTION_ID = 3001L;

    private WrongQuestionQueryMapper mapper;
    private TodayCacheEvictor evictor;
    private WrongQuestionQueryService service;

    @BeforeEach
    void setUp() {
        mapper = mock(WrongQuestionQueryMapper.class);
        evictor = mock(TodayCacheEvictor.class);
        service = new WrongQuestionQueryService(mapper, evictor);
    }

    @Test
    @DisplayName("同一题只出一条：直接使用数据库聚合的次数与时间")
    void aggregatesByDatabase() {
        when(mapper.count(USER_ID, null, null)).thenReturn(1L);
        when(mapper.selectPage(USER_ID, null, null, 0, 20)).thenReturn(List.of(row()));

        PageResult<WrongQuestionVO> page = service.page(USER_ID, null, null, null, null);

        assertEquals(1L, page.total());
        WrongQuestionVO vo = page.items().get(0);
        assertEquals(QUESTION_ID, vo.questionId());
        assertEquals(3, vo.wrongCount());
        assertEquals("QUESTION", vo.deepLink().type());
        assertEquals("/practice/question/" + QUESTION_ID, vo.deepLink().path());
        assertTrue(vo.lastWrongAt().toString().endsWith("+08:00"));
    }

    @Test
    @DisplayName("题干预览去掉换行并截断到 80 字")
    void truncatesStemPreview() {
        String stem = "第一行\n第二行 " + "x".repeat(120);
        String preview = WrongQuestionQueryService.preview(stem);

        assertFalse(preview.contains("\n"));
        assertEquals(80, preview.length());
        assertNull(WrongQuestionQueryService.preview(null));
    }

    @Test
    @DisplayName("知识点与科目筛选只作为绑定参数")
    void passesFilters() {
        when(mapper.count(USER_ID, 8L, "专业课")).thenReturn(0L);

        service.page(USER_ID, 8L, " 专业课 ", 1, 20);

        verify(mapper).count(USER_ID, 8L, "专业课");
        verify(mapper, never()).selectPage(anyLong(), any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("标记成功：更新全部未掌握记录并在事务后失效缓存")
    void markMasteredEvictsAfterCommit() {
        when(mapper.markMastered(USER_ID, QUESTION_ID)).thenReturn(2);
        when(mapper.countUnmastered(USER_ID)).thenReturn(1L);

        MarkMasteredResult result = service.markMastered(USER_ID, QUESTION_ID);

        assertTrue(result.mastered());
        assertEquals(1L, result.remainingWrongCount());
        verify(evictor).evictAfterCommit(USER_ID);
        verify(mapper, never()).countByUserAndQuestion(anyLong(), anyLong());
    }

    @Test
    @DisplayName("重复标记已掌握的题：幂等成功，不报 500")
    void markMasteredIsIdempotent() {
        when(mapper.markMastered(USER_ID, QUESTION_ID)).thenReturn(0);
        when(mapper.countByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(2L);
        when(mapper.countWrongByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(2L);
        when(mapper.countUnmastered(USER_ID)).thenReturn(0L);

        MarkMasteredResult result = service.markMastered(USER_ID, QUESTION_ID);

        assertTrue(result.mastered());
        assertEquals(0L, result.remainingWrongCount());
        verify(evictor, never()).evictAfterCommit(anyLong());
    }

    @Test
    @DisplayName("完全没有答题记录 → 404")
    void markMasteredNotFound() {
        when(mapper.markMastered(USER_ID, QUESTION_ID)).thenReturn(0);
        when(mapper.countByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(0L);
        when(mapper.countByQuestion(QUESTION_ID)).thenReturn(0L);

        BizException e = assertThrows(BizException.class,
                () -> service.markMastered(USER_ID, QUESTION_ID));
        assertEquals(404, e.getCode());
    }

    @Test
    @DisplayName("题只有别人的答题记录 → 403")
    void markMasteredForbidden() {
        when(mapper.markMastered(USER_ID, QUESTION_ID)).thenReturn(0);
        when(mapper.countByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(0L);
        when(mapper.countByQuestion(QUESTION_ID)).thenReturn(5L);

        BizException e = assertThrows(BizException.class,
                () -> service.markMastered(USER_ID, QUESTION_ID));
        assertEquals(ErrorCode.NO_DATA_ACCESS, e.getCode());
    }

    @Test
    @DisplayName("答过这题但全对、没有错题可标记 → 404")
    void markMasteredWithoutWrongAttemptReturns404() {
        when(mapper.markMastered(USER_ID, QUESTION_ID)).thenReturn(0);
        when(mapper.countByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(1L);
        when(mapper.countWrongByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(0L);

        BizException e = assertThrows(BizException.class,
                () -> service.markMastered(USER_ID, QUESTION_ID));
        assertEquals(404, e.getCode());
        verify(evictor, never()).evictAfterCommit(anyLong());
    }

    @Test
    @DisplayName("questionId 非法 → 参数错误，不查库")
    void rejectsInvalidQuestionId() {
        BizException e = assertThrows(BizException.class, () -> service.markMastered(USER_ID, 0L));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
        verifyNoInteractions(mapper);
    }

    @Test
    @DisplayName("只有当前用户的未掌握错题才能获取推荐知识点")
    void returnsKnowledgePointForOwnUnmasteredWrongQuestion() {
        when(mapper.selectUnmasteredKnowledgePointId(USER_ID, QUESTION_ID)).thenReturn(8L);

        assertEquals(8L, service.requireRecommendableKnowledgePointId(USER_ID, QUESTION_ID));
        verify(mapper, never()).countByUserAndQuestion(anyLong(), anyLong());
    }

    @Test
    @DisplayName("已掌握错题不再生成强化推荐")
    void rejectsMasteredWrongQuestionForRecommendation() {
        when(mapper.selectUnmasteredKnowledgePointId(USER_ID, QUESTION_ID)).thenReturn(null);
        when(mapper.countByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(1L);
        when(mapper.countWrongByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(1L);

        BizException e = assertThrows(BizException.class,
                () -> service.requireRecommendableKnowledgePointId(USER_ID, QUESTION_ID));
        assertEquals(409, e.getCode());
    }

    private WrongQuestionRow row() {
        WrongQuestionRow row = new WrongQuestionRow();
        row.setQuestionId(QUESTION_ID);
        row.setStem("栈与队列的特点是（ ）");
        row.setSubject("专业课");
        row.setDifficulty("MEDIUM");
        row.setKnowledgePointId(8L);
        row.setKnowledgePointName("栈与队列");
        row.setWrongCount(3);
        row.setLastWrongAt(LocalDateTime.of(2026, 12, 16, 8, 0));
        return row;
    }
}
