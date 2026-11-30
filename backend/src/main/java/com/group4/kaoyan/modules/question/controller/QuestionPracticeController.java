package com.group4.kaoyan.modules.question.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.question.dto.QuestionPracticeVO;
import com.group4.kaoyan.modules.question.service.QuestionPracticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 练习取题。响应不含答案与解析。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QuestionPracticeController {

    private final QuestionPracticeService questionPracticeService;

    @SaCheckPermission(PermissionConstants.QUESTION_VIEW)
    @GetMapping("/questions/{id}/practice")
    public R<QuestionPracticeVO> practice(@PathVariable Long id) {
        return R.ok(questionPracticeService.practice(id));
    }
}
