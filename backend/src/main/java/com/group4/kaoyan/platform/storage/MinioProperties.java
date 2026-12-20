// [精读] 所属任务：文件分片与断点续传（对象存储配置项）。
// [精读] 字段含义：endpoint 是后端访问 MinIO 的地址；publicEndpoint 是浏览器下载预签名 URL 的对外地址（可空，空时按请求 Host 推导）；bucket 默认 kaoyan-files；region 显式指定避免预签名时联网查询区域。
package com.group4.kaoyan.platform.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "minio")
public class MinioProperties {
    private String endpoint;
    /** 预签名地址用的对外地址；留空则按当前请求的 Host 推导 */
    private String publicEndpoint;
    private String accessKey;
    private String secretKey;
    private String bucket;
    /** MinIO 区域；显式指定后签名不再联网查区域，默认与 MinIO 服务端默认值一致 */
    private String region = "us-east-1";

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getPublicEndpoint() {
        return publicEndpoint;
    }

    public void setPublicEndpoint(String publicEndpoint) {
        this.publicEndpoint = publicEndpoint;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }
}
