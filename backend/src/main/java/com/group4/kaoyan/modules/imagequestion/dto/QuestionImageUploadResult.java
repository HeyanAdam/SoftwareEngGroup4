package com.group4.kaoyan.modules.imagequestion.dto;

/**
 * 题目图片上传响应（POST /api/v1/question-images）。
 *
 * <p>只回 {@code fileId} 与短期预签名地址，不暴露 bucket / objectKey。</p>
 */
public record QuestionImageUploadResult(
        Long fileId,
        String previewUrl,
        int expiresInMinutes,
        int width,
        int height,
        String contentType,
        long fileSize) {
}