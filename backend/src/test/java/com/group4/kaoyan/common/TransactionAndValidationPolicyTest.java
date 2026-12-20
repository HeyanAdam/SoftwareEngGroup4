package com.group4.kaoyan.common;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 防止回滚策略和请求体校验再次退化为“只有默认行为”。 */
class TransactionAndValidationPolicyTest {

    private static final Path JAVA_ROOT = Path.of("src/main/java");
    private static final Pattern TRANSACTIONAL = Pattern.compile("^\\s*@Transactional\\b");

    @Test
    void everyWriteTransactionDeclaresRollbackForException() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles()) {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (!TRANSACTIONAL.matcher(line).find()) {
                    continue;
                }
                if (line.contains("readOnly = true")) {
                    assertTrue(line.contains("@Transactional(readOnly = true)"),
                            "只读事务应使用最小声明：" + file + ":" + (i + 1));
                    continue;
                }
                if (!line.contains("rollbackFor = Exception.class")) {
                    violations.add(file + ":" + (i + 1) + " " + line.trim());
                }
            }
        }
        assertTrue(violations.isEmpty(), "写事务缺少 rollbackFor: " + violations);
    }

    @Test
    void everyObjectRequestBodyIsTriggeredByValid() throws IOException {
        List<String> violations = new ArrayList<>();
        int validCount = 0;
        for (Path file : javaFiles()) {
            for (String line : Files.readAllLines(file)) {
                if (line.contains("@Valid @RequestBody")) {
                    validCount++;
                }
                if (!line.contains("@RequestBody")) {
                    continue;
                }
                if (line.contains("@Valid @RequestBody")) {
                    continue;
                }
                // 文档注释、行注释和两个原始文本导入接口不走 DTO/Bean Validation。
                String trimmed = line.trim();
                if (trimmed.startsWith("*") || trimmed.startsWith("//")
                        || line.contains("@RequestBody String body")) {
                    continue;
                }
                violations.add(file + " " + line.trim());
            }
        }
        assertTrue(violations.isEmpty(), "请求体缺少 @Valid: " + violations);
        assertTrue(validCount >= 50, "请求体校验覆盖异常偏少，仅发现 " + validCount + " 处");
        assertFalse(validCount == 0);
    }

    private static List<Path> javaFiles() throws IOException {
        try (Stream<Path> paths = Files.walk(JAVA_ROOT)) {
            return paths.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }
}
