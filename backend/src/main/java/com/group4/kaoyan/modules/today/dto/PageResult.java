package com.group4.kaoyan.modules.today.dto;

import java.util.List;

/**
 * 本轮新接口的统一分页结构 {@code { items, total }}（契约 §5.3 第 3 条）。
 *
 * <p>旧接口（通知等）继续使用 {@code list / total / page_num / page_size}，
 * 这里只服务 {@code /knowledge-states}、{@code /wrong-questions} 两组新查询，
 * 两种口径并存是契约明确允许的，不做强行统一。</p>
 *
 * @param items 当前页数据，永不为 {@code null}
 * @param total 满足条件的总条数
 */
public record PageResult<T>(List<T> items, long total) {

    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> PageResult<T> empty() {
        return new PageResult<>(List.of(), 0L);
    }

    public static <T> PageResult<T> of(List<T> items, long total) {
        return new PageResult<>(items, total);
    }
}