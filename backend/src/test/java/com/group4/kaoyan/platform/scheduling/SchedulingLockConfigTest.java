package com.group4.kaoyan.platform.scheduling;

import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulingLockConfigTest {

    @Test
    void twoProvidersCannotAcquireSameNamedLock() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:shedlock;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP TABLE IF EXISTS shedlock");
        jdbc.execute("CREATE TABLE shedlock ("
                + "name VARCHAR(64) PRIMARY KEY, "
                + "lock_until TIMESTAMP(3) NOT NULL, "
                + "locked_at TIMESTAMP(3) NOT NULL, "
                + "locked_by VARCHAR(255) NOT NULL)");

        LockProvider firstInstance = provider(dataSource, "instance-1");
        LockProvider secondInstance = provider(dataSource, "instance-2");
        LockConfiguration configuration = new LockConfiguration(
                Instant.now(),
                "shared-job",
                Duration.ofMinutes(1),
                Duration.ZERO);

        Optional<SimpleLock> first = firstInstance.lock(configuration);
        Optional<SimpleLock> blocked = secondInstance.lock(configuration);
        assertTrue(first.isPresent());
        assertFalse(blocked.isPresent());

        first.orElseThrow().unlock();
        Optional<SimpleLock> afterUnlock = secondInstance.lock(configuration);
        assertTrue(afterUnlock.isPresent());
        afterUnlock.orElseThrow().unlock();
    }

    private static LockProvider provider(JdbcDataSource dataSource, String instanceName) {
        return new JdbcTemplateLockProvider(
                JdbcTemplateLockProvider.Configuration.builder()
                        .withJdbcTemplate(new JdbcTemplate(dataSource))
                        .withLockedByValue(instanceName)
                        .usingDbTime()
                        .build());
    }
}
