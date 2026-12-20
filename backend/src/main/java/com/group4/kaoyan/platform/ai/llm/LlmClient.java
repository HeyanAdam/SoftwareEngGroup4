package com.group4.kaoyan.platform.ai.llm;

import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * 对话模型客户端。模型名、地址、密钥全部来自配置，换模型只改环境变量。
 */
public interface LlmClient {

    record Msg(String role, String content) {
        public static Msg system(String c) {
            return new Msg("system", c);
        }

        public static Msg user(String c) {
            return new Msg("user", c);
        }

        public static Msg assistant(String c) {
            return new Msg("assistant", c);
        }
    }

    /** 流式输出，返回内容增量 */
    Flux<String> streamChat(List<Msg> messages);

    /** 非流式输出 */
    String chat(List<Msg> messages);

    /**
     * 最近一次调用实际使用的模型名。兜底切换后与主端点配置不同，
     * 实现返回 null 时由调用方回落到配置里的模型名。
     */
    default String modelName() {
        return null;
    }

    /**
     * 结构化 JSON 输出：支持 JSON Schema 的 OpenAI 兼容服务会强制模型按 schema 生成，
     * 不支持的实现退化为普通 chat，由调用方继续做解析与校验。
     */
    default String chatJson(List<Msg> messages, String schemaName, Map<String, Object> schema) {
        return chat(messages);
    }

    /**
     * 指定温度的结构化输出。出题这类要求“唯一正确答案”的调用用低温度，减少随机知识错误。
     */
    default String chatJson(List<Msg> messages, String schemaName, Map<String, Object> schema,
                            double temperature) {
        return chatJson(messages, schemaName, schema);
    }
}
