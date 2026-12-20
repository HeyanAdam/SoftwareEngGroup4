package com.group4.kaoyan.platform.security.crypto;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * 配置加密的命令行小工具，用于生成密钥和把明文配置转成 {@code ENC(...)}。
 *
 * <p>放在 main 目录是有意的：运维/组长拿到 jar 就能自己加密，
 * 不需要把明文发给你代劳（也就不会在聊天记录里泄露）。</p>
 *
 * <p>用法（在 backend 目录下）：</p>
 * <pre>
 * # 1. 生成一把 32 字节密钥（第一次部署时做一次，结果写进环境变量，不要提交仓库）
 * java -cp target/kaoyan-backend-1.0.0.jar com.group4.kaoyan.platform.security.crypto.ConfigCipherCli gen-key
 *
 * # 2. 把明文配置加密（<key> 用上一步的输出）
 * java -cp target/kaoyan-backend-1.0.0.jar com.group4.kaoyan.platform.security.crypto.ConfigCipherCli encrypt <key> "真实密码"
 *
 * # 3. 把输出整段粘到 application.yml，替换原来的明文，例如
 * #    password: ENC(xxxxx)
 * </pre>
 */
public final class ConfigCipherCli {

    private ConfigCipherCli() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            usage();
            return;
        }
        switch (args[0]) {
            case "gen-key" -> {
                byte[] key = new byte[SecretKeys.KEY_BYTES];
                new SecureRandom().nextBytes(key);
                System.out.println(Base64.getEncoder().encodeToString(key));
                System.out.println("# 把上面这行设为环境变量 KAOYAN_CONFIG_KEY（或写入 deploy/.env），不要提交到仓库");
            }
            case "encrypt" -> {
                if (args.length < 3) {
                    usage();
                    return;
                }
                byte[] key = SecretKeys.decodeOrNull("命令行参数", args[1]);
                if (key == null) {
                    System.out.println("密钥不能为空");
                    return;
                }
                System.out.println(ConfigCipher.encryptToEnc(args[2], key));
            }
            case "decrypt" -> {
                if (args.length < 3) {
                    usage();
                    return;
                }
                byte[] key = SecretKeys.decodeOrNull("命令行参数", args[1]);
                System.out.println(ConfigCipher.decryptIfNeeded(args[2], key));
            }
            default -> usage();
        }
    }

    private static void usage() {
        System.out.println("""
                用法：
                  ConfigCipherCli gen-key                       生成 32 字节 Base64 密钥
                  ConfigCipherCli encrypt <key> <明文>           输出 ENC(...) 密文
                  ConfigCipherCli decrypt <key> <ENC(...)>      还原明文（排障用）
                """);
    }
}
