package com.group4.kaoyan.platform.security.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口级限流（安全策略第 5 条的补充，替代"上 WAF/网关"）。
 *
 * <p><b>为什么应用层也要限流</b>：网关/WAF 是运维侧的事，课程项目没有；
 * 但"上传大文件"、"发起 AI 对话"这类接口单次成本很高，被人循环调用就能把
 * MinIO 容量、LLM 额度、线程池打满——这属于资源耗尽型攻击，和注入一样要防。</p>
 *
 * <p>用在"贵接口"上，不要全站乱贴：登录/验证码已有专门的防爆破（带锁定），
 * 不需要重复。默认按用户计数，未登录按 IP。</p>
 *
 * <p>用法：</p>
 * <pre>
 * &#64;RateLimit(key = "file-upload", limit = 20, windowSeconds = 60)
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {

    /** 业务键；留空时用"类名.方法名"，同一接口的计数才不会串。 */
    String key() default "";

    /** 窗口内允许的次数。 */
    int limit() default 30;

    /** 窗口长度（秒）。 */
    int windowSeconds() default 60;

    /** 是否按登录用户计数；false 时按客户端 IP（用于未登录接口）。 */
    boolean perUser() default true;

    /** 超限提示语。 */
    String message() default "操作过于频繁，请稍后再试";
}
