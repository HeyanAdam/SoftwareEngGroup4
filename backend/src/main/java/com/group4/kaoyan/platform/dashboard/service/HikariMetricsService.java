package com.group4.kaoyan.platform.dashboard.service;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * HikariCP 连接池快照，供自研大屏展示；不暴露 JDBC URL、用户名或密码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HikariMetricsService {

    private final ObjectProvider<HikariDataSource> dataSourceProvider;

    public record HikariMetrics(boolean available,
                                int active,
                                int idle,
                                int total,
                                int max,
                                int waiting) {

        public static HikariMetrics down() {
            return new HikariMetrics(false, 0, 0, 0, 0, 0);
        }
    }

    public HikariMetrics probe() {
        HikariDataSource dataSource = dataSourceProvider.getIfAvailable();
        HikariPoolMXBean pool = dataSource == null ? null : dataSource.getHikariPoolMXBean();
        if (pool == null) {
            return HikariMetrics.down();
        }
        try {
            return new HikariMetrics(
                    true,
                    Math.max(0, pool.getActiveConnections()),
                    Math.max(0, pool.getIdleConnections()),
                    Math.max(0, pool.getTotalConnections()),
                    Math.max(0, dataSource.getMaximumPoolSize()),
                    Math.max(0, pool.getThreadsAwaitingConnection()));
        } catch (Exception e) {
            log.warn("HikariCP 指标读取失败：{}", e.getMessage());
            return HikariMetrics.down();
        }
    }
}
