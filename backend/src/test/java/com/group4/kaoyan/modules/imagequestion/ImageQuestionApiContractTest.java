package com.group4.kaoyan.modules.imagequestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.imagequestion.dto.ImageQuestionTaskView;
import com.group4.kaoyan.modules.imagequestion.dto.QuestionImageUploadResult;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 接口契约测试：字段名与文档冻结样例必须一致。
 *
 * <p>这里校验的是「前端和模型电脑共同依赖的 JSON 形状」，
 * 不启动 Spring 上下文（避免依赖数据库/Rabbit）。</p>
 */
class ImageQuestionApiContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static ImageQuestionTaskView succeeded() {
        QuestionVisionClient.Recognition recognition = new QuestionVisionClient.Recognition(
                "MATH", "已知函数 f(x)=x^2+2x+1，求单调区间。",
                List.of("f(x)=x^2+2x+1"),
                List.of(new QuestionVisionClient.Option("A", "递增")),
                List.of("函数的单调性"),
                0.92);
        return new ImageQuestionTaskView(501L, "SUCCEEDED", 100, 0, null, false, 101L,
                "第三步为什么这样变形？", recognition);
    }

    @Test
    void taskViewShouldMatchFrozenContract() {
        JsonNode node = objectMapper.valueToTree(succeeded());
        assertEquals(501L, node.get("taskId").asLong());
        assertEquals("SUCCEEDED", node.get("status").asText());
        assertEquals(100, node.get("progress").asInt());
        assertEquals("MATH", node.at("/recognition/subject").asText());
        assertEquals(0.92, node.at("/recognition/confidence").asDouble(), 0.0001);
        assertEquals("A", node.at("/recognition/options/0/key").asText());
        assertTrue(node.at("/recognition/knowledgePoints").isArray());
        assertEquals(101L, node.get("fileId").asLong());
    }

    @Test
    void failedTaskShouldCarryRetryableAndError() {
        ImageQuestionTaskView failed = new ImageQuestionTaskView(502L, "FAILED", 100, 3,
                "图片内容无法识别，请上传更清晰的照片", true, 101L, null, null);
        JsonNode node = objectMapper.valueToTree(failed);
        assertEquals("FAILED", node.get("status").asText());
        assertTrue(node.get("retryable").asBoolean());
        assertTrue(node.get("errorMessage").asText().contains("更清晰"));
        assertTrue(node.get("recognition").isNull());
    }

    @Test
    void uploadResultShouldNotLeakObjectKey() {
        QuestionImageUploadResult result = new QuestionImageUploadResult(
                101L, "https://minio/preview?sign=1", 60, 1600, 1200, "image/jpeg", 384512L);
        JsonNode node = objectMapper.valueToTree(result);
        assertEquals(101L, node.get("fileId").asLong());
        assertEquals(60, node.get("expiresInMinutes").asInt());
        assertEquals(1600, node.get("width").asInt());
        assertEquals(1200, node.get("height").asInt());
        assertTrue(node.get("objectKey") == null);
        assertTrue(node.get("bucketName") == null);
    }
}