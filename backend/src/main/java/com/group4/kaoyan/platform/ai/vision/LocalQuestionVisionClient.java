package com.group4.kaoyan.platform.ai.vision;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 真实视觉模型适配器：调用本机 vision-service（PaddleOCR + 知识点词典）。
 *
 * <p>开关：{@code kaoyan.ai.vision-provider=local}，地址
 * {@code kaoyan.ai.local-vision-url}（默认 {@code http://127.0.0.1:8300/recognize}）。
 * 服务没起、图片识别不出文字时的错误语义认真区分：前者可重试，后者不可重试。</p>
 *
 * <p>图片从对象存储读成字节直接上传，不依赖服务端能否访问 MinIO，
 * 演示时同一台机器、同一热点都能跑。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "kaoyan.ai.vision-provider", havingValue = "local")
public class LocalQuestionVisionClient implements QuestionVisionClient {

    private static final String BOUNDARY = "----KaoyanVisionBoundary";

    private final AiProperties aiProperties;
    private final StorageService storageService;
    private final ObjectMapper objectMapper;

    @Override
    public Recognition recognize(Input input) {
        if (input == null || input.objectKey() == null) {
            throw new VisionException("缺少图片对象信息，无法识别", false);
        }
        byte[] imageBytes = download(input.objectKey());
        String endpoint = aiProperties.getAi().getLocalVisionUrl();
        int timeoutSeconds = aiProperties.getAi().getLocalVisionTimeoutSeconds();
        String fileName = input.objectKey().substring(input.objectKey().lastIndexOf('/') + 1);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(Math.max(10, timeoutSeconds)))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(
                        multipartBody(imageBytes, fileName, input.contentType())))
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
            throw new VisionException("识别服务被中断，请重试", true, e);
        } catch (Exception e) {
            // 服务没启动 / 端口不通：属于可重试（用户把服务拉起来再重试即可）
            throw new VisionException("识别服务不可用，请确认 vision-service 已启动：" + e.getMessage(), true, e);
        }

        int status = response.statusCode();
        if (status == 422) {
            throw new VisionException("未能识别出题目文字，请上传更清晰的照片", false);
        }
        if (status >= 500) {
            throw new VisionException("识别服务内部错误（HTTP " + status + "），请重试", true);
        }
        if (status != 200) {
            throw new VisionException("识别失败（HTTP " + status + "）", false);
        }

        try {
            JsonNode node = objectMapper.readTree(response.body());
            String questionText = node.path("questionText").asText("");
            if (questionText.isBlank()) {
                throw new VisionException("未能识别出题干，请上传更清晰的照片", false);
            }
            List<String> formulas = textList(node.path("formulas"));
            List<String> knowledgePoints = textList(node.path("knowledgePoints"));
            List<Option> options = new ArrayList<>();
            for (JsonNode option : node.path("options")) {
                String key = option.path("key").asText("");
                String text = option.path("text").asText("");
                if (!key.isBlank()) {
                    options.add(new Option(key, text));
                }
            }
            double confidence = node.path("confidence").asDouble(0.5);
            String subject = node.path("subject").asText("其他");
            return new Recognition(subject, questionText, formulas, options, knowledgePoints,
                    Math.max(0, Math.min(1, confidence)));
        } catch (VisionException e) {
            throw e;
        } catch (Exception e) {
            throw new VisionException("识别结果解析失败：" + e.getMessage(), true, e);
        }
    }

    private byte[] download(String objectKey) {
        try (InputStream in = storageService.download(objectKey)) {
            if (in == null) {
                throw new VisionException("图片已丢失，请重新上传", false);
            }
            return in.readAllBytes();
        } catch (VisionException e) {
            throw e;
        } catch (Exception e) {
            throw new VisionException("读取图片失败：" + e.getMessage(), true, e);
        }
    }

    private byte[] multipartBody(byte[] imageBytes, String fileName, String contentType) {
        String type = (contentType == null || contentType.isBlank()) ? "image/jpeg" : contentType;
        String head = "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: " + type + "\r\n\r\n";
        String tail = "\r\n--" + BOUNDARY + "--\r\n";
        byte[] headBytes = head.getBytes(StandardCharsets.UTF_8);
        byte[] tailBytes = tail.getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[headBytes.length + imageBytes.length + tailBytes.length];
        System.arraycopy(headBytes, 0, body, 0, headBytes.length);
        System.arraycopy(imageBytes, 0, body, headBytes.length, imageBytes.length);
        System.arraycopy(tailBytes, 0, body, headBytes.length + imageBytes.length, tailBytes.length);
        return body;
    }

    private static List<String> textList(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                String text = item.asText("");
                if (!text.isBlank()) {
                    values.add(text);
                }
            }
        }
        return values;
    }
}
