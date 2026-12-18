package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDeepLinkVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDetailVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeSummaryVO;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 学生端通知查询：只返回 {@code PUBLISHED}。
 *
 * <p>未发布的通知按契约返回 404（不是 403）：连「存在一条草稿」都不该暴露给学生。</p>
 */
@Service
@RequiredArgsConstructor
public class NoticeQueryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_SIZE = 100;
    private static final Set<String> CATEGORIES = Set.of("POLICY", "SCHOOL", "EXAM");

    private final KaoyanNoticeMapper noticeMapper;
    private final SchoolMapper schoolMapper;
    private final SchoolMajorMapper schoolMajorMapper;

    public PageResult<NoticeSummaryVO> list(String category, Integer page, Integer size) {
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, MAX_SIZE);
        String normalized = null;
        if (StringUtils.hasText(category)) {
            normalized = category.trim().toUpperCase();
            if (!CATEGORIES.contains(normalized)) {
                throw new BizException("category 只能是 POLICY / SCHOOL / EXAM");
            }
        }
        var wrapper = Wrappers.<KaoyanNotice>lambdaQuery()
                .eq(KaoyanNotice::getPublishStatus, "PUBLISHED")
                .eq(normalized != null, KaoyanNotice::getCategory, normalized);
        long total = noticeMapper.selectCount(wrapper);
        List<KaoyanNotice> rows = noticeMapper.selectList(wrapper
                .orderByDesc(KaoyanNotice::getPublishAt)
                .orderByDesc(KaoyanNotice::getId)
                .last("LIMIT " + pageSize + " OFFSET " + ((long) (pageNo - 1) * pageSize)));
        Map<Long, School> schools = loadSchools(rows);
        return new PageResult<>(rows.stream().map(n -> toSummary(n, schools)).toList(), total);
    }

    public NoticeDetailVO detail(Long id) {
        KaoyanNotice notice = id == null ? null : noticeMapper.selectById(id);
        if (notice == null || !"PUBLISHED".equals(notice.getPublishStatus())) {
            throw new BizException(404, "通知不存在");
        }
        School school = notice.getSchoolId() == null ? null : schoolMapper.selectById(notice.getSchoolId());
        return new NoticeDetailVO(notice.getId(), notice.getTitle(), notice.getCategory(),
                notice.getSchoolId(), school == null ? null : school.getName(),
                notice.getSummary(), notice.getContent(), notice.getSourceUrl(), notice.getPublishStatus(),
                toOffset(notice.getPublishAt()), toOffset(notice.getUpdateTime()),
                schoolDeepLink(school));
    }

    /**
     * 关联院校的站内跳转：只给契约里的 {@code SCHOOL} 一种。
     *
     * <p>院校得先能打开（已发布、未删除），并且至少有一个专业，否则 {@code /report/schools/{id}}
     * 会落空，不如老老实实返回 null，前端就不渲染按钮。</p>
     */
    private NoticeDeepLinkVO schoolDeepLink(School school) {
        if (school == null
                || !"PUBLISHED".equals(school.getPublishStatus())
                || Integer.valueOf(1).equals(school.getDeleted())) {
            return null;
        }
        SchoolMajor major = schoolMajorMapper.selectOne(Wrappers.<SchoolMajor>lambdaQuery()
                .eq(SchoolMajor::getSchoolId, school.getId())
                .eq(SchoolMajor::getDeleted, 0)
                .orderByAsc(SchoolMajor::getId)
                .last("LIMIT 1"));
        return major == null ? null : NoticeDeepLinkVO.school(major.getId(), school.getName());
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

    private NoticeSummaryVO toSummary(KaoyanNotice notice, Map<Long, School> schools) {
        School school = notice.getSchoolId() == null ? null : schools.get(notice.getSchoolId());
        return new NoticeSummaryVO(notice.getId(), notice.getTitle(), notice.getCategory(),
                notice.getSchoolId(), school == null ? null : school.getName(),
                notice.getSummary(), toOffset(notice.getPublishAt()));
    }

    static OffsetDateTime toOffset(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toOffsetDateTime();
    }
}
