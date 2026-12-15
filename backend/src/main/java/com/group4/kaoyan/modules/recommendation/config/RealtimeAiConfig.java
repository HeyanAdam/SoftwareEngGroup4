package com.group4.kaoyan.modules.recommendation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class RealtimeAiConfig {

    /**
     * 本地大模型通常只能串行生成；单并发加有界队列既防止打满模型，也避免画像事件
     * 在 Kafka 消费线程里被 45~90 秒的出题耗时阻塞。
     */
    @Bean("realtimeAiExecutor")
    public ThreadPoolTaskExecutor realtimeAiExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(24);
        executor.setKeepAliveSeconds(30);
        executor.setThreadNamePrefix("realtime-ai-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
