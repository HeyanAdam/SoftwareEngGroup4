package com.group4.kaoyan.modules.today.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.today.dto.MarkMasteredResult;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.today.dto.WrongQuestionVO;
import com.group4.kaoyan.modules.today.service.WrongQuestionQueryService;
import com.group4.kaoyan.modules.recommendation.dto.RecommendationListVO;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import com.group4.kaoyan.modules.recommendation.stream.RealtimeRecommendationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 错题本 Controller（手册 §6.1、§7.1）。
 *
 * <p>权限码统一 {@code knowledge-state:view}（V35 已给 STUDENT 落库）；
 * 资源归属由 Service 按登录态过滤，越权返回 403，不存在返回 404。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class WrongQuestionController {

    private final WrongQuestionQueryService wrongQuestionQueryService;
    private final RealtimeRecommendationService realtimeRecommendationService;
    private final RecommendationService recommendationService;

    @SaCheckPermission(PermissionConstants.KNOWLEDGE_STATE_VIEW)
    @GetMapping("/wrong-questions")
    public R<PageResult<WrongQuestionVO>> list(
            @RequestParam(required = false) Long knowledgePointId,
            @RequestParam(required = false) String subject,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(wrongQuestionQueryService.page(
                SecurityUtils.currentUserId(), knowledgePointId, subject, page, size));
    }

    /** 标记已掌握：不删历史记录，重复调用幂等。 */
    @SaCheckPermission(PermissionConstants.KNOWLEDGE_STATE_VIEW)
    @PostMapping("/wrong-questions/{questionId}/mastered")
    public R<MarkMasteredResult> markMastered(@PathVariable Long questionId) {
        return R.ok(wrongQuestionQueryService.markMastered(
                SecurityUtils.currentUserId(), questionId));
    }

    /** 针对历史错题直接从题库生成同知识点备选题，错题场景不调用 AI 生成。 */
    @SaCheckPermission(PermissionConstants.RECOMMENDATION_VIEW)
    @PostMapping("/wrong-questions/{questionId}/recommendations")
    public R<RecommendationListVO> recommend(@PathVariable Long questionId) {
        Long userId = SecurityUtils.currentUserId();
        Long knowledgePointId = wrongQuestionQueryService
                .requireRecommendableKnowledgePointId(userId, questionId);
        realtimeRecommendationService.recommendForWrongQuestion(
                userId, knowledgePointId, questionId);
        return R.ok(recommendationService.listRealtimeByKnowledgePoint(
                userId, knowledgePointId, 3));
    }
}
