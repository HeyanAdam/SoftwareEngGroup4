package com.group4.kaoyan.platform.security.db;

import com.group4.kaoyan.platform.security.crypto.EmailBlindIndex;
import com.group4.kaoyan.platform.security.crypto.FieldCipher;
import com.group4.kaoyan.platform.security.crypto.FieldCryptoKeyHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 存量邮箱"洗数据"：把 sys_user 里还没加密的明文 email 就地加密，并补上 email_hash。
 *
 * <p><b>为什么需要它</b>：V48 只加了列，SQL 里没有应用密钥，算不出 AES-GCM 密文，
 * 所以历史数据只能由应用来回填。</p>
 *
 * <p><b>为什么直接写 SQL 而不用 Mapper</b>：这里要判断"库里那一列到底是明文还是密文"，
 * 必须看到原始字符串；如果走实体 + TypeHandler，读出来已经被统一解密，就分不清了。
 * 这条特殊路径用 {@link JdbcTemplate} + 手工加解密最直接。</p>
 *
 * <p><b>幂等</b>：条件限定 {@code email_hash IS NULL OR email 不带 enc:v1: 前缀}，
 * 处理完的行自然不再命中，重复启动不会二次加密。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailEncryptionBackfill implements ApplicationRunner {

    /** 每批处理条数，避免一次性把大表读进内存。 */
    private static final int BATCH_SIZE = 500;

    /** 轮数上限：正常情况几轮就结束，这里只防"条件写错导致死循环"。 */
    private static final int MAX_ROUNDS = 100;

    private final JdbcTemplate jdbcTemplate;
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) {
        // 允许关闭：本地跑单测、或生产想手工控制洗数据时机时可置 false
        if (!environment.getProperty("kaoyan.security.email-backfill-enabled", Boolean.class, true)) {
            return;
        }
        if (FieldCryptoKeyHolder.dbKey() == null) {
            log.warn("未配置数据库加密密钥，跳过邮箱回填");
            return;
        }

        int total = 0;
        try {
            for (int round = 0; round < MAX_ROUNDS; round++) {
                // 只取需要处理的：要么没算过盲索引，要么 email 还是明文
                List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                        "SELECT id, email FROM sys_user "
                                + "WHERE email IS NOT NULL AND email <> '' "
                                + "AND (email_hash IS NULL OR email NOT LIKE 'enc:v1:%') "
                                + "LIMIT " + BATCH_SIZE);
                if (rows.isEmpty()) {
                    break;
                }
                for (Map<String, Object> row : rows) {
                    Object id = row.get("id");
                    String raw = (String) row.get("email");
                    // 历史明文原样返回；若已是密文则解密，保证结果一定是明文
                    String plain = FieldCipher.decryptIfNeeded(raw, FieldCryptoKeyHolder.requireDbKey());
                    jdbcTemplate.update(
                            "UPDATE sys_user SET email = ?, email_hash = ? WHERE id = ?",
                            FieldCipher.encryptIfNeeded(plain, FieldCryptoKeyHolder.requireDbKey()),
                            EmailBlindIndex.of(plain),
                            id);
                }
                total += rows.size();
                if (rows.size() < BATCH_SIZE) {
                    break;
                }
            }
        } catch (Exception e) {
            // 回填失败不能影响启动：接口读历史明文时 TypeHandler 是兼容的
            log.error("邮箱加密回填中断，已处理 {} 条，可下次启动重跑", total, e);
            return;
        }

        if (total > 0) {
            log.info("邮箱加密回填完成，共处理 {} 条历史数据", total);
        } else {
            log.info("邮箱加密回填：无待处理数据");
        }
    }
}
