package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.common.mybatis.PageQuery;
import com.group4.kaoyan.modules.today.dto.DeepLinkVO;
import com.group4.kaoyan.modules.today.dto.MarkMasteredResult;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.today.dto.WrongQuestionVO;
import com.group4.kaoyan.modules.today.entity.WrongQuestionRow;
import com.group4.kaoyan.modules.today.mapper.WrongQuestionQueryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 错题查询与「已掌握」标记（手册 §6、§7）。
 *
 * <p>错题来自 {@code question_attempt} 的数据库聚合：{@code correct = 0} 且
 * {@code mastered = 0}，同一题一条。Java 侧不再做去重，避免与数据库口径漂移。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WrongQuestionQueryService {

    public static final int DEFAULT_SIZE = 20;
    /** 题干预览长度上限（契约 §3.2 {@code stemPreview} ≤ 80 字）。 */
    public static final int STEM_PREVIEW_LENGTH = 80;

    private final WrongQuestionQueryMapper mapper;
    private final TodayCacheEvictor todayCacheEvictor;

    public PageResult<WrongQuestionVO> page(Long userId, Long knowledgePointId, String subject,
                                            Integer page, Integer size) {
        int pageNum = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? DEFAULT_SIZE : Math.min(size, PageQuery.MAX_PAGE_SIZE);
        String normalizedSubject = normalize(subject);
        Long normalizedKpId = knowledgePointId == null || knowledgePointId <= 0
                ? null : knowledgePointId;

        long total = mapper.count(userId, normalizedKpId, normalizedSubject);
        if (total == 0) {
            return PageResult.empty();
        }
        PageQuery query = new PageQuery(pageNum, pageSize);
        List<WrongQuestionVO> items = mapper.selectPage(
                        userId, normalizedKpId, normalizedSubject, query.getOffset(), query.getLimit())
                .stream()
                .map(this::toVO)
                .toList();
        return new PageResult<>(items, total);
    }

    /** 今日页待复习错题：与错题本同一聚合口径，只取最近若干条。 */
    public List<WrongQuestionVO> recent(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, PageQuery.MAX_PAGE_SIZE));
        return mapper.selectPage(userId, null, null, 0, safeLimit).stream()
                .map(this::toVO)
                .toList();
    }

    /** 为错题本推荐校验资源归属并返回主知识点。 */
    public Long requireRecommendableKnowledgePointId(Long userId, Long questionId) {
        if (questionId == null || questionId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "questionId 必须为正整数");
        }
        Long knowledgePointId = mapper.selectUnmasteredKnowledgePointId(userId, questionId);
        if (knowledgePointId != null) {
            return knowledgePointId;
        }
        if (mapper.countByUserAndQuestion(userId, questionId) == 0) {
            if (mapper.countByQuestion(questionId) > 0) {
                throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该题目的错题记录");
            }
            throw new BizException(404, "错题不存在");
        }
        if (mapper.countWrongByUserAndQuestion(userId, questionId) == 0) {
            throw new BizException(404, "该题没有错题记录");
        }
        throw new BizException(409, "该错题已标记为掌握，无需继续强化推荐");
    }

    /**
     * 标记已掌握。不删除历史 {@code question_attempt}；重复标记幂等。
     *
     * <p>错误码分工：题目对该用户完全没有记录且全站也没有 → 404；
     * 全站有记录但都不是该用户的 → 403；已经是已掌握 → 直接成功（幂等）。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public MarkMasteredResult markMastered(Long userId, Long questionId) {
        if (questionId == null || questionId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "questionId 必须为正整数");
        }

        int updated = mapper.markMastered(userId, questionId);
        if (updated > 0) {
            todayCacheEvictor.evictAfterCommit(userId);
            return new MarkMasteredResult(questionId, true, mapper.countUnmastered(userId));
        }

        if (mapper.countByUserAndQuestion(userId, questionId) == 0) {
            if (mapper.countByQuestion(questionId) > 0) {
                throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该题目的错题记录");
            }
            throw new BizException(404, "错题不存在");
        }

        if (mapper.countWrongByUserAndQuestion(userId, questionId) == 0) {
            // 该用户答过这题但全对，没有可标记的错题
            throw new BizException(404, "该题没有可标记的错题");
        }

        // 该用户有错题记录，但都已经 mastered = 1：重复标记保持幂等，不报 500。
        log.debug("错题已标记过，保持幂等 userId={} questionId={}", userId, questionId);
        return new MarkMasteredResult(questionId, true, mapper.countUnmastered(userId));
    }

    WrongQuestionVO toVO(WrongQuestionRow row) {
        return new WrongQuestionVO(
                row.getQuestionId(),
                preview(row.getStem()),
                row.getDifficulty(),
                row.getKnowledgePointId(),
                row.getWrongCount() == null ? 0 : row.getWrongCount(),
                StudyTimeUtils.toOffset(row.getLastWrongAt()),
                DeepLinkVO.question(row.getQuestionId()));
    }

    /** 去掉换行与多余空白后截断到 80 字，前端直接展示不再裁剪。 */
    static String preview(String stem) {
        if (stem == null) {
            return null;
        }
        String normalized = stem.replaceAll("\\s+", " ").trim();
        return normalized.length() <= STEM_PREVIEW_LENGTH
                ? normalized
                : normalized.substring(0, STEM_PREVIEW_LENGTH);
    }

    private static String normalize(String subject) {
        if (subject == null) {
            return null;
        }
        String trimmed = subject.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
