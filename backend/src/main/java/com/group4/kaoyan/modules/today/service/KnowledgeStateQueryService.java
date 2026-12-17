package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.common.mybatis.PageQuery;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.today.dto.DeepLinkVO;
import com.group4.kaoyan.modules.today.dto.PageResult;
import com.group4.kaoyan.modules.today.dto.WeakKnowledgePointVO;
import com.group4.kaoyan.modules.today.entity.KnowledgeStateRow;
import com.group4.kaoyan.modules.today.mapper.KnowledgeStateQueryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 知识点掌握度查询（手册 §5）。只补出口，不重算掌握度。
 *
 * <p>掌握度、7 天错题数与最近事件时间都直接来自 {@code user_knowledge_state}；
 * 本类只做分页归一化、两位小数展示和 deepLink 生成。</p>
 */
@Service
@RequiredArgsConstructor
public class KnowledgeStateQueryService {

    /** 新接口分页默认值：page=1、size=20、上限 100（手册 §5.1）。 */
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = PageQuery.MAX_PAGE_SIZE;

    /** 薄弱标签阈值统一由 {@code KnowledgeStateService.labelOf} 提供，这里不再定义。 */
    private final KnowledgeStateQueryMapper mapper;

    public PageResult<WeakKnowledgePointVO> page(Long userId, String subject, Boolean weakOnly,
                                                 Integer page, Integer size) {
        int pageNum = page == null || page < 1 ? 1 : page;
        int pageSize = normalizeSize(size);
        String normalizedSubject = normalize(subject);
        boolean onlyWeak = Boolean.TRUE.equals(weakOnly);

        PageQuery query = new PageQuery(pageNum, pageSize);
        long total = mapper.count(userId, normalizedSubject, onlyWeak);
        if (total == 0) {
            return PageResult.empty();
        }
        List<WeakKnowledgePointVO> items = mapper.selectPage(
                        userId, normalizedSubject, onlyWeak, query.getOffset(), query.getLimit())
                .stream()
                .map(this::toVO)
                .toList();
        return new PageResult<>(items, total);
    }

    /** 今日页薄弱知识点：按掌握度升序取前 {@code limit} 条（契约要求 ≥ 3 条可得）。 */
    public List<WeakKnowledgePointVO> weakest(Long userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_SIZE));
        return mapper.selectPage(userId, null, true, 0, safeLimit).stream()
                .map(this::toVO)
                .toList();
    }

    private WeakKnowledgePointVO toVO(KnowledgeStateRow row) {
        return new WeakKnowledgePointVO(
                row.getKnowledgePointId(),
                row.getName(),
                row.getSubject(),
                scale(row.getMasteryScore()),
                label(row.getMasteryScore(), row.getEvidenceCount()),
                nvl(row.getWrongCount7d()),
                nvl(row.getQuestionCount7d()),
                StudyTimeUtils.toOffset(row.getLastEventAt()),
                DeepLinkVO.knowledgePoint(row.getKnowledgePointId()));
    }

    /** 展示用薄弱标签直接复用 {@code KnowledgeStateService} 的口径，不保留第二份阈值。 */
    static String label(BigDecimal mastery, Integer evidenceCount) {
        return KnowledgeStateService.labelOf(mastery, nvl(evidenceCount));
    }

    static BigDecimal scale(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static int normalizeSize(Integer size) {
        if (size == null || size < 1) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }

    private static String normalize(String subject) {
        if (subject == null) {
            return null;
        }
        String trimmed = subject.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }
}