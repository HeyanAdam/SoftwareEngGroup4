package com.group4.kaoyan.platform.security.db;

import com.group4.kaoyan.platform.security.TestKeyBootstrap;
import com.group4.kaoyan.platform.security.crypto.FieldCipher;
import com.group4.kaoyan.platform.security.crypto.FieldCryptoKeyHolder;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TypeHandler 单测（安全策略第 2 条）：验证"写库自动加密、读库自动解密"真的生效。
 *
 * <p>这个测试的价值在于防止一个隐蔽的回退：有人把实体上的
 * {@code autoResultMap = true} 或 {@code @TableField(typeHandler=...)} 删了，
 * 代码照样编译、接口照样能跑，只是库里又变回明文。</p>
 */
class AesGcmStringTypeHandlerTest {

    @BeforeAll
    static void setUp() {
        TestKeyBootstrap.init();
    }

    @Test
    void 写入时自动加密() throws Exception {
        PreparedStatement ps = mock(PreparedStatement.class);

        new AesGcmStringTypeHandler().setNonNullParameter(ps, 1, "Student@Example.com", JdbcType.VARCHAR);

        // 抓真实写入值，断言是密文而不是明文
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(ps).setString(eq(1), captor.capture());
        String written = captor.getValue();

        assertTrue(written.startsWith(FieldCipher.PREFIX), "入库值必须是 enc:v1: 开头的密文");
        assertEquals("Student@Example.com",
                FieldCipher.decryptIfNeeded(written, FieldCryptoKeyHolder.requireDbKey()));
    }

    @Test
    void 读取密文时自动解密() throws Exception {
        String cipher = FieldCipher.encryptIfNeeded("student@example.com", FieldCryptoKeyHolder.requireDbKey());
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("email")).thenReturn(cipher);

        assertEquals("student@example.com", new AesGcmStringTypeHandler().getNullableResult(rs, "email"));
    }

    @Test
    void 读取历史明文时原样返回() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(anyString())).thenReturn("legacy@example.com");

        assertEquals("legacy@example.com", new AesGcmStringTypeHandler().getNullableResult(rs, "email"));
    }

    @Test
    void 读取null不报错() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("email")).thenReturn(null);

        assertNull(new AesGcmStringTypeHandler().getNullableResult(rs, "email"));
    }
}
