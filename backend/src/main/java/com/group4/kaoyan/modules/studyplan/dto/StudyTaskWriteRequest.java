package com.group4.kaoyan.modules.studyplan.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 手工创建或编辑今日任务。
 *
 * <p>状态仍由 PATCH /study-tasks/{id} 单独维护；本请求只修改任务内容，
 * 避免在编辑标题时意外触发“完成”推荐。</p>
 */
public record StudyTaskWriteRequest(
        @NotBlank(message = "任务标题不能为空")
        @Size(max = 120, message = "任务标题不能超过 120 个字符")
        String title,
        @NotBlank(message = "任务科目不能为空")
        @Size(max = 30, message = "任务科目不能超过 30 个字符")
        String subject,
        @Size(max = 100, message = "知识点不能超过 100 个字符")
        String knowledgePoint,
        @NotNull(message = "预计学习时长不能为空")
        @Min(value = 1, message = "预计学习时长至少为 1 分钟")
        @Max(value = 600, message = "预计学习时长不能超过 600 分钟")
        Integer estimatedMinutes,
        LocalDateTime dueAt,
        @Min(value = 0, message = "任务优先级不能低于 0")
        @Max(value = 100, message = "任务优先级不能高于 100")
        Integer priority,
        @Min(value = 0, message = "expectedVersion 必须 >= 0")
        Integer expectedVersion
) {
}
