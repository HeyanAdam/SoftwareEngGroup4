// [精读] 所属任务：全文检索（不可用异常）。
// [精读] 含义：ES 关闭/未初始化/请求失败/别名未就绪都抛这个异常，由 SearchExceptionHandler 统一转 503，不与参数错误（400）混用。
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
