package com.group4.kaoyan.platform.security.upload;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文件头校验单测（安全策略第 3 条）。
 *
 * <p>重点是"伪装"场景：扩展名是 png、内容是 HTML，必须判为不匹配。</p>
 */
class FileSignatureValidatorTest {

    private static byte[] head(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return bytes;
    }

    private static byte[] text(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void PNG头识别为图片() {
        byte[] png = head(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13);
        assertTrue(FileSignatureValidator.matches("png", png));
    }

    @Test
    void HTML伪装成PNG会被拒绝() {
        byte[] html = text("<!DOCTYPE html><html>");
        // 这正是"改扩展名绕过白名单"的攻击方式
        assertFalse(FileSignatureValidator.matches("png", html));
        assertFalse(FileSignatureValidator.matches("jpg", html));
    }

    @Test
    void JPEG只校验前三个字节() {
        assertTrue(FileSignatureValidator.matches("jpg", head(0xFF, 0xD8, 0xFF, 0xE0)));
        assertTrue(FileSignatureValidator.matches("jpeg", head(0xFF, 0xD8, 0xFF, 0xE1)));
        assertFalse(FileSignatureValidator.matches("jpg", head(0xFF, 0xD8, 0x00, 0x00)));
    }

    @Test
    void WEBP需要同时有RIFF和WEBP标记() {
        byte[] webp = text("RIFF????WEBPVP8 ");
        assertTrue(FileSignatureValidator.matches("webp", webp));
        // 只有 RIFF 是 wav，不是 webp
        assertFalse(FileSignatureValidator.matches("webp", text("RIFF????WAVEfmt ")));
    }

    @Test
    void PDF与ZIP与老Office分别识别() {
        assertTrue(FileSignatureValidator.matches("pdf", text("%PDF-1.7")));
        assertTrue(FileSignatureValidator.matches("zip", head(0x50, 0x4B, 0x03, 0x04)));
        // docx 是 zip 容器，魔数与 zip 相同
        assertTrue(FileSignatureValidator.matches("docx", head(0x50, 0x4B, 0x03, 0x04)));
        // doc 是老 OLE 复合文档
        assertTrue(FileSignatureValidator.matches("doc",
                head(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)));
        // docx 扩展名但内容是 OLE：说明用户把 .doc 改名了，拒绝（提示下错格式）
        assertFalse(FileSignatureValidator.matches("docx",
                head(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)));
    }

    @Test
    void 视频音频按容器标识识别() {
        assertTrue(FileSignatureValidator.matches("mp4", text("....ftypisom")));
        assertTrue(FileSignatureValidator.matches("mov", text("....ftypqt  ")));
        assertTrue(FileSignatureValidator.matches("webm", head(0x1A, 0x45, 0xDF, 0xA3)));
        assertTrue(FileSignatureValidator.matches("wav", text("RIFF????WAVEfmt ")));
        // 头部不足 16 字节时不能崩
        assertFalse(FileSignatureValidator.matches("mp4", text("abc")));
    }

    @Test
    void 文本类只要求是合法UTF8且不含NUL() {
        assertTrue(FileSignatureValidator.matches("txt", text("408 数据结构笔记")));
        assertTrue(FileSignatureValidator.matches("md", text("# 标题\n正文")));
        // 二进制内容（含 NUL）不允许冒充文本
        assertFalse(FileSignatureValidator.matches("txt", head(0x41, 0x00, 0x42)));
        // 非法 UTF-8 字节序列也不行
        assertFalse(FileSignatureValidator.matches("md", head(0xC3, 0x28, 0x41)));
    }

    @Test
    void 未知扩展名一律不放行() {
        assertFalse(FileSignatureValidator.matches("exe", head(0x4D, 0x5A)));
        assertFalse(FileSignatureValidator.matches(null, text("x")));
        assertFalse(FileSignatureValidator.matches("png", new byte[0]));
    }
}
