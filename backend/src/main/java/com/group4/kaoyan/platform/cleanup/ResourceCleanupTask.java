package com.group4.kaoyan.platform.cleanup;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ResourceCleanupTask {

    public static final String TYPE_VECTOR_DOC = "VECTOR_DOC";
    public static final String TYPE_VECTOR_KB = "VECTOR_KB";
    public static final String TYPE_OBJECT_STORAGE = "OBJECT_STORAGE";

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_RETRY_WAIT = "RETRY_WAIT";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;
    private String taskType;
    private String resourceKey;
    private String status;
    private Integer attempts;
    private LocalDateTime nextRetryAt;
    private String lastError;
    private LocalDateTime finishedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
