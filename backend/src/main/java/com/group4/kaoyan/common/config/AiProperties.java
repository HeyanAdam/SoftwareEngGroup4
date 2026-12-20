package com.group4.kaoyan.common.config;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 全部可配置项集中在此，对应 application.yml 的 kaoyan.* 节点。
 * 所有值都可用环境变量覆盖，代码里不出现地址、密钥、模型名。
 */
@Data
@Component
@ConfigurationProperties(prefix = "kaoyan")
public class AiProperties {

    private Llm llm = new Llm();
    private Embedding embedding = new Embedding();
    private Milvus milvus = new Milvus();
    private Storage storage = new Storage();
    private Rag rag = new Rag();
    private Ai ai = new Ai();
    private QuestionBank questionBank = new QuestionBank();

    /**
     * AI 能力开关：决定注入哪个适配器，切换模型只改配置、不改源码。
     *
     * <ul>
     *   <li>{@code provider}：openai（默认，真实 DeepSeek）/ mock</li>
     *   <li>{@code visionProvider}：local（默认，调用共享 OCR 服务）/ mock（仅测试或显式演示）</li>
     *   <li>{@code retrievalProvider}：real（Milvus 检索）/ mock（固定资料片段）</li>
     * </ul>
     */
    @Data
    public static class Ai {
        private String provider = "openai";
        private String visionProvider = "local";
        private String retrievalProvider = "real";
        /** Mock 视觉识别的默认场景：MathNormal / EnglishNormal / LowConfidence / Timeout / Unsupported */
        private String visionScenario = "MathNormal";
        /** Mock 流式回答每段之间的间隔（毫秒），用来验证前端流式渲染 */
        private int mockStreamDelayMillis = 120;
        /** 无模型模式下的引导式示例回答，按段下发 */
        private String mockAnswer = "";
        /** 本地识别服务地址（visionProvider=local 时生效），由 vision-service 提供 */
        private String localVisionUrl = "http://127.0.0.1:8300/recognize";
        /** 本地识别超时（秒）：OCR 首张图要加载模型，给足 60 秒 */
        private int localVisionTimeoutSeconds = 60;
        /** 本地转写服务地址（复试训练 ASR），由 vision-service 的 /transcribe 提供 */
        private String localTranscribeUrl = "http://127.0.0.1:8300/transcribe";
        /** 本地转写超时（秒）：Whisper 转写整段作答很慢，给足 300 秒 */
        private int localTranscribeTimeoutSeconds = 300;
    }

    /**
     * 对话生成模型配置：DeepSeek（OpenAI 兼容 /chat/completions）。
     * 只负责把 Prompt 生成回答，不负责向量化。
     */
    @Data
    public static class Llm {
        private String baseUrl = "https://api.deepseek.com/v1";
        private String apiKey = "";
        private String model = "deepseek-chat";
        private double temperature = 0.3;
        private int maxTokens = 2048;
        /** Qwen3 的思考 token 计入 max_tokens，关闭时下发 chat_template_kwargs.enable_thinking=false */
        private boolean enableThinking = true;
        /** 是否使用 SSE 流式输出；部分 OpenAI 兼容服务只支持非流式，可关闭后按段落下发 */
        private boolean streamEnabled = true;
        /** 兼容旧配置：未显式配置读取超时时，回落到该值 */
        private int timeoutSeconds = 60;
        /** 建连超时（秒），独立于读取超时 */
        private int connectTimeoutSeconds = 10;
        /** 流式读取超时（秒）：两段增量之间允许的最长静默 */
        private int readTimeoutSeconds = 60;
        /** 主端点不可用时的兜底端点；默认关闭，缺 Key 时不会误发外网。
         *  不在这里预初始化：Fallback 继承 Llm，预初始化会无限递归。 */
        private Fallback fallback;
    }

    /**
     * 兜底端点：主端点（本地大模型）连不上/超时/上游异常时改调这里。
     * 连接参数与主端点同构，额外带「首 token 超时 + 失败阈值 + 冷却」三个防抖项。
     */
    @Data
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    public static class Fallback extends Llm {
        /** 是否启用兜底；关闭时行为与单端点完全一致 */
        private boolean enabled = false;
        /** 主端点多久没吐出第一个 token 就判定不可用（秒） */
        private int firstTokenTimeoutSeconds = 45;
        /** 连续多少次可兜底失败后进入冷却，冷却期内直接走兜底端点 */
        private int failureThreshold = 2;
        /** 冷却时长（秒），到期后放一次探测回主端点 */
        private int cooldownSeconds = 60;
    }

    /**
     * 向量化模型配置：千问 Embedding（DashScope 的 OpenAI 兼容 /embeddings）。
     * 只输出向量、不面对用户；dimension 必须与 Milvus collection 维度一致。
     * 这里的默认值仅在配置缺失时生效，实际部署以 application.yml / .env 为准。
     */
    @Data
    public static class Embedding {
        private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1";
        private String apiKey = "";
        private String model = "text-embedding-v3";
        private int dimension = 1024;
        private int batchSize = 16;
        private int timeoutSeconds = 30;
    }

    @Data
    public static class Milvus {
        private String host = "localhost";
        private int port = 19530;
        private String collection = "doc_chunk";
        private int dimension = 1024;
        private int topK = 6;
        private double scoreThreshold = 0.3;
    }

    @Data
    public static class Storage {
        private String endpoint = "http://localhost:9000";
        private String accessKey = "minioadmin";
        private String secretKey = "minioadmin";
        private String bucket = "kaoyan";
    }

    @Data
    public static class Rag {
        private int chunkSize = 400;
        private int chunkOverlap = 80;
        private int historyRounds = 6;
    }

    /**
     * 题库精确匹配（拍照搜题第一跳）：先查题库，命中就用人工核验的答案与解析，
     * 未命中再调大模型。阈值过低会误命中相似题型，过高则命不中 OCR 噪声较大的题干。
     */
    @Data
    public static class QuestionBank {
        /** 关闭后所有问题都直接走大模型，便于对比效果 */
        private boolean enabled = true;
        /** 命中阈值（0–1）：3-gram Dice 相似度，默认 0.86 */
        private double matchThreshold = 0.86;
        /** 每次最多加载多少道已发布题目参与匹配 */
        private int maxCandidates = 5000;
        /** 候选快照缓存秒数；0 表示每次都重新查库 */
        private long cacheSeconds = 60;
    }
}
