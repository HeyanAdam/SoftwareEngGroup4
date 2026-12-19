package com.group4.kaoyan.modules.question.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.question.dto.StartAttemptRequest;
import com.group4.kaoyan.modules.question.dto.StartAttemptResult;
import com.group4.kaoyan.modules.question.dto.SubmitAttemptRequest;
import com.group4.kaoyan.modules.question.dto.SubmitAttemptResult;
import com.group4.kaoyan.modules.question.service.QuestionPracticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开始练习与提交答案。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class QuestionAttemptController {

    private final QuestionPracticeService questionPracticeService;

    @SaCheckPermission(PermissionConstants.QUESTION_VIEW)
    @PostMapping("/question-attempts")
    public R<StartAttemptResult> start(@Valid @RequestBody StartAttemptRequest request) {
        return R.ok(questionPracticeService.start(SecurityUtils.currentUserId(), request));
    }

    @SaCheckPermission(PermissionConstants.QUESTION_VIEW)
    @PostMapping("/question-attempts/{attemptId}/submit")
    public R<SubmitAttemptResult> submit(@PathVariable Long attemptId,
                                         @Valid @RequestBody SubmitAttemptRequest request) {
        String answer = request == null ? null : request.answer();
        return R.ok(questionPracticeService.submit(SecurityUtils.currentUserId(), attemptId, answer));
    }
}
