package com.group4.kaoyan.platform.security.param;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记"请求体里可能是 RSA 密文、解密后再校验"的字段——安全策略第 4 条。
 *
 * <p><b>解决什么问题</b>：登录密码目前是明文放在 HTTPS 请求体里。
 * 传输层有 TLS 保护，但一旦出现"抓包工具信任根证书 / 日志打印请求体 / 网关全量落日志"，
 * 明文口令就直接暴露了。加上这一层，客户端可以用服务端下发的公钥加密口令，
 * 后端只有私钥能解开，日志里看到的只是 Base64 密文。</p>
 *
 * <p><b>兼容性</b>：不带 {@code RSA:} 前缀的值视为明文，原样通过。
 * 所以前端不改也能正常登录，改了就自动升级成密文传输。</p>
 *
 * <p>用法：</p>
 * <pre>
 * public class LoginRequest {
 *     &#64;DecryptParam(maxLength = 64)
 *     private String password;
 * }
 * </pre>
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DecryptParam {

    /** 解密后允许的最小长度，0 表示不限制。 */
    int minLength() default 0;

    /** 解密后允许的最大长度，防止超长串把后续逻辑打乱。 */
    int maxLength() default 512;

    /** 是否必填（解密后为空即报 400）。 */
    boolean required() default false;
}
