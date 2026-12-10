package com.group4.kaoyan.modules.questionfile.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.questionfile.dto.QuestionFileParseResult;
import com.group4.kaoyan.modules.questionfile.service.QuestionFileTextExtractor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题目文档上传解析（POST /api/v1/question-files）。
 *
 * <p>与拍照搜题互补：图片走 OCR，文档直接抽文字。
 * 解析结果不落库、不占存储，前端拿到文本填进输入框，学生确认后按普通答疑发送。</p>
 */
@RestController
@RequestMapping("/api/v1/question-files")
@RequiredArgsConstructor
public class QuestionFileController {

    private final QuestionFileTextExtractor extractor;

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "image-question", action = "PARSE_QUESTION_FILE", resourceType = "FILE")
    @PostMapping
    public R<QuestionFileParseResult> parse(@RequestParam("file") MultipartFile file) {
        String ext = extractor.validate(file);
        String text = extractor.extract(file, ext);
        boolean truncated = extractor.truncated(text);
        String clipped = extractor.clip(text);
        return R.ok(new QuestionFileParseResult(
                file.getOriginalFilename(),
                ext,
                clipped,
                clipped.length(),
                truncated));
    }
}