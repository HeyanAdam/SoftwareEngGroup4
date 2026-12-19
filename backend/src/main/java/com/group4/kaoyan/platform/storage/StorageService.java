package com.group4.kaoyan.platform.storage;

import java.io.InputStream;
import java.util.List;

// [精读] 所属任务：文件分片与断点续传（存储抽象层）。
// [精读] 文件定位：对象存储的最小能力集合（上传/上传分片/合并/下载/预签名/删除/桶名）；MinioStorageService 是唯一实现，FileService 面向该接口编程。
// [精读] 答辩要点：uploadPart 与 upload 语义相同（都是写一个对象），单独命名只是为了表达“这是分片”；真正把分片拼起来的是 compose（MinIO composeObject）。
/**
 * 文件存储抽象，当前实现为 MinIO，可替换成 OSS / 本地磁盘。
 */
public interface StorageService {

    void upload(String objectKey, InputStream in, long size, String contentType);

    /** 上传一个分片对象（与普通 upload 同语义，单独命名便于语义清晰）。 */
    void uploadPart(String objectKey, InputStream in, long size, String contentType);

    /** 把若干分片对象合成为一个完整对象（MinIO compose）。 */
    void compose(String targetKey, List<String> sourceKeys, String contentType);

    InputStream download(String objectKey);

    /** 生成一次性下载地址，expireMinutes 内有效。 */
    String presignedGet(String objectKey, int expireMinutes);

    void delete(String objectKey);

    /** 当前使用的桶名，写库时需要落 file_object.bucket_name。 */
    String bucketName();
}
