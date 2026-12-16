package com.group4.kaoyan.modules.school.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 择校模块启动初始化（幂等，失败只记日志不阻塞启动）。
 *
 * <ol>
 *   <li><b>回填 student_demo 的目标院校</b>：V36 在 V32 之后才创建这条目标记录，
 *       迁移 SQL 里的回填命中不到，所以启动后再按同一条件补一次；
 *       只更新已有的那一条（user_id + exam_year 唯一），不新建第二条。</li>
 *   <li><b>院校文档增量入 ES</b>：复用 material 索引，docType=school。
 *       ES 没启动时 {@link SchoolSearchIndexService#indexAll()} 返回 0，不影响启动。</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchoolDemoDataInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final SchoolSearchIndexService searchIndexService;

    @Override
    public void run(ApplicationArguments args) {
        backfillTargetSchool();
        try {
            int indexed = searchIndexService.indexAll();
            if (indexed > 0) {
                log.info("院校搜索文档已就绪，共 {} 条", indexed);
            }
        } catch (Exception e) {
            log.warn("院校索引初始化跳过：{}", e.getMessage());
        }
    }

    private void backfillTargetSchool() {
        try {
            int updated = jdbcTemplate.update(
                    "UPDATE user_study_goal g "
                            + "JOIN sys_user u ON u.id = g.user_id AND u.username = 'student_demo' "
                            + "JOIN school s ON s.name = '电子科技大学' "
                            + "SET g.target_school_id = s.id, g.target_school_name = s.name, "
                            + "    g.target_major = COALESCE(g.target_major, '计算机科学与技术'), "
                            + "    g.update_time = NOW() "
                            + "WHERE g.target_school_id IS NULL AND g.deleted = 0");
            if (updated > 0) {
                log.info("已回填 student_demo 的目标院校，共 {} 条", updated);
            }
        } catch (Exception e) {
            log.warn("目标院校回填跳过：{}", e.getMessage());
        }
    }
}
