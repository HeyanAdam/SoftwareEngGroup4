package com.group4.kaoyan.modules.audit.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作审计标记。只挂在后台、知识库、文件的写接口上。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuditLog {

    /** 模块，如 admin / kb / file */
    String module();

    /** 动作，如 CREATE / UPDATE / DELETE / REINDEX */
    String action();

    /** 资源类型，如 USER / DOCUMENT / FILE */
    String resourceType() default "";

    /**
     * 是否在执行业务前采集目标行的变更前快照。
     *
     * <p>只对「按主键更新单行」的接口开启：快照写入 {@code before_json}，
     * 是「按日志恢复数据」的唯一依据。新增、删除与批量关系变更没有可回滚的单行前像，
     * 保持默认 false，避免写出一份无法恢复的假快照。</p>
     */
    boolean captureBefore() default false;
}
