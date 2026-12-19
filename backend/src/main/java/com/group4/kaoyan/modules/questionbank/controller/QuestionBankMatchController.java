package com.group4.kaoyan.modules.questionbank.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.questionbank.dto.QuestionBankMatch;
import com.group4.kaoyan.modules.questionbank.service.QuestionBankMatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 题库精确匹配（内部/调试接口）。
 *
 * <p>拍照搜题链路里的匹配发生在 {@code ChatStreamService} 内部，不经过 HTTP；
 * 本接口给前端联调、内容同学验题使用：贴一段题干，看是否能命中
 * 已审核已发布的题目，以及命中的是哪一道。</p>
 *
 * <p>权限沿用浏览题库的 {@code question:view}，不额外开权限码。</p>
 */
@RestController
@RequestMapping("/api/v1/question-bank")
@RequiredArgsConstructor
public class QuestionBankMatchController {

    private final QuestionBankMatchService questionBankMatchService;

    public record MatchReq(
            @NotBlank(message = "questionText 不能为空")
            @Size(max = 20000, message = "questionText 不能超过 20000 字")
            String questionText,
            @Min(value = 1, message = "topK 至少为 1")
            @Max(value = 20, message = "topK 不能超过 20")
            Integer topK) {
    }

    @SaCheckPermission(PermissionConstants.QUESTION_VIEW)
    @PostMapping("/match")
    public R<List<QuestionBankMatch>> match(@Valid @RequestBody MatchReq req) {
        int topK = req.topK() == null ? 1 : req.topK();
        return R.ok(questionBankMatchService.search(req.questionText(), topK));
    }
}
