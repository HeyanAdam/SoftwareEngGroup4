package com.group4.kaoyan.platform.security.param;

import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 参数 RSA 解密单测（安全策略第 4 条）。
 *
 * <p>覆盖三种现实情况：前端用 JSEncrypt（PKCS#1）、前端用 WebCrypto（OAEP）、
 * 前端根本没改（明文）。三种都必须能登录，否则一上加密就把现有用户挡在门外。</p>
 */
class RsaParamCipherTest {

    /** 未配置密钥时启动生成临时密钥对，模拟本地/答辩环境。 */
    private static RsaParamCipher newCipher() {
        RsaParamCipher cipher = new RsaParamCipher(new com.group4.kaoyan.platform.security.crypto.EnvironmentSecretProvider(new MockEnvironment()));
        cipher.init();
        return cipher;
    }

    private static PublicKey publicKeyOf(RsaParamCipher cipher) throws Exception {
        String base64 = cipher.publicKeyBase64();
        assertNotNull(base64, "启动后必须能拿到公钥");
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    private static String encryptPkcs1(String plain, PublicKey key) throws Exception {
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        return RsaParamCipher.PREFIX
                + Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    }

    private static String encryptOaep(String plain, PublicKey key) throws Exception {
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        OAEPParameterSpec spec = new OAEPParameterSpec("SHA-256", "MGF1",
                new MGF1ParameterSpec("SHA-256"), PSource.PSpecified.DEFAULT);
        cipher.init(Cipher.ENCRYPT_MODE, key, spec);
        return RsaParamCipher.PREFIX
                + Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void 能解开PKCS1密文_兼容JSEncrypt() throws Exception {
        RsaParamCipher cipher = newCipher();
        String encrypted = encryptPkcs1("student123", publicKeyOf(cipher));

        assertFalse(encrypted.contains("student123"), "密文里不能出现明文口令");
        assertEquals("student123", cipher.decryptIfEncrypted(encrypted));
    }

    @Test
    void 能解开OAEP密文_兼容WebCrypto() throws Exception {
        RsaParamCipher cipher = newCipher();
        String encrypted = encryptOaep("Admin@123456", publicKeyOf(cipher));

        assertEquals("Admin@123456", cipher.decryptIfEncrypted(encrypted));
    }

    @Test
    void 明文原样返回_前端不改也能用() {
        RsaParamCipher cipher = newCipher();

        assertEquals("student123", cipher.decryptIfEncrypted("student123"));
        assertEquals("", cipher.decryptIfEncrypted(""));
        assertEquals(null, cipher.decryptIfEncrypted(null));
    }

    @Test
    void 密文被篡改要拒绝而不是静默失败() {
        RsaParamCipher cipher = newCipher();
        // 前缀对但内容不是 Base64 解出来的合法密文
        String broken = RsaParamCipher.PREFIX + "YWJjZGVm";

        assertThrows(BizException.class, () -> cipher.decryptIfEncrypted(broken));
    }

    @Test
    void 非法Base64报参数错误() {
        RsaParamCipher cipher = newCipher();

        BizException error = assertThrows(BizException.class,
                () -> cipher.decryptIfEncrypted(RsaParamCipher.PREFIX + "!!!not-base64!!!"));
        assertEquals(400, error.getCode());
    }

    @Test
    void 公钥可下发且非空() {
        RsaParamCipher cipher = newCipher();

        assertTrue(cipher.available());
        assertTrue(cipher.publicKeyBase64().length() > 100, "2048 位 RSA 公钥 Base64 应远长于 100 字符");
    }
}
