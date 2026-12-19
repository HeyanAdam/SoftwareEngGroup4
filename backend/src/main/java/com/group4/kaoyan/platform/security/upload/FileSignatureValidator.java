package com.group4.kaoyan.platform.security.upload;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * 上传文件的"魔数"（文件头签名）校验——安全策略第 3 条"文件安全校验"的核心一环。
 *
 * <p><b>为什么光校验扩展名不够</b>：攻击者把 {@code shell.html} 改名成 {@code a.png}
 * 就能过扩展名白名单。真正决定"浏览器会怎么解析"的是文件内容，所以必须读文件头，
 * 确认内容与声明的扩展名一致。扩展名白名单 + 魔数校验 + 服务端定 MIME，
 * 三者合起来才能堵住存储型 XSS 和"上传 webshell"这类问题。</p>
 *
 * <p><b>已知局限（如实说明）</b>：OOXML（docx/xlsx/pptx）本质是 zip，
 * 与普通 .zip 的头完全相同，仅凭前 16 字节无法区分；这里只保证"确实是个 zip 容器"，
 * 不保证不是恶意 zip。真正的深度检测需要杀毒引擎/沙箱，超出本课程项目范围。</p>
 */
public final class FileSignatureValidator {

    /** 读取的头部长度：mp4 的 ftyp 在偏移 4，webp 的 WEBP 在偏移 8，16 字节足够覆盖本项目所有类型。 */
    public static final int HEAD_LENGTH = 16;

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP = {'W', 'E', 'B', 'P'};
    private static final byte[] WAVE = {'W', 'A', 'V', 'E'};
    private static final byte[] PDF = {'%', 'P', 'D', 'F'};
    private static final byte[] ZIP_1 = {'P', 'K', 0x03, 0x04};
    private static final byte[] ZIP_2 = {'P', 'K', 0x05, 0x06};
    private static final byte[] ZIP_3 = {'P', 'K', 0x07, 0x08};
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
    private static final byte[] EBML = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};
    private static final byte[] FTYP = {'f', 't', 'y', 'p'};

    /** 纯文本类：没有魔数，只能检查"确实是文本"。 */
    public static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "md");

    private FileSignatureValidator() {
    }

    /**
     * 判断文件头是否与扩展名匹配。
     *
     * @param ext  小写扩展名（不含点）
     * @param head 文件开头最多 {@link #HEAD_LENGTH} 个字节
     */
    public static boolean matches(String ext, byte[] head) {
        if (ext == null || head == null || head.length == 0) {
            return false;
        }
        return switch (ext.toLowerCase()) {
            case "png" -> startsWith(head, 0, PNG);
            case "jpg", "jpeg" -> startsWith(head, 0, JPEG);
            case "webp" -> startsWith(head, 0, RIFF) && startsWith(head, 8, WEBP);
            case "wav" -> startsWith(head, 0, RIFF) && startsWith(head, 8, WAVE);
            case "pdf" -> startsWith(head, 0, PDF);
            // docx/xlsx/pptx 都是 zip 容器
            case "zip", "docx", "xlsx", "pptx" ->
                    startsWith(head, 0, ZIP_1) || startsWith(head, 0, ZIP_2) || startsWith(head, 0, ZIP_3);
            // 老版 Office（97-2003）是 OLE 复合文档
            case "doc", "xls", "ppt" -> startsWith(head, 0, OLE);
            case "webm" -> startsWith(head, 0, EBML);
            // mp4/mov/m4a 的容器标识 'ftyp' 固定在第 4-7 字节
            case "mp4", "mov", "m4a" -> startsWith(head, 4, FTYP);
            case "txt", "md" -> looksLikeText(head);
            default -> false;
        };
    }

    /** 字节数组在指定偏移处是否以指定前缀开头。 */
    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        if (data.length < offset + prefix.length) {
            return false;
        }
        return Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    /**
     * 文本文件判定：不含 NUL 字节，且按 UTF-8 解码不出现替换字符。
     *
     * <p>注意头部可能正好切在多字节字符中间，所以先截到最后一个完整字符边界再解码，
     * 否则正常中文文本会被误判成二进制。</p>
     */
    private static boolean looksLikeText(byte[] head) {
        for (byte b : head) {
            if (b == 0x00) {
                return false;
            }
        }
        int length = head.length;
        // 回退到 UTF-8 字符起始位置，避免"半个汉字"导致解码失败
        while (length > 0 && (head[length - 1] & 0xC0) == 0x80) {
            length--;
        }
        if (length > 0 && (head[length - 1] & 0x80) != 0) {
            length--;
        }
        if (length <= 0) {
            return true;
        }
        String text = new String(head, 0, length, StandardCharsets.UTF_8);
        return !text.contains("\uFFFD");
    }
}
