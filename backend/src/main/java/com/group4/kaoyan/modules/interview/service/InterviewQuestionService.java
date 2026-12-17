package com.group4.kaoyan.modules.interview.service;

import com.group4.kaoyan.modules.interview.dto.InterviewQuestionView;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 复试题库查询：只返回 PUBLISHED 题目，视图剔除 reference_points（契约红线）。
 */
@Service
@RequiredArgsConstructor
public class InterviewQuestionService {

    private final InterviewQuestionMapper questionMapper;

    public List<InterviewQuestionView> listPublished(String subject, String category) {
        return questionMapper.selectPublished(blankToNull(subject), blankToNull(category))
                .stream()
                .map(InterviewQuestionService::toView)
                .toList();
    }

    /** 实体 → 对外视图：刻意不映射 referencePoints，编译期就杜绝泄漏。 */
    static InterviewQuestionView toView(InterviewQuestion question) {
        return new InterviewQuestionView(
                question.getId(),
                question.getSubject(),
                question.getCategory(),
                question.getContent(),
                question.getDifficulty(),
                question.getPrepareSeconds(),
                question.getAnswerSeconds());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
