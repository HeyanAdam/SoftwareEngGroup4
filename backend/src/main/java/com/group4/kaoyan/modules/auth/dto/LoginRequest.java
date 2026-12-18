package com.group4.kaoyan.modules.auth.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.group4.kaoyan.platform.security.param.DecryptParam;
import lombok.Data;

/**
 * 登录请求（接口文档 3.3）。两种方式共用一个请求体：
 * <pre>
 * PASSWORD    ：account + password + captcha_key + captcha_code
 * EMAIL_CODE  ：email + verify_code
 * </pre>
 * 字段按 login_type 分支必填，因此不使用注解校验，由 AuthService 逐分支校验并返回 10000。
 */
@Data
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class LoginRequest {

    /** PASSWORD、EMAIL_CODE */
    private String loginType;

    private String account;

    /**
     * 密码：可以是明文，也可以是 {@code RSA:<Base64>} 密文（公钥见 GET /api/v1/auth/public-key）。
     * 标了 {@code @DecryptParam} 后，由 DecryptParamRequestBodyAdvice 在校验前解密并检查长度。
     * 这里不设 minLength：老账号的密码规则以业务校验为准，避免加密层把能登录的号拦掉。
     */
    @DecryptParam(maxLength = 64)
    private String password;

    private String captchaKey;

    private String captchaCode;

    private String email;

    private String verifyCode;
}
