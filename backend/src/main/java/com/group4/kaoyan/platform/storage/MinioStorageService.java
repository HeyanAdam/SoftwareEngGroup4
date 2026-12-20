package com.group4.kaoyan.platform.storage;

import com.group4.kaoyan.common.BizException;
import io.minio.BucketExistsArgs;
import io.minio.ComposeObjectArgs;
import io.minio.ComposeSource;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

// [精读] 所属任务：文件分片与断点续传（对象存储实现层）。
// [精读] 文件定位：StorageService 的 MinIO 实现；FileService 只依赖 StorageService 接口，替换成 OSS/本地盘不影响业务代码。
// [精读] 分片存储方式：uploadPart 仍是 putObject，每个分片是 tmp 前缀下的独立对象 pN；complete 时 composeObject 按序号合并成一个正式对象（不是 MinIO 原生 multipart upload API）。
// [精读] 易混点：afterPropertiesSet 建桶失败只 warn 不致应用启动失败（MinIO 未就绪时文件功能降级）；presignedGet 用 publicEndpoint 或 X-Forwarded-Host 推导对外地址，避免浏览器拿到 localhost 链接；delete 失败抛 IllegalStateException 而不是 BizException，方便清理任务识别失败并重试。
/**
 * MinIO 实现。配置统一走 {@link MinioProperties}（application.yml 的 minio.* 节点），
 * 桶名 default kaoyan-files。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MinioStorageService implements StorageService, InitializingBean {

    private final MinioClient minioClient;
    private final MinioProperties properties;
    private final Map<String, MinioClient> presignClients = new ConcurrentHashMap<>();

    @Override
    public void afterPropertiesSet() {
        try {
            ensureBucket();
        } catch (Exception e) {
            // 中间件未就绪时不要让整个应用起不来，文件功能降级
            log.warn("MinIO 初始化失败，文件功能暂不可用：{}", e.getMessage());
        }
    }

    private void ensureBucket() throws Exception {
        String bucket = bucket();
        if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            log.info("已创建 MinIO bucket：{}", bucket);
        }
    }

    @Override
    public void upload(String objectKey, InputStream in, long size, String contentType) {
        put(objectKey, in, size, contentType);
    }

    @Override
    public void uploadPart(String objectKey, InputStream in, long size, String contentType) {
        put(objectKey, in, size, contentType);
    }

    // [精读] 直传和分片最终都调用这里：MinIO 没有“追加写分片”的概念，putObject 一次写入一个完整对象；分片就是 key 带 /p{n} 的独立对象。
    private void put(String objectKey, InputStream in, long size, String contentType) {
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket())
                    .object(objectKey)
                    .stream(in, size, -1)
                    .contentType(signedContentType(contentType))
                    .build());
        } catch (Exception e) {
            log.warn("对象写入失败 bucket={} object={} contentType={}：{}",
                    bucket(), objectKey, contentType, e.getMessage());
            throw new BizException(500, "文件存储失败：" + e.getMessage());
        }
    }

    /**
     * 只签媒体类型、不带参数：minio-java 与 MinIO 对含逗号的头值（如录制产出的
     * {@code video/webm;codecs=vp9,opus}）规范化不一致，带参数的 Content-Type 会稳定报
     * SignatureDoesNotMatch。对象元数据用纯媒体类型不影响浏览器播放。
     */
    private static String signedContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        int semicolon = contentType.indexOf(';');
        return (semicolon < 0 ? contentType : contentType.substring(0, semicolon)).trim();
    }

    // [精读] 合并：sourceKeys 必须按分片序号 1..N 的顺序传入（FileService 按 partNumber 查库），MinIO 按列表顺序拼接；合成后分片对象不会自动删除。
    @Override
    public void compose(String targetKey, List<String> sourceKeys, String contentType) {
        try {
            List<ComposeSource> sources = new ArrayList<>();
            for (String key : sourceKeys) {
                sources.add(ComposeSource.builder().bucket(bucket()).object(key).build());
            }
            minioClient.composeObject(ComposeObjectArgs.builder()
                    .bucket(bucket())
                    .object(targetKey)
                    .sources(sources)
                    .build());
        } catch (Exception e) {
            throw new BizException(500, "分片合并失败：" + e.getMessage());
        }
    }

    @Override
    public InputStream download(String objectKey) {
        try {
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(bucket())
                    .object(objectKey)
                    .build());
        } catch (Exception e) {
            throw new BizException(500, "文件读取失败：" + e.getMessage());
        }
    }

    @Override
    public String presignedGet(String objectKey, int expireMinutes) {
        try {
            return presignClient().getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucket())
                    .object(objectKey)
                    .expiry(Math.max(1, expireMinutes), TimeUnit.MINUTES)
                    .build());
        } catch (Exception e) {
            throw new BizException(500, "生成下载地址失败：" + e.getMessage());
        }
    }

    /**
     * 预签名地址要交给浏览器去下载，必须用浏览器访问得到的地址签名：
     * 用服务端的 endpoint 签出来的是 localhost，局域网用户拿到的是自己机器。
     * 优先用配置的公开地址；没配就看反向代理带过来的 X-Forwarded-Host（nginx 会带），
     * 本机换 IP 也不用改配置；两者都没有（直连后端、本地开发）就沿用服务端 endpoint。
     */
    // [精读] 预签名用独立的 presignClient：优先 publicEndpoint，其次反向代理的 X-Forwarded-Host/Proto，都没有才用服务端 endpoint；否则局域网用户下载链接会指向 localhost。
    private MinioClient presignClient() {
        String base = properties.getPublicEndpoint();
        if (base == null || base.isBlank()) {
            base = forwardedBaseUrl();
        }
        if (base == null || base.isBlank()) {
            return minioClient;
        }
        return presignClients.computeIfAbsent(base, url -> MinioClient.builder()
                .endpoint(url)
                .region(properties.getRegion())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .build());
    }

    private static String forwardedBaseUrl() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return null;
        }
        HttpServletRequest request = servletAttributes.getRequest();
        String host = request.getHeader("X-Forwarded-Host");
        if (host == null || host.isBlank()) {
            return null;
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        return (proto == null || proto.isBlank() ? request.getScheme() : proto.trim())
                + "://" + host.trim();
    }

    @Override
    public void delete(String objectKey) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(bucket())
                    .object(objectKey)
                    .build());
        } catch (Exception e) {
            // 删除任务必须知道真实失败，才能留在清理 Outbox 中重试。
            log.warn("删除对象失败：{}，{}", objectKey, e.getMessage(), e);
            throw new IllegalStateException("删除对象失败：" + objectKey, e);
        }
    }

    @Override
    public String bucketName() {
        return bucket();
    }

    private String bucket() {
        return properties.getBucket() == null || properties.getBucket().isBlank()
                ? "kaoyan-files" : properties.getBucket();
    }
}
