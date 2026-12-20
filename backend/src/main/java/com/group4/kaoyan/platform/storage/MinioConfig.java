// [精读] 所属任务：文件分片与断点续传（对象存储配置）。
// [精读] 文件定位：注册全局唯一 MinioClient Bean（endpoint + accessKey/secretKey），供 MinioStorageService 上传/合并/下载使用；配置项来自 application.yml 的 minio.*（见 MinioProperties）。
package com.group4.kaoyan.platform.storage;

import io.minio.MinioClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(MinioProperties.class)
public class MinioConfig {
    @Bean
    public MinioClient minioClient(MinioProperties properties) {
        return MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .build();
    }
}
