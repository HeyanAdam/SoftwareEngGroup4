package com.group4.kaoyan.modules.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.group4.kaoyan.platform.security.db.AesGcmStringTypeHandler;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户表实体。
 *
 * <p><b>autoResultMap = true 是必须的</b>：MyBatis-Plus 只有在开启这个开关时，
 * 才会在查询结果映射里带上字段上声明的 {@link TableField#typeHandler()}，
 * 否则查出来的是密文。</p>
 */
@Data
@TableName(value = "sys_user", autoResultMap = true)
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    /** BCrypt 哈希，永不返回给前端 */
    @JsonIgnore
    private String passwordHash;

    private String nickname;

    /**
     * 邮箱：库内存 AES-256-GCM 密文（{@code enc:v1:...}），读写由 TypeHandler 透明加解密。
     *
     * <p>历史明文数据读取时原样返回，写入时自动加密，所以不需要停机洗数据。</p>
     */
    @TableField(typeHandler = AesGcmStringTypeHandler.class)
    private String email;

    /**
     * 邮箱盲索引：HMAC-SHA256(小写邮箱)，用于加密后仍能按邮箱等值查询。
     * 只在比对时使用，不对外返回。
     */
    @JsonIgnore
    private String emailHash;

    private String avatar;

    /** 1 正常 0 禁用 */
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
