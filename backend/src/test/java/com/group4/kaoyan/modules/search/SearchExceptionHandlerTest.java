package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.search.client.SearchUnavailableException;
import com.group4.kaoyan.modules.search.controller.SearchExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DisplayName("搜索异常映射")
class SearchExceptionHandlerTest {

    private final SearchExceptionHandler handler = new SearchExceptionHandler();

    @Test
    @DisplayName("ES 不可用返回 503 与业务码 503")
    void unavailableMapsTo503() {
        ResponseEntity<R<Void>> response = handler.handleUnavailable(
                new SearchUnavailableException("连接 ES 失败"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(503, response.getBody().getCode());
        assertEquals("连接 ES 失败", response.getBody().getMessage());
    }

    @Test
    @DisplayName("空消息使用兜底文案")
    void emptyMessageFallback() {
        ResponseEntity<R<Void>> response = handler.handleUnavailable(
                new SearchUnavailableException(null));

        assertEquals(503, response.getBody().getCode());
        assertEquals("搜索暂不可用", response.getBody().getMessage());
    }
}
