package com.group4.kaoyan.platform.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 防止并行开发合并后出现重复的 Flyway 版本。
 *
 * <p>Spring 容器启动前 Flyway 会校验迁移版本；如果同版本存在两个脚本，应用会直接启动失败。
 * 这里复用 Flyway 自己的版本解析规则，提前在单元测试阶段暴露冲突。</p>
 */
class FlywayMigrationVersionTest {

    @Test
    void migrationVersionsMustBeUnique() throws IOException {
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:db/migration/V*__*.sql");
        assertTrue(resources.length > 0, "未找到 Flyway 版本化迁移脚本");

        Map<MigrationVersion, List<String>> versions = new HashMap<>();
        for (Resource resource : resources) {
            String filename = resource.getFilename();
            if (filename == null) {
                continue;
            }
            int separator = filename.indexOf("__");
            assertTrue(separator > 1, "非法 Flyway 迁移文件名: " + filename);

            String versionText = filename.substring(1, separator).replace('_', '.');
            MigrationVersion version = MigrationVersion.fromVersion(versionText);
            versions.computeIfAbsent(version, ignored -> new ArrayList<>()).add(filename);
        }

        List<String> conflicts = versions.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> entry.getKey() + " -> " + entry.getValue().stream().sorted()
                        .collect(Collectors.joining(", ")))
                .sorted()
                .toList();

        assertTrue(conflicts.isEmpty(),
                "Flyway 迁移版本必须唯一，发现重复版本: " + String.join("; ", conflicts));
    }
}
