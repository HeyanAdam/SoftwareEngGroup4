package com.group4.kaoyan.platform.security.db;

import com.group4.kaoyan.platform.security.crypto.FieldCipher;
import com.group4.kaoyan.platform.security.crypto.FieldCryptoKeyHolder;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * MyBatis 字符串字段的透明加解密：写库自动加密、读库自动解密。
 *
 * <p><b>为什么用 TypeHandler 而不是在 Service 里手动加解密</b>：
 * 手动加解密一旦漏掉某个写入点（比如管理员改用户邮箱、批量导入），
 * 就会有一条明文混进库里，而且很难发现。TypeHandler 挂在实体字段上，
 * 所有经过 MyBatis 的读写都必然走这条路径，不存在漏网。</p>
 *
 * <p><b>只对标注了本类的字段生效</b>，不是全局替换字符串类型，
 * 避免把普通文本（昵称、标题）也加密导致无法 LIKE 查询。</p>
 *
 * <p>使用方式（见 {@code SysUser#email}）：</p>
 * <pre>
 * &#64;TableName(value = "sys_user", autoResultMap = true)   // 必须开 autoResultMap
 * public class SysUser {
 *     &#64;TableField(typeHandler = AesGcmStringTypeHandler.class)
 *     private String email;
 * }
 * </pre>
 */
@MappedTypes(String.class)
public class AesGcmStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        // 写入：已经是密文（回填脚本重跑）就原样写，避免二次加密
        ps.setString(i, FieldCipher.encryptIfNeeded(parameter, FieldCryptoKeyHolder.requireDbKey()));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return decrypt(cs.getString(columnIndex));
    }

    /** 历史明文数据没有前缀，原样返回，保证新旧数据共存。 */
    private String decrypt(String raw) {
        if (raw == null) {
            return null;
        }
        return FieldCipher.decryptIfNeeded(raw, FieldCryptoKeyHolder.requireDbKey());
    }
}
