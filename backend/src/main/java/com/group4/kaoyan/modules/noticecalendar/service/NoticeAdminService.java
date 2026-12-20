package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDetailVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticePublishMessage;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeSaveRequest;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeAdminSummaryVO;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.MessageOutbox;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import com.group4.kaoyan.platform.security.web.SsrfGuard;
import com.group4.kaoyan.platform.security.web.XssGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 后台通知维护与发布（权限 {@code notice:publish}）。
 *
 * <p>发布事务顺序严格按契约 §6.3：校验权限（Controller 注解）→ 校验状态与内容
 * → 保存 PUBLISHED + publish_at → 同一事务写 outbox → 提交 → Outbox Job 投递 MQ
 * → 消费者幂等生成站内通知并 WebSocket 推送。先落库再推送，断线可用 REST 恢复。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeAdminService {

    private static final Set<String> CATEGORIES = Set.of("POLICY", "SCHOOL", "EXAM");
    private static final int MAX_SIZE = 100;
    static final String ROUTING_KEY = "notice.publish";

    private final KaoyanNoticeMapper noticeMapper;
    private final SchoolMapper schoolMapper;
    private final OutboxMapper outboxMapper;

    /** 后台列表：DRAFT 与 PUBLISHED 都能看到。 */
    public PageResult<NoticeAdminSummaryVO> list(String category, String status, Integer page, Integer size) {
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, MAX_SIZE);
        String normalizedCategory = normalizeCategory(category);
        String normalizedStatus = StringUtils.hasText(status) ? status.trim().toUpperCase() : null;
        if (normalizedStatus != null && !Set.of("DRAFT", "PUBLISHED").contains(normalizedStatus)) {
            throw new BizException("status 只能是 DRAFT / PUBLISHED");
        }
        var wrapper = Wrappers.<KaoyanNotice>lambdaQuery()
                .eq(normalizedCategory != null, KaoyanNotice::getCategory, normalizedCategory)
                .eq(normalizedStatus != null, KaoyanNotice::getPublishStatus, normalizedStatus);
        long total = noticeMapper.selectCount(wrapper);
        List<KaoyanNotice> rows = noticeMapper.selectList(wrapper
                .orderByDesc(KaoyanNotice::getUpdateTime)
                .last("LIMIT " + pageSize + " OFFSET " + ((long) (pageNo - 1) * pageSize)));
        Map<Long, School> schools = loadSchools(rows);
        List<NoticeAdminSummaryVO> items = rows.stream().map(n -> {
            School school = n.getSchoolId() == null ? null : schools.get(n.getSchoolId());
            return new NoticeAdminSummaryVO(n.getId(), n.getTitle(), n.getCategory(), n.getSchoolId(),
                    school == null ? null : school.getName(), n.getSummary(), n.getPublishStatus(),
                    NoticeQueryService.toOffset(n.getPublishAt()),
                    NoticeQueryService.toOffset(n.getUpdateTime()));
        }).toList();
        return new PageResult<>(items, total);
    }

    public NoticeDetailVO detail(Long id) {
        KaoyanNotice notice = id == null ? null : noticeMapper.selectById(id);
        if (notice == null) {
            throw new BizException(404, "通知不存在");
        }
        School school = notice.getSchoolId() == null ? null : schoolMapper.selectById(notice.getSchoolId());
        return new NoticeDetailVO(notice.getId(), notice.getTitle(), notice.getCategory(),
                notice.getSchoolId(), school == null ? null : school.getName(), notice.getSummary(),
                notice.getContent(), notice.getSourceUrl(), notice.getPublishStatus(),
                NoticeQueryService.toOffset(notice.getPublishAt()),
                NoticeQueryService.toOffset(notice.getUpdateTime()),
                // 后台是编辑预览：草稿院校可能还没发布，不给跳转按钮，避免预览里点进空页
                null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(NoticeSaveRequest request, Long authorId) {
        KaoyanNotice notice = new KaoyanNotice();
        apply(notice, request);
        notice.setPublishStatus("DRAFT");
        notice.setAuthorId(authorId);
        notice.setCreateTime(LocalDateTime.now());
        notice.setUpdateTime(LocalDateTime.now());
        noticeMapper.insert(notice);
        return notice.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, NoticeSaveRequest request) {
        KaoyanNotice notice = requireNotice(id);
        apply(notice, request);
        notice.setUpdateTime(LocalDateTime.now());
        noticeMapper.updateById(notice);
    }

    /** 发布：幂等——已发布的通知再次调用只补一次“缺 publish_at”，不会重复发广播。 */
    @Transactional(rollbackFor = Exception.class)
    public KaoyanNotice publish(Long id) {
        KaoyanNotice notice = requireNotice(id);
        if (!StringUtils.hasText(notice.getTitle()) || !StringUtils.hasText(notice.getContent())) {
            throw new BizException("标题和正文都不能为空，未通过发布校验");
        }
        if (notice.getSchoolId() != null && schoolMapper.selectById(notice.getSchoolId()) == null) {
            throw new BizException("关联院校不存在：" + notice.getSchoolId());
        }
        if ("PUBLISHED".equals(notice.getPublishStatus()) && notice.getPublishAt() != null) {
            log.info("通知已发布过，跳过重复广播 noticeId={}", id);
            return notice;
        }
        notice.setPublishStatus("PUBLISHED");
        notice.setPublishAt(LocalDateTime.now());
        notice.setUpdateTime(LocalDateTime.now());
        noticeMapper.updateById(notice);

        MessageOutbox outbox = new MessageOutbox();
        outbox.setEventId("notice-publish-" + id);
        outbox.setExchangeName(RabbitTopologyConfig.EXCHANGE);
        outbox.setRoutingKey(ROUTING_KEY);
        outbox.setMessageType("NOTICE_PUBLISH");
        outbox.setBizKey("NOTICE:" + id);
        outbox.setPayloadJson(new NoticePublishMessage(
                notice.getId(), notice.getTitle(), notice.getCategory(), notice.getSummary()));
        outbox.setStatus(MessageOutbox.STATUS_PENDING);
        outbox.setRetryCount(0);
        outbox.setCreateTime(LocalDateTime.now());
        outbox.setUpdateTime(LocalDateTime.now());
        outboxMapper.insert(outbox);
        return notice;
    }

    private KaoyanNotice requireNotice(Long id) {
        KaoyanNotice notice = id == null ? null : noticeMapper.selectById(id);
        if (notice == null) {
            throw new BizException(404, "通知不存在");
        }
        return notice;
    }

    private void apply(KaoyanNotice notice, NoticeSaveRequest request) {
        if (!StringUtils.hasText(request.title())) {
            throw new BizException("标题不能为空");
        }
        if (request.title().trim().length() > 200) {
            throw new BizException("标题不能超过 200 字");
        }
        String category = normalizeCategory(request.category());
        if (category == null) {
            throw new BizException("category 不能为空，只能是 POLICY / SCHOOL / EXAM");
        }
        if (request.summary() != null && request.summary().length() > 500) {
            throw new BizException("摘要不能超过 500 字");
        }
        // 标题/摘要会被前端渲染、也可能进导出和站内通知，先剥掉 HTML 标签（安全策略第 5 条 XSS）
        notice.setTitle(XssGuard.stripTags(request.title().trim()));
        notice.setCategory(category);
        notice.setSchoolId(request.schoolId());
        notice.setSummary(request.summary() == null ? null : XssGuard.stripTags(request.summary().trim()));
        notice.setContent(request.content());
        // 原文链接是用户填的外部 URL：只允许 http/https 且不能指向内网/本机（安全策略第 5 条 SSRF）
        notice.setSourceUrl(request.sourceUrl() == null ? null : SsrfGuard.requireSafeExternalUrl(request.sourceUrl()));
    }

    private static String normalizeCategory(String category) {
        if (!StringUtils.hasText(category)) {
            return null;
        }
        String value = category.trim().toUpperCase();
        if (!CATEGORIES.contains(value)) {
            throw new BizException("category 只能是 POLICY / SCHOOL / EXAM");
        }
        return value;
    }

    private Map<Long, School> loadSchools(List<KaoyanNotice> rows) {
        List<Long> ids = rows.stream().map(KaoyanNotice::getSchoolId)
                .filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return schoolMapper.selectList(Wrappers.<School>lambdaQuery().in(School::getId, ids))
                .stream().collect(Collectors.toMap(School::getId, Function.identity()));
    }
}
