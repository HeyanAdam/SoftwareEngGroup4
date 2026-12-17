package com.group4.kaoyan.common.web;

import java.util.List;

/**
 * 本轮新接口统一分页响应（契约：{@code { items, total }}，page 从 1 开始）。
 *
 * <p>旧接口的 {@code R.PageData}（list/page_num/page_size）保持不动，
 * 避免改造存量接口影响前端既有页面。</p>
 */
public record PageResult<T>(List<T> items, long total) {

    /** 统一兜底：items 为 null 时返回空列表，避免前端拿到 null 报错。 */
    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> PageResult<T> of(List<T> items, long total) {
        return new PageResult<>(items, total);
    }

    public static <T> PageResult<T> empty() {
        return new PageResult<>(List.of(), 0);
    }
}
