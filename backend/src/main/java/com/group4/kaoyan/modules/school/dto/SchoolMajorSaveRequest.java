package com.group4.kaoyan.modules.school.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 后台新增/修改院校专业（POST/PUT /api/v1/admin/schools/{schoolId}/majors）。 */
public record SchoolMajorSaveRequest(
        @NotBlank(message = "专业代码不能为空")
        @Size(max = 32, message = "专业代码不能超过 32 位")
        String majorCode,
        @NotBlank(message = "专业名称不能为空")
        @Size(max = 100, message = "专业名称不能超过 100 位")
        String majorName,
        @Pattern(regexp = "ACADEMIC|PROFESSIONAL", message = "学位类型只能是 ACADEMIC 或 PROFESSIONAL")
        String degreeType,
        @Size(max = 100, message = "学院名称不能超过 100 位")
        String collegeName,
        @Size(max = 500, message = "考试科目不能超过 500 位")
        String examSubjects) {
}
