package com.group4.kaoyan.modules.studyplan.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 修改任务状态请求体。对应契约 §5.3 PATCH /api/v1/study-tasks/{id}.
 */
public record StudyTaskUpdateRequest(
        @NotBlank(message = "status 不能为空")
        @Pattern(regexp = "TODO|IN_PROGRESS|COMPLETED",
                message = "status 必须是 TODO / IN_PROGRESS / COMPLETED 之一")
        String status,
        @NotNull(message = "expectedVersion 不能为空")
        @Min(value = 0, message = "expectedVersion 必须 >= 0")
        Integer expectedVersion) {

    /**
     * 保留直接构造时的快速失败；HTTP 入口仍由 Bean Validation 统一生成 400 响应。
     */
    public StudyTaskUpdateRequest {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (!status.equals("TODO") && !status.equals("IN_PROGRESS") && !status.equals("COMPLETED")) {
            throw new IllegalArgumentException("status 必须是 TODO / IN_PROGRESS / COMPLETED 之一");
        }
        if (expectedVersion == null || expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion 必须 >= 0");
        }
    }
}
