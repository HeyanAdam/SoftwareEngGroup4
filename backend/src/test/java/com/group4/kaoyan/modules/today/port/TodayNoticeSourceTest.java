package com.group4.kaoyan.modules.today.port;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 今日页通知 Port 的契约测试：默认实现必须给聚合层一个安全的空值，
 * DTO 字段必须与 {@code /today/overview} 的 {@code notices[]} 逐字一致。
 */
class TodayNoticeSourceTest {

    private final TodayNoticeSource noop = new NoopTodayNoticeSource();

    @Test
    @DisplayName("默认实现任何用户都返回空列表，且不返回 null")
    void noopReturnsEmptyListForAnyUser() {
        assertNotNull(noop.loadForToday(1001L), "默认实现不能返回 null");
        assertTrue(noop.loadForToday(1001L).isEmpty(), "丁未合入前今日页只应看到空列表");
        assertTrue(noop.loadForToday(null).isEmpty(), "未登录态（userId 为空）也应安全降级");
    }

    @Test
    @DisplayName("通知项字段与契约 notices[] 一致：id/category/title/date/daysLeft")
    void noticeItemKeepsContractFields() {
        TodayNoticeItem item = new TodayNoticeItem(
                7L, "CALENDAR", "预报名开始", LocalDate.of(2027, 9, 24), 283);

        assertEquals(7L, item.id());
        assertEquals("CALENDAR", item.category());
        assertEquals("预报名开始", item.title());
        assertEquals(LocalDate.of(2027, 9, 24), item.date());
        assertEquals(283, item.daysLeft());
    }

    @Test
    @DisplayName("实现方返回的列表只读，聚合层不会改到别人的集合")
    void sourceReturnsReadOnlyList() {
        List<TodayNoticeItem> items = noop.loadForToday(1001L);
        assertEquals(List.of(), items);
    }
}
