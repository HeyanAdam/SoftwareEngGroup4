// [精读] 所属任务：全文检索（索引重建线程池配置）。
// [精读] 作用：提供名为 searchReindexExecutor 的线程池 Bean；管理端异步重建与启动自举都提交到这里，避免 bulk 写索引占满 Tomcat HTTP 线程。
package com.group4.kaoyan.modules.search.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/** 重建索引单独线程池：管理端 HTTP 线程只负责提交，不被 bulk 请求拖住。 */
@Configuration
public class SearchReindexConfig {

    @Bean("searchReindexExecutor")
    public Executor searchReindexExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("search-reindex-");
        executor.initialize();
        return executor;
    }
}
