package com.group4.kaoyan.common.security;

import java.util.List;
import java.util.Optional;

import static com.group4.kaoyan.common.security.PermissionConstants.*;

/**
 * 内置角色定义（角色权限矩阵的代码版本）。
 *
 * <p>系统精简为两个内置角色：{@link #SYSTEM_ADMIN} 系统管理员、{@link #STUDENT} 学生。
 * 早期版本里的内容运营（CONTENT_OPERATOR）、数据审计员（DATA_AUDITOR）已不再作为内置角色，
 * 其权限本就由系统管理员全权持有；如确需细粒度角色，可在后台自定义角色并按需授权。</p>
 *
 * <table border="1">
 *   <tr><th>角色码</th><th>中文名</th><th>数据范围</th><th>默认授权口径</th></tr>
 *   <tr><td>SYSTEM_ADMIN</td><td>系统管理员</td><td>ALL</td><td>首次创建时授予全部权限码；之后由后台自由增删</td></tr>
 *   <tr><td>STUDENT</td><td>学生</td><td>SELF</td><td>问答、本人文件与学习计划等学生侧权限</td></tr>
 * </table>
 *
 * <p><b>系统管理员不再是「锁死的全权角色」</b>：早前版本每次启动都把全部权限码补回 SYSTEM_ADMIN，
 * 后台取消勾选重启后又会全选回来，等于改不动。现在只在角色首次创建时授予全部权限码，
 * 之后 {@code sys_role_permission} 就是唯一事实来源，后台勾选什么就是什么；
 * 代价是新增权限码上线后需要管理员自己去后台勾选（这是「可改」的必然结果）。</p>
 *
 * <p>2026-12 D1 公共底座：按《契约_今日页与三条业务线_V1.0》§8 追加今日页与三条业务线
 * 的学生侧权限（today / knowledge-state / mock / interview / school / notice），
 * 数据库侧由 {@code V35__today_module_permissions.sql} 给已存在的 STUDENT 角色补授权，
 * 两处必须同时改，否则新库和老库的学生看到的页面会不一致。</p>
 */
public final class RoleConstants {

    private RoleConstants() {
    }

    /** 系统管理员：内置角色，首次创建即全量授权，之后授权可增可减（保持 admin:role:update）。 */
    public static final String SYSTEM_ADMIN = "SYSTEM_ADMIN";

    /** 学生：注册默认角色。 */
    public static final String STUDENT = "STUDENT";

    /** 历史角色码：V6 已迁移为 SYSTEM_ADMIN 并删除，仅用于旧库兼容迁移。 */
    public static final String LEGACY_ADMIN = "ADMIN";

    /**
     * 角色元数据。
     *
     * @param code              角色码（存 sys_role.role_code）
     * @param name              中文名称
     * @param description       说明
     * @param defaultPermissions 角色首次创建时写入的默认权限（已存在的角色不再干预）
     * @param defaultDataScope  默认数据范围，供 DataScopeService 按角色码映射
     */
    public record RoleDef(String code,
                          String name,
                          String description,
                          List<String> defaultPermissions,
                          DataScope defaultDataScope) {
    }

    /**
     * 内置角色矩阵。
     *
     * <p>STUDENT 给 {@code chat:send} 与 4 条 {@code file:*}：接口文档第 10 章把上传/下载/删除文件
     * 定义为学生可用功能（10.1 权限列为 file:upload / file:view / file:download / file:delete），
     * 归属范围仍由 DataScope SELF 与 FileService 的 userId 校验兜住，学生只能动自己的文件。
     * 知识库原文与向量不给学生（文档 11.5 规定普通学生不得直接浏览知识库原文、切片与向量）。</p>
     */
    public static final List<RoleDef> BUILTIN_ROLES = List.of(
            new RoleDef(SYSTEM_ADMIN, "系统管理员",
                    "默认拥有全部系统权限，可在后台按需增删",
                    ALL_CODES, DataScope.ALL),

            new RoleDef(STUDENT, "学生",
                    "默认注册角色，可问答、可管理本人文件、可查看学习计划与推荐",
                    List.of(CHAT_SEND, FILE_VIEW, FILE_UPLOAD, FILE_DOWNLOAD, FILE_DELETE,
                            STUDY_PLAN_VIEW, STUDY_PLAN_CREATE, STUDY_PLAN_UPDATE, STUDY_TASK_UPDATE,
                            RECOMMENDATION_VIEW, RECOMMENDATION_UPDATE, NOTIFICATION_VIEW, NOTIFICATION_UPDATE,
                            TODAY_VIEW, KNOWLEDGE_STATE_VIEW,
                            MOCK_VIEW, MOCK_CREATE, INTERVIEW_VIEW, INTERVIEW_CREATE,
                            SCHOOL_VIEW, NOTICE_VIEW),
                    DataScope.SELF)
    );

    /** 按角色码查内置角色定义。 */
    public static Optional<RoleDef> find(String roleCode) {
        return BUILTIN_ROLES.stream()
                .filter(def -> def.code().equals(roleCode))
                .findFirst();
    }

    /** 是否为内置角色（后台不允许删除内置角色）。 */
    public static boolean isBuiltin(String roleCode) {
        return find(roleCode).isPresent();
    }

    /** 角色默认数据范围；未知角色降级为 SELF。 */
    public static DataScope defaultDataScopeOf(String roleCode) {
        return find(roleCode).map(RoleDef::defaultDataScope).orElse(DataScope.SELF);
    }
}
