package com.group4.kaoyan.platform.ai.transcribe;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地语音转写客户端（复试训练 ASR）：调用 vision-service 的 {@code POST /transcribe}
 * （faster-whisper），范式与 {@code LocalQuestionVisionClient} 一致——JDK HttpClient
 * 手工拼 multipart，媒体字节直接上传，不依赖服务端能否访问 MinIO。
 *
 * <p>地址与超时来自 {@code kaoyan.ai.local-transcribe-url} /
 * {@code kaoyan.ai.local-transcribe-timeout-seconds}（默认 300 秒，转写慢）。
 * 错误语义：服务没起 / 5xx / 响应 JSON 非法 → 可重试；
 * 422（音频里没有人声）与其他 4xx → 不可重试。日志不打印音频内容与地址。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalTranscribeClient {

    private static final String BOUNDARY = "----KaoyanTranscribeBoundary";

    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    /** 转写片段：start/end 为毫秒时间戳。 */
    public record Segment(long start, long end, String text) {
    }

    /** 转写结果：全文 + 字符数 + 媒体时长（秒）+ 时间轴片段 + 服务端可选回报的模型名。 */
    public record Transcription(String text, int charCount, double durationSeconds,
                                List<Segment> segments, String model) {
    }

    /** 转写失败：retryable 区分「服务问题重投」与「音频本身问题直接 FAILED」。 */
    public static class TranscribeException extends RuntimeException {

        private final boolean retryable;

        public TranscribeException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public TranscribeException(String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.retryable = retryable;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }

    public Transcription transcribe(byte[] mediaBytes, String contentType) {
        if (mediaBytes == null || mediaBytes.length == 0) {
            throw new TranscribeException("媒体文件为空，无法转写", false);
        }
        String endpoint = aiProperties.getAi().getLocalTranscribeUrl();
        int timeoutSeconds = aiProperties.getAi().getLocalTranscribeTimeoutSeconds();
        String fileName = fileNameFor(contentType);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(10, timeoutSeconds)))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(
                        multipartBody(mediaBytes, fileName, contentType)))
                .build();

        HttpResponse<String> response;
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TranscribeException("转写服务被中断，请重试", true, e);
        } catch (Exception e) {
            // 服务没启动 / 端口不通：可重试（把 vision-service 拉起来重投即可）
            // ConnectException 的 getMessage() 常为 null，兜底用异常类名，避免 fail_reason 出现「…：null」
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            log.warn("转写服务不可用 type={}", e.getClass().getSimpleName());
            throw new TranscribeException("转写服务不可用，请确认 vision-service 已启动："
                    + detail, true, e);
        }

        int status = response.statusCode();
        if (status == 422) {
            throw new TranscribeException("音频中未识别出有效语音，请重新录制", false);
        }
        if (status >= 500) {
            throw new TranscribeException("转写服务内部错误（HTTP " + status + "），请重试", true);
        }
        if (status != 200) {
            throw new TranscribeException("转写失败（HTTP " + status + "）", false);
        }

        try {
            JsonNode node = objectMapper.readTree(response.body());
            String text = node.path("text").asText("");
            int charCount = node.path("charCount").asInt(text.length());
            double durationSeconds = node.path("durationSeconds").asDouble(0);
            List<Segment> segments = new ArrayList<>();
            for (JsonNode item : node.path("segments")) {
                segments.add(new Segment(
                        item.path("start").asLong(0),
                        item.path("end").asLong(0),
                        item.path("text").asText("")));
            }
            // model 为可选字段：服务端回报实际使用的 Whisper 模型（如 small-int8），缺省 null
            String model = node.path("model").asText(null);
            return new Transcription(text, charCount, durationSeconds, segments, model);
        } catch (Exception e) {
            // 非法响应视为可重试失败：多半是服务半启动/代理截断，重来一次通常能好
            log.warn("转写响应解析失败 type={}", e.getClass().getSimpleName());
            throw new TranscribeException("转写结果解析失败：" + e.getMessage(), true, e);
        }
    }

    /** multipart 的 filename 带真实扩展名，服务端 ffmpeg 转码时据此识别容器格式。 */
    private static String fileNameFor(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "media.bin";
        }
        String type = contentType.toLowerCase();
        int slash = type.indexOf('/');
        String subtype = slash >= 0 ? type.substring(slash + 1) : type;
        int semi = subtype.indexOf(';');
        if (semi >= 0) {
            subtype = subtype.substring(0, semi);
        }
        subtype = subtype.trim();
        return subtype.isEmpty() ? "media.bin" : "media." + subtype;
    }

    private byte[] multipartBody(byte[] mediaBytes, String fileName, String contentType) {
        String type = (contentType == null || contentType.isBlank())
                ? "application/octet-stream" : contentType;
        String head = "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: " + type + "\r\n\r\n";
        String tail = "\r\n--" + BOUNDARY + "--\r\n";
        byte[] headBytes = head.getBytes(StandardCharsets.UTF_8);
        byte[] tailBytes = tail.getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[headBytes.length + mediaBytes.length + tailBytes.length];
        System.arraycopy(headBytes, 0, body, 0, headBytes.length);
        System.arraycopy(mediaBytes, 0, body, headBytes.length, mediaBytes.length);
        System.arraycopy(tailBytes, 0, body, headBytes.length + mediaBytes.length, tailBytes.length);
        return body;
    }
}
