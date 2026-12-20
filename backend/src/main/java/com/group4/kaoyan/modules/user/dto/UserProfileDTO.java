package com.group4.kaoyan.modules.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 画像读写参数（对齐《接口设计文档 V1.1 适配版》4.2 节 PUT /api/v1/user/profile）。
 *
 * <p>{@code nickname / email / avatarUrl} 属于账号字段（sys_user），由同一个接口一并更新；
 * 其余字段写入 user_profile。{@code weakPoints / profile} 用 Object 承接，前端可传数组或对象。</p>
 */
public record UserProfileDTO(
        @Min(value = 0, message = "性别取值不合法")
        @Max(value = 2, message = "性别取值不合法")
        Integer gender,
        @Size(max = 100, message = "专业名称不能超过 100 位")
        String major,
        @Size(max = 32, message = "年级名称不能超过 32 位")
        String grade,
        @Min(value = 1, message = "基础水平取值不合法")
        @Max(value = 4, message = "基础水平取值不合法")
        Integer baseLevel,
        @Min(value = 0, message = "每周学习分钟数不能为负数")
        @Max(value = 10080, message = "每周学习分钟数不能超过 10080")
        Integer weeklyStudyMinutes,
        Object weakPoints,
        Object profile,
        @Size(max = 64, message = "昵称不能超过 64 位")
        String nickname,
        @Email(message = "邮箱格式不正确")
        @Size(max = 128, message = "邮箱不能超过 128 位")
        String email,
        @Size(max = 500, message = "头像地址不能超过 500 位")
        String avatarUrl
) {
}
