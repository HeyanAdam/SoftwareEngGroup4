package com.group4.kaoyan.modules.search.client;

/** Elasticsearch 不可用/未初始化/查询失败统一映射为 503。 */
public class SearchUnavailableException extends RuntimeException {

    public SearchUnavailableException(String message) {
        super(message);
    }

    public SearchUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
