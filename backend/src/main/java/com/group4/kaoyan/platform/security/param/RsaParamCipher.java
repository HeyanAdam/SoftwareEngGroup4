package com.group4.kaoyan.platform.security.param;

import com.group4.kaoyan.common.BizException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import com.group4.kaoyan.platform.security.crypto.SecretProvider;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 接口参数的 RSA 解密（安全策略第 4 条）。
 *
 * <p><b>两种填充都支持</b>：前端常用 JSEncrypt 默认是 PKCS#1 v1.5，
 * 而新一点的 WebCrypto 会用 OAEP。这里先按 OAEP(SHA-256) 试，失败再按 PKCS#1 试，
 * 前端换库不用改后端。优先 OAEP 是因为它对选择密文攻击更安全。</p>
 *
 * <p><b>密钥来源</b>：{@code kaoyan.security.rsa-private-key} /
 * {@code kaoyan.security.rsa-public-key}（Base64 的 PKCS#8 / X.509）。
 * 生产必须由环境变量注入；没配置时启动生成一对临时密钥并打印公钥，
 * 便于本地/答辩演示，重启即失效（服务端旧密文解不开，客户端需重新取公钥）。</p>
 */
@Slf4j
@Component
public class RsaParamCipher {

    /** 密文前缀：只有带前缀的值才会尝试解密，明文原样通过。 */
    public static final String PREFIX = "RSA:";

    private static final String OAEP_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final String PKCS1_TRANSFORMATION = "RSA/ECB/PKCS1Padding";

    private final SecretProvider secretProvider;

    private volatile PrivateKey privateKey;
    private volatile PublicKey publicKey;

    public RsaParamCipher(SecretProvider secretProvider) {
        this.secretProvider = secretProvider;
    }

    /** public 仅为让单测能手工初始化（生产由 Spring 调用）。 */
    @PostConstruct
    public void init() {
        String privateBase64 = secretProvider.get("kaoyan.security.rsa-private-key");
        String publicBase64 = secretProvider.get("kaoyan.security.rsa-public-key");
        if (privateBase64 == null) {
            privateBase64 = "";
        }
        if (publicBase64 == null) {
            publicBase64 = "";
        }
        try {
            if (!privateBase64.isBlank()) {
                KeyFactory factory = KeyFactory.getInstance("RSA");
                privateKey = factory.generatePrivate(
                        new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateBase64.trim())));
                publicKey = !publicBase64.isBlank()
                        ? factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicBase64.trim())))
                        : null;
                log.info("接口参数 RSA 解密已启用（密钥来自配置）");
            } else {
                // 说明：临时密钥只适合本地演示，生产必须配置固定密钥，
                // 否则多实例部署时 A 实例的公钥在 B 实例上解不开。
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                KeyPair pair = generator.generateKeyPair();
                privateKey = pair.getPrivate();
                publicKey = pair.getPublic();
                log.warn("未配置 RSA 密钥，已生成临时密钥（仅限本地演示）。公钥：{}", publicKeyBase64());
            }
        } catch (Exception e) {
            // 不阻断启动：字段解密是增强能力，配置错误时宁可退化为"只接受明文"
            log.error("RSA 密钥初始化失败，接口参数解密不可用：{}", e.getMessage());
        }
    }

    /** 公钥（Base64 X.509），下发给前端用于加密。 */
    public String publicKeyBase64() {
        PublicKey key = publicKey;
        return key == null ? null : Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public boolean available() {
        return privateKey != null;
    }

    /**
     * 是密文就解密，是明文就原样返回。
     *
     * @throws BizException 参数解密失败（不回显具体原因，避免给攻击者做 oracle）
     */
    public String decryptIfEncrypted(String raw) {
        if (raw == null || raw.isEmpty() || !raw.startsWith(PREFIX)) {
            return raw;
        }
        PrivateKey key = privateKey;
        if (key == null) {
            throw new BizException(400, "服务端未启用参数加密，请使用明文提交");
        }
        byte[] cipherBytes;
        try {
            cipherBytes = Base64.getDecoder().decode(raw.substring(PREFIX.length()).trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(400, "参数密文格式不正确");
        }

        // 先 OAEP 再 PKCS#1：兼容新老前端库
        RuntimeException oaepError = null;
        try {
            return doDecrypt(cipherBytes, key, OAEP_TRANSFORMATION, oaepSpec());
        } catch (RuntimeException e) {
            oaepError = e;
        }
        try {
            return doDecrypt(cipherBytes, key, PKCS1_TRANSFORMATION, null);
        } catch (RuntimeException e) {
            log.warn("参数解密失败，OAEP={}，PKCS1={}", oaepError.getMessage(), e.getMessage());
            throw new BizException(400, "参数解密失败，请刷新页面重新获取公钥");
        }
    }

    private OAEPParameterSpec oaepSpec() {
        // 显式指定 MGF1 用 SHA-256，否则部分 JCE 实现默认 SHA-1，和前端对不上
        return new OAEPParameterSpec("SHA-256", "MGF1", new MGF1ParameterSpec("SHA-256"),
                PSource.PSpecified.DEFAULT);
    }

    private String doDecrypt(byte[] cipherBytes, PrivateKey key, String transformation, OAEPParameterSpec spec) {
        try {
            Cipher cipher = Cipher.getInstance(transformation);
            if (spec == null) {
                cipher.init(Cipher.DECRYPT_MODE, key);
            } else {
                cipher.init(Cipher.DECRYPT_MODE, key, spec);
            }
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
