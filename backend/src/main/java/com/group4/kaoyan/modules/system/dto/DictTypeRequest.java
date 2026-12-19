package com.group4.kaoyan.modules.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DictTypeRequest(
        @NotBlank(message = "字典类型不能为空")
        @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{1,63}", message = "字典类型只能由字母、数字和下划线组成")
        String dictType,
        @NotBlank(message = "字典名称不能为空")
        @Size(max = 64, message = "字典名称不能超过 64 位")
        String dictName,
        Integer status,
        @Size(max = 255, message = "备注不能超过 255 位")
        String remark) {
}
