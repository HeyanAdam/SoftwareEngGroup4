package com.group4.kaoyan.modules.imagequestion.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.imagequestion.dto.QuestionImageUploadResult;
import com.group4.kaoyan.modules.imagequestion.service.QuestionImageValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 题目图片上传（POST /api/v1/question-images）。
 *
 * <p>不复用通用上传接口：通用接口什么文件都收，题目图片必须先过
 * {@link QuestionImageValidator} 的格式/魔数/尺寸校验，才允许写 MinIO。</p>
 */
@RestController
@RequestMapping("/api/v1/question-images")
@RequiredArgsConstructor
public class QuestionImageController {

    private static final int PREVIEW_EXPIRE_MINUTES = 60;

    private final QuestionImageValidator validator;
    private final FileService fileService;

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "image-question", action = "UPLOAD_QUESTION_IMAGE", resourceType = "FILE")
    @PostMapping
    public R<QuestionImageUploadResult> upload(@RequestParam("file") MultipartFile file) {
        Long userId = StpUtil.getLoginIdAsLong();
        // 先校验再落对象：校验不过时 MinIO 里不留垃圾文件
        QuestionImageValidator.ImageMeta meta = validator.validate(file);
        FileObject saved = fileService.upload(userId, FileService.QUESTION_IMAGE, file);
        String previewUrl = fileService.downloadUrl(userId, saved.getId());
        return R.ok(new QuestionImageUploadResult(
                saved.getId(),
                previewUrl,
                PREVIEW_EXPIRE_MINUTES,
                meta.width(),
                meta.height(),
                meta.contentType(),
                meta.fileSize()));
    }
}