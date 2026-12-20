package com.group4.kaoyan.platform.security.upload;

/**
 * 文件类型 → 白名单 MIME 的服务端映射。
 *
 * <p><b>为什么不信任客户端传的 Content-Type</b>：它完全由攻击者控制。
 * 上传一个真 PNG 但声明 {@code text/html}，如果对象存储按声明值返回响应头，
 * 浏览器就会把图片当网页渲染——这正是存储型 XSS 的经典路径。
 * 所以对象存储的 Content-Type 一律由扩展名在服务端决定。</p>
 */
public final class ContentTypes {

    private static final String OCTET_STREAM = "application/octet-stream";

    private ContentTypes() {
    }

    /** 按扩展名返回标准 MIME；未知类型退化为二进制流（浏览器会下载而不是渲染）。 */
    public static String of(String ext) {
        if (ext == null) {
            return OCTET_STREAM;
        }
        return switch (ext.toLowerCase()) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            case "pdf" -> "application/pdf";
            case "txt" -> "text/plain; charset=utf-8";
            case "md" -> "text/markdown; charset=utf-8";
            case "zip" -> "application/zip";
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls" -> "application/vnd.ms-excel";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt" -> "application/vnd.ms-powerpoint";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "webm" -> "video/webm";
            case "mp4" -> "video/mp4";
            case "mov" -> "video/quicktime";
            case "wav" -> "audio/wav";
            case "m4a" -> "audio/mp4";
            // 未知类型：不渲染，直接当下载
            default -> OCTET_STREAM;
        };
    }
}
