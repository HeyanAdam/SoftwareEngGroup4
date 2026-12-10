package com.group4.kaoyan.modules.questionfile.dto;

/**
 * 文档题目解析结果。前端拿到 text 后直接填进输入框，学生可编辑再发送。
 *
 * @param fileName  原始文件名
 * @param fileType  小写扩展名：txt / md / docx / pdf
 * @param text      抽出的纯文本（已截断）
 * @param charCount 截断后的字符数
 * @param truncated 是否因为超长被截断
 */
public record QuestionFileParseResult(
        String fileName,
        String fileType,
        String text,
        int charCount,
        boolean truncated) {
}