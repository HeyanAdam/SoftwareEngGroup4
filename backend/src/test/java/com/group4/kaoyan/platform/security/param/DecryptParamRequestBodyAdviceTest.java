package com.group4.kaoyan.platform.security.param;

import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 注解解密 + 解密后校验的单测（安全策略第 4 条）。
 */
class DecryptParamRequestBodyAdviceTest {

    /** 测试用请求体：一个加密字段、一个超长限制字段、一个必填字段。 */
    static class DemoRequest {
        @DecryptParam(maxLength = 20)
        private String password;

        @DecryptParam(maxLength = 5)
        private String nickname;

        @DecryptParam(required = true)
        private String captcha;

        String password() {
            return password;
        }

        void setPassword(String password) {
            this.password = password;
        }

        void setNickname(String nickname) {
            this.nickname = nickname;
        }

        void setCaptcha(String captcha) {
            this.captcha = captcha;
        }
    }

    private static DecryptParamRequestBodyAdvice newAdvice(RsaParamCipher cipher) {
        return new DecryptParamRequestBodyAdvice(cipher);
    }

    private static RsaParamCipher newCipher() {
        RsaParamCipher cipher = new RsaParamCipher(new com.group4.kaoyan.platform.security.crypto.EnvironmentSecretProvider(new MockEnvironment()));
        cipher.init();
        return cipher;
    }

    private static String encrypt(String plain, RsaParamCipher cipher) throws Exception {
        PublicKey key = KeyFactory.getInstance("RSA").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(cipher.publicKeyBase64())));
        Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        rsa.init(Cipher.ENCRYPT_MODE, key);
        return RsaParamCipher.PREFIX
                + Base64.getEncoder().encodeToString(rsa.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void 密文被解密并写回对象() throws Exception {
        RsaParamCipher cipher = newCipher();
        DemoRequest body = new DemoRequest();
        body.setPassword(encrypt("student123", cipher));
        body.setCaptcha("1234");

        newAdvice(cipher).afterBodyRead(body, null, null, (java.lang.reflect.Type) null, null);

        assertEquals("student123", body.password(), "后续 Bean Validation 与业务层必须拿到明文");
    }

    @Test
    void 解密后超长要拒绝() throws Exception {
        RsaParamCipher cipher = newCipher();
        DemoRequest body = new DemoRequest();
        body.setNickname(encrypt("这条昵称明显超过五个字", cipher));
        body.setCaptcha("1234");

        BizException error = assertThrows(BizException.class,
                () -> newAdvice(cipher).afterBodyRead(body, null, null, (java.lang.reflect.Type) null, null));
        assertEquals(400, error.getCode());
    }

    @Test
    void 必填字段为空要拒绝() {
        RsaParamCipher cipher = newCipher();
        DemoRequest body = new DemoRequest();
        body.setPassword("student123");
        // 故意不设置 captcha

        BizException error = assertThrows(BizException.class,
                () -> newAdvice(cipher).afterBodyRead(body, null, null, (java.lang.reflect.Type) null, null));
        assertEquals(400, error.getCode());
    }

    @Test
    void 明文请求体不受影响() {
        RsaParamCipher cipher = newCipher();
        DemoRequest body = new DemoRequest();
        body.setPassword("student123");
        body.setCaptcha("1234");

        newAdvice(cipher).afterBodyRead(body, null, null, (java.lang.reflect.Type) null, null);

        assertEquals("student123", body.password());
    }

    @Test
    void 空请求体直接返回() {
        RsaParamCipher cipher = newCipher();

        assertEquals(null, newAdvice(cipher).afterBodyRead(null, null, null, (java.lang.reflect.Type) null, null));
    }
}
