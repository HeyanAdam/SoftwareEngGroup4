package com.group4.kaoyan.modules.today.port;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 今日页通知来源的默认实现：永远返回空列表（组长手册 4.7）。
 *
 * <p>作用有两个：</p>
 * <ol>
 *   <li>丁的日历 / 资讯模块还没合入时，乙的聚合服务注入 {@code List<TodayNoticeSource>}
 *       拿到的是一份空实现，今日页返回 {@code notices: []}，不会因为缺 Bean 启动失败；</li>
 *   <li>给「合法的空数据」和「没实现」一个统一表现，前端按空态展示，不用区分环境。</li>
 * </ol>
 *
 * <p>排序设为最低优先级：真实实现（丁）默认排在前面，聚合层按顺序合并即可。</p>
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class NoopTodayNoticeSource implements TodayNoticeSource {

    @Override
    public List<TodayNoticeItem> loadForToday(Long userId) {
        return List.of();
    }
}
