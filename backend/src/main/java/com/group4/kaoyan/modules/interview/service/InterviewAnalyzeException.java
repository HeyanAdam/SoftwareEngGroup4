package com.group4.kaoyan.modules.interview.service;

/**
 * 分析链路业务异常：retryable 决定消费者走「scheduleRetry + requeue」还是
 * 「markFailed + reject 进 DLQ」。语义与图片题的 VisionException 一致。
 */
public class InterviewAnalyzeException extends RuntimeException {

    private final boolean retryable;

    public InterviewAnalyzeException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public InterviewAnalyzeException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
