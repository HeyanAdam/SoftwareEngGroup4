package com.group4.kaoyan.modules.school.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 后台新增/修改院校（POST/PUT /api/v1/admin/schools）。 */
public record SchoolSaveRequest(
        @Size(max = 100, message = "院校名称不能超过 100 位")
        String name,
        @Size(max = 32, message = "省份不能超过 32 位")
        String province,
        @Size(max = 32, message = "城市不能超过 32 位")
        String city,
        @Pattern(regexp = "985|211|双一流|普通", message = "院校层次不合法")
        String level,
        @Pattern(regexp = "综合|理工|师范|财经|农林|医药|其他", message = "院校类型不合法")
        String schoolType,
        @Size(max = 10000, message = "院校简介不能超过 10000 字")
        String intro,
        @Pattern(regexp = "DRAFT|PUBLISHED", message = "发布状态只能是 DRAFT 或 PUBLISHED")
        String publishStatus) {
}
