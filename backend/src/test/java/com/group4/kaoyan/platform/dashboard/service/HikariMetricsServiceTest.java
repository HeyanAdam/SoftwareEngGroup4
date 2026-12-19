package com.group4.kaoyan.platform.dashboard.service;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HikariMetricsServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void readsHikariPoolCountersWithoutLeakingConnectionDetails() {
        ObjectProvider<HikariDataSource> provider = mock(ObjectProvider.class);
        HikariDataSource dataSource = mock(HikariDataSource.class);
        HikariPoolMXBean pool = mock(HikariPoolMXBean.class);
        when(provider.getIfAvailable()).thenReturn(dataSource);
        when(dataSource.getHikariPoolMXBean()).thenReturn(pool);
        when(dataSource.getMaximumPoolSize()).thenReturn(10);
        when(pool.getActiveConnections()).thenReturn(3);
        when(pool.getIdleConnections()).thenReturn(7);
        when(pool.getTotalConnections()).thenReturn(10);
        when(pool.getThreadsAwaitingConnection()).thenReturn(1);

        HikariMetricsService.HikariMetrics metrics =
                new HikariMetricsService(provider).probe();

        assertTrue(metrics.available());
        assertEquals(3, metrics.active());
        assertEquals(7, metrics.idle());
        assertEquals(10, metrics.total());
        assertEquals(10, metrics.max());
        assertEquals(1, metrics.waiting());
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingPoolDegradesToSafeZeros() {
        ObjectProvider<HikariDataSource> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        HikariMetricsService.HikariMetrics metrics =
                new HikariMetricsService(provider).probe();

        assertFalse(metrics.available());
        assertEquals(0, metrics.total());
    }
}
