package com.group4.kaoyan.platform.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SQL 注入回归检查（安全策略第 5 条）。
 *
 * <p><b>原理</b>：MyBatis 里 {@code #{}} 会编译成 JDBC 预编译占位符 {@code ?}，
 * 参数永远不被当成 SQL 语法；{@code ${}} 是字符串直接拼接，是注入的唯一入口。
 * 所以只要保证"所有 Mapper XML 里没有 {@code ${}}"，就不存在 SQL 注入的可能。</p>
 *
 * <p>做成测试而不是靠人 review：以后有人为了做动态表名/排序写了 {@code ${}}，
 * 这条用例会直接红，比写在文档里"请注意"有效得多。</p>
 */
class MapperInjectionTest {

    /** 允许出现 ${} 的唯一例外：日志配置不属于 SQL。 */
    private static final List<String> ALLOWED_FILES = List.of();

    @Test
    void 所有MapperXML都不得使用字符串拼接() throws IOException {
        Path mapperDir = Path.of("src/main/resources/mapper");
        assertTrue(Files.isDirectory(mapperDir), "找不到 mapper 目录：" + mapperDir.toAbsolutePath());

        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(mapperDir)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".xml"))
                    .toList()) {
                if (ALLOWED_FILES.contains(file.getFileName().toString())) {
                    continue;
                }
                String content = Files.readString(file, StandardCharsets.UTF_8);
                if (content.contains("${")) {
                    // 打印文件名而不是贴整段 SQL，报错信息保持可读
                    violations.add(file.getFileName().toString());
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "以下 Mapper XML 使用了 ${} 拼接，存在 SQL 注入风险，请改为 #{}：" + violations);
    }
}
