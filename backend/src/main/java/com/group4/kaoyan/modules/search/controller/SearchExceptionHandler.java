// [精读] 所属任务：全文检索（搜索异常处理）。
// [精读] 作用：只拦截 search 包内的 SearchUnavailableException，统一转 HTTP 503；前端 toSearchFailure 据此区分“索引未就绪/搜索暂不可用”并允许重试。
package com.group4.kaoyan.modules.search.controller;

import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.search.client.SearchUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 搜索不可用统一 503，前端据此展示“搜索暂时不可用”，不当作业务参数错误。 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.group4.kaoyan.modules.search")
public class SearchExceptionHandler {

    @ExceptionHandler(SearchUnavailableException.class)
    public ResponseEntity<R<Void>> handleUnavailable(SearchUnavailableException e) {
        log.warn("搜索暂不可用：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(R.fail(503, e.getMessage() == null ? "搜索暂不可用" : e.getMessage()));
    }
}
