package com.group4.kaoyan.modules.today.port;

import java.util.List;

/**
 * 今日页通知来源的跨模块 Port（契约 §5，组长手册 4.7）。
 *
 * <p>这个接口存在的唯一原因：让乙（今日页聚合）和丁（日历 / 资讯）在 D1～D2 并行，
 * 谁也不许改对方的 Service。</p>
 *
 * <h2>分工</h2>
 * <ul>
 *   <li><b>接口由组长（D1 公共底座）定义</b>，字段口径随 {@link TodayNoticeItem} 冻结；</li>
 *   <li><b>乙</b>在 {@code /today/overview} 聚合服务里注入 {@code List<TodayNoticeSource>}，
 *       把各家返回的条目合并后填进 {@code notices}，不直接依赖丁的任何内部类；</li>
 *   <li><b>丁</b>在自己的日历 / 资讯模块里实现本接口并标注 {@code @Component}，
 *       不改乙的聚合 Service；</li>
 *   <li><b>默认实现</b>是 {@link NoopTodayNoticeSource}，固定返回空列表，
 *       保证丁还没合入时今日页能正常返回 {@code notices: []} 而不是启动失败。</li>
 * </ul>
 *
 * <h2>实现约束（写实现的人必须遵守，否则会拖垮今日页）</h2>
 * <ol>
 *   <li>只读：不允许在这里写库、发消息、调外部 HTTP；</li>
 *   <li>用户隔离：只按传入的 {@code userId} 查自己的数据，禁止返回全站数据；</li>
 *   <li>数量上限：一次最多返回 5 条，按日期升序（越近越靠前），聚合层负责截断；</li>
 *   <li>不抛异常：可预期的空数据返回 {@code List.of()}；真的依赖故障时抛异常也可以，
 *       由聚合层兜住并写入 {@code degraded}（契约 §5.3），但不要返回 {@code null}；</li>
 *   <li>返回的列表只读，不要复用同一个可变集合。</li>
 * </ol>
 */
public interface TodayNoticeSource {

    /**
     * 取指定用户今日页需要的通知 / 日历项。
     *
     * @param userId 当前登录用户 ID，由 Sa-Token 登录态取得，不允许从请求体传入
     * @return 通知 / 日历项列表，无数据时返回空列表，禁止返回 {@code null}
     */
    List<TodayNoticeItem> loadForToday(Long userId);
}
