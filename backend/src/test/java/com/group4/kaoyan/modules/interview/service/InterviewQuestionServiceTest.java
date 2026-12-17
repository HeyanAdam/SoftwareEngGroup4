package com.group4.kaoyan.modules.interview.service;

import com.group4.kaoyan.modules.interview.dto.InterviewQuestionView;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 题目筛选：subject/category 空白归一为 null（不过滤），视图映射不带评分要点。 */
class InterviewQuestionServiceTest {

    private InterviewQuestionMapper questionMapper;
    private InterviewQuestionService service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(InterviewQuestionMapper.class);
        service = new InterviewQuestionService(questionMapper);
    }

    @Test
    void blankFiltersShouldBecomeNull() {
        when(questionMapper.selectPublished(null, null)).thenReturn(List.of());
        service.listPublished("  ", null);
        verify(questionMapper).selectPublished(null, null);
    }

    @Test
    void filtersShouldPassThroughTrimmed() {
        when(questionMapper.selectPublished("408", "专业")).thenReturn(List.of());
        service.listPublished(" 408 ", "专业");
        verify(questionMapper).selectPublished("408", "专业");
    }

    @Test
    void viewShouldDropReferencePoints() {
        InterviewQuestion question = new InterviewQuestion();
        question.setId(4L);
        question.setSubject("408");
        question.setCategory("专业");
        question.setContent("请讲一下快速排序。");
        question.setReferencePoints("评分参考要点（不返回学生）");
        question.setDifficulty("MEDIUM");
        question.setPrepareSeconds(15);
        question.setAnswerSeconds(180);
        when(questionMapper.selectPublished("408", "专业")).thenReturn(List.of(question));

        List<InterviewQuestionView> views = service.listPublished("408", "专业");

        assertEquals(1, views.size());
        InterviewQuestionView view = views.get(0);
        assertEquals(4L, view.id());
        assertEquals("请讲一下快速排序。", view.content());
        assertEquals(180, view.answerSeconds());
        // record 组件里没有 referencePoints 字段，映射函数也不可能带出来
        assertEquals(7, InterviewQuestionView.class.getRecordComponents().length);
    }
}
