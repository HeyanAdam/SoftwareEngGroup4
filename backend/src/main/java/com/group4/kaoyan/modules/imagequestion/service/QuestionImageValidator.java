package com.group4.kaoyan.modules.imagequestion.service;

import com.group4.kaoyan.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;

/**
 * 题目图片校验：格式、魔数、大小、像素尺寸四道关卡，全部在后端做。
 *
 * <p>浏览器已经压缩过也不能省：前端压缩只是体验优化，服务端必须自己判断，
 * 否则只要改请求就能把任意文件写进 MinIO。</p>
 *
 * <p>只放行 JPEG / PNG。SVG 可携带脚本、GIF/WebP 需要可靠解码库，本阶段一律拒绝。</p>
 */
@Slf4j
@Component
public class QuestionImageValidator {

    public static final long MAX_SIZE = 10L * 1024 * 1024;
    public static final int MAX_EDGE = 4096;

    public static final String CONTENT_TYPE_JPEG = "image/jpeg";
    public static final String CONTENT_TYPE_PNG = "image/png";

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(CONTENT_TYPE_JPEG, CONTENT_TYPE_PNG);
    private static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            "svg", "gif", "webp", "bmp", "tif", "tiff", "ico", "pdf",
            "exe", "dll", "bat", "cmd", "sh", "js", "php", "jsp", "zip", "rar", "7z");

    /** 校验结果：宽高与规范化后的 MIME，供上传接口回填响应。 */
    public record ImageMeta(int width, int height, String contentType, long fileSize) {
    }

    public ImageMeta validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "图片不能为空");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BizException(400, "图片最大 10MB，请压缩后再上传");
        }
        String filename = file.getOriginalFilename();
        String ext = extensionOf(filename);
        if (ext != null && BLOCKED_EXTENSIONS.contains(ext)) {
            throw new BizException(400, "不支持的图片格式：" + ext);
        }
        String contentType = normalizeContentType(file.getContentType());
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new BizException(400, "只支持 JPG / PNG 图片");
        }

        byte[] head = readHead(file, 16);
        String detected = detectByMagic(head);
        if (detected == null) {
            throw new BizException(400, "文件内容不是有效的 JPG / PNG 图片");
        }
        if (!detected.equals(contentType)) {
            // 声称 png 实际是 jpeg 也拒绝：避免下游按 MIME 解码失败
            throw new BizException(400, "图片内容与声明的格式不一致");
        }

        BufferedImage image;
        try (InputStream in = file.getInputStream()) {
            image = ImageIO.read(in);
        } catch (IOException e) {
            throw new BizException(400, "图片无法解析，请更换图片");
        }
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
            throw new BizException(400, "图片无法解析，请更换图片");
        }
        if (image.getWidth() > MAX_EDGE || image.getHeight() > MAX_EDGE) {
            throw new BizException(400, "图片边长最大 4096px，请压缩后再上传");
        }
        log.info("题目图片校验通过 {}x{} {} {}B", image.getWidth(), image.getHeight(), contentType,
                file.getSize());
        return new ImageMeta(image.getWidth(), image.getHeight(), contentType, file.getSize());
    }

    /** 只读文件头，避免为了判魔数把大图整体读进内存。 */
    private byte[] readHead(MultipartFile file, int length) {
        byte[] buffer = new byte[length];
        try (InputStream in = file.getInputStream()) {
            int read = in.readNBytes(buffer, 0, length);
            if (read < 3) {
                throw new BizException(400, "文件内容不是有效的图片");
            }
            return buffer;
        } catch (IOException e) {
            throw new BizException(400, "读取图片失败");
        }
    }

    /** JPEG: FF D8 FF；PNG: 89 50 4E 47 0D 0A 1A 0A。 */
    static String detectByMagic(byte[] head) {
        if (head == null) {
            return null;
        }
        if (head.length >= 3
                && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return CONTENT_TYPE_JPEG;
        }
        if (head.length >= 8
                && (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G'
                && (head[4] & 0xFF) == 0x0D && (head[5] & 0xFF) == 0x0A
                && (head[6] & 0xFF) == 0x1A && (head[7] & 0xFF) == 0x0A) {
            return CONTENT_TYPE_PNG;
        }
        return null;
    }

    static String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        String value = contentType.trim().toLowerCase(Locale.ROOT);
        int semicolon = value.indexOf(';');
        if (semicolon > 0) {
            value = value.substring(0, semicolon).trim();
        }
        // 部分浏览器上传 PNG 会报 image/x-png，按 PNG 处理
        if ("image/x-png".equals(value)) {
            return CONTENT_TYPE_PNG;
        }
        if ("image/jpg".equals(value) || "image/pjpeg".equals(value)) {
            return CONTENT_TYPE_JPEG;
        }
        return value;
    }

    static String extensionOf(String filename) {
        if (filename == null) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 供测试复用：判断字节流是否为可解析图片。 */
    public static boolean isDecodable(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes)) != null;
        } catch (IOException e) {
            return false;
        }
    }
}