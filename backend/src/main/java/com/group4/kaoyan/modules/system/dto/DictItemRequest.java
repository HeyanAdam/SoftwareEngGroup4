package com.group4.kaoyan.modules.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DictItemRequest(
        @NotBlank(message = "字典类型不能为空")
        String dictType,
        @NotBlank(message = "字典标签不能为空")
        @Size(max = 64, message = "字典标签不能超过 64 位")
        String dictLabel,
        @NotBlank(message = "字典值不能为空")
        @Size(max = 128, message = "字典值不能超过 128 位")
        String dictValue,
        @Size(max = 24, message = "标签样式不能超过 24 位")
        String tagType,
        Integer sortNo,
        Integer status,
        @Size(max = 255, message = "备注不能超过 255 位")
        String remark) {
}
