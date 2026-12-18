package com.group4.kaoyan.modules.school.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.school.dto.AdmissionStatVO;
import com.group4.kaoyan.modules.school.dto.MajorCompareVO;
import com.group4.kaoyan.modules.school.dto.SchoolDetailVO;
import com.group4.kaoyan.modules.school.dto.SchoolMajorVO;
import com.group4.kaoyan.modules.school.dto.SchoolSummaryVO;
import com.group4.kaoyan.modules.school.dto.TrendPointVO;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.entity.SchoolAdmissionStat;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolAdmissionStatMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 择校查询：院校列表 / 详情 / 专业详情 / 多校对比 / 趋势。
 *
 * <p>关键词优先走 ES（{@link SchoolSearchIndexService}），ES 不可用或没有命中时
 * 退回 MySQL LIKE。过滤条件（省份、层次、专业名、最低分）一律在 SQL 侧做，
 * 因为省市、层次、分数线没有进 ES mapping（material 索引是 strict，不能随便加字段）。</p>
 */
@Service
@RequiredArgsConstructor
public class SchoolQueryService {

    private static final int MAX_SIZE = 100;
    private static final int MAX_COMPARE = 6;
    private static final int DEFAULT_TREND_YEARS = 3;

    private final SchoolMapper schoolMapper;
    private final SchoolMajorMapper majorMapper;
    private final SchoolAdmissionStatMapper statMapper;
    private final SchoolSearchIndexService searchIndexService;

    public PageResult<SchoolSummaryVO> search(String keyword, String province, String level,
                                             String majorName, Integer minScore,
                                             Integer page, Integer size) {
        int pageNo = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, MAX_SIZE);

        List<School> schools = loadSchools(keyword, province, level, majorName, minScore);
        long total = schools.size();
        int from = Math.min((pageNo - 1) * pageSize, schools.size());
        int to = Math.min(from + pageSize, schools.size());
        List<School> pageSchools = schools.subList(from, to);
        if (pageSchools.isEmpty()) {
            return new PageResult<>(List.of(), total);
        }

        List<Long> schoolIds = pageSchools.stream().map(School::getId).toList();
        Map<Long, List<SchoolMajor>> majorsBySchool = loadMajors(schoolIds).stream()
                .collect(Collectors.groupingBy(SchoolMajor::getSchoolId));
        Map<Long, List<SchoolAdmissionStat>> statsByMajor = loadStats(
                majorsBySchool.values().stream().flatMap(List::stream)
                        .map(SchoolMajor::getId).toList());

        List<SchoolSummaryVO> items = new ArrayList<>(pageSchools.size());
        for (School school : pageSchools) {
            List<SchoolMajor> majors = majorsBySchool.getOrDefault(school.getId(), List.of());
            List<SchoolAdmissionStat> allStats = majors.stream()
                    .flatMap(m -> statsByMajor.getOrDefault(m.getId(), List.of()).stream())
                    .toList();
            // 口径优先级：院系复试线 > 学校门类线 > 国家线。同一所学校既有院线又有校线时
            // 只展示院线，避免「南京大学 295」这种拿学校工学门线当计算机院线的情况。
            List<SchoolAdmissionStat> retestStats = allStats.stream()
                    .filter(s -> s.getRetestLine() != null && "RETEST".equals(s.getLineType()))
                    .toList();
            List<SchoolAdmissionStat> schoolStats = allStats.stream()
                    .filter(s -> s.getRetestLine() != null && "SCHOOL".equals(s.getLineType()))
                    .toList();
            boolean hasRetest = !retestStats.isEmpty();
            List<SchoolAdmissionStat> stats = hasRetest ? retestStats : schoolStats;
            String lineType = hasRetest ? "RETEST" : (schoolStats.isEmpty() ? null : "SCHOOL");

            Integer latestYear = stats.stream().map(SchoolAdmissionStat::getYear)
                    .filter(Objects::nonNull).max(Integer::compareTo).orElse(null);
            Integer minLine = latestYear == null ? null : stats.stream()
                    .filter(s -> latestYear.equals(s.getYear()))
                    .map(SchoolAdmissionStat::getRetestLine)
                    .min(Integer::compareTo).orElse(null);
            // 没有院线时退到国家线：院校确实可能只执行国家线（教育部要求招生单位可自主确定，
            // 不划线即执行国家线），这类显示「按国家线」而不是「待补充」。
            Integer nationalYear = latestYear != null ? latestYear
                    : allStats.stream().map(SchoolAdmissionStat::getYear)
                            .filter(Objects::nonNull).max(Integer::compareTo).orElse(null);
            Integer nationalLine = nationalYear == null ? null : allStats.stream()
                    .filter(s -> nationalYear.equals(s.getYear()) && s.getNationalLine() != null)
                    .map(SchoolAdmissionStat::getNationalLine)
                    .min(Integer::compareTo).orElse(null);
            boolean followsNationalLine = lineType == null && nationalLine != null;
            if (followsNationalLine) {
                lineType = "NATIONAL";
            }
            items.add(new SchoolSummaryVO(
                    school.getId(), school.getName(), school.getProvince(), school.getCity(),
                    school.getLevel(), school.getSchoolType(), school.getIntro(),
                    majors.stream().map(SchoolMajor::getMajorName).distinct().toList(),
                    minLine, minLine == null ? nationalYear : latestYear, nationalLine,
                    followsNationalLine, lineType));
        }
        return new PageResult<>(items, total);
    }

    public SchoolDetailVO detail(Long schoolId) {
        School school = schoolMapper.selectById(schoolId);
        if (school == null || Integer.valueOf(1).equals(school.getDeleted())
                || !"PUBLISHED".equals(school.getPublishStatus())) {
            throw new BizException("院校不存在或未发布");
        }
        List<SchoolMajor> majors = loadMajors(List.of(schoolId));
        Map<Long, List<SchoolAdmissionStat>> statsByMajor = loadStats(
                majors.stream().map(SchoolMajor::getId).toList());
        List<SchoolMajorVO> majorVOs = majors.stream()
                .map(m -> toMajorVO(m, school, statsByMajor.getOrDefault(m.getId(), List.of())))
                .toList();
        return new SchoolDetailVO(school.getId(), school.getName(), school.getProvince(),
                school.getCity(), school.getLevel(), school.getSchoolType(), school.getIntro(), majorVOs);
    }

    public SchoolMajorVO majorDetail(Long schoolMajorId) {
        SchoolMajor major = requireMajor(schoolMajorId);
        School school = schoolMapper.selectById(major.getSchoolId());
        if (school == null || !"PUBLISHED".equals(school.getPublishStatus())) {
            throw new BizException("院校不存在或未发布");
        }
        List<SchoolAdmissionStat> stats = loadStats(List.of(schoolMajorId))
                .getOrDefault(schoolMajorId, List.of());
        return toMajorVO(major, school, stats);
    }

    /** 多校对比：按传入顺序返回，数量上限 {@value #MAX_COMPARE}。 */
    public List<MajorCompareVO> compare(List<Long> schoolMajorIds) {
        if (schoolMajorIds == null || schoolMajorIds.isEmpty()) {
            throw new BizException("请至少选择一个院校专业");
        }
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(schoolMajorIds));
        if (ids.size() > MAX_COMPARE) {
            throw new BizException("一次最多对比 " + MAX_COMPARE + " 个院校专业");
        }
        List<SchoolMajor> majors = majorMapper.selectList(Wrappers.<SchoolMajor>lambdaQuery()
                .in(SchoolMajor::getId, ids).eq(SchoolMajor::getDeleted, 0));
        Map<Long, SchoolMajor> byId = majors.stream()
                .collect(Collectors.toMap(SchoolMajor::getId, Function.identity()));
        Map<Long, School> schools = schoolMapper.selectList(Wrappers.<School>lambdaQuery()
                        .in(School::getId, majors.stream().map(SchoolMajor::getSchoolId).distinct().toList()))
                .stream().collect(Collectors.toMap(School::getId, Function.identity()));
        Map<Long, List<SchoolAdmissionStat>> statsByMajor = loadStats(ids);

        List<MajorCompareVO> result = new ArrayList<>(ids.size());
        for (Long id : ids) {
            SchoolMajor major = byId.get(id);
            if (major == null) {
                throw new BizException("院校专业不存在：" + id);
            }
            School school = schools.get(major.getSchoolId());
            if (school == null) {
                throw new BizException("院校不存在：schoolMajorId=" + id);
            }
            List<SchoolAdmissionStat> stats = statsByMajor.getOrDefault(id, List.of());
            SchoolAdmissionStat latest = latestStat(stats);
            result.add(new MajorCompareVO(
                    major.getId(), school.getId(), school.getName(), school.getProvince(),
                    school.getCity(), school.getLevel(), major.getMajorCode(), major.getMajorName(),
                    major.getDegreeType(),
                    latest == null ? null : latest.getYear(),
                    latest == null ? null : latest.getRetestLine(),
                    latest == null ? null : latest.getNationalLine(),
                    latest == null ? null : latest.getPlannedEnrollment(),
                    latest == null ? null : latest.getAdmitCount(),
                    latest == null ? null : latest.getApplicants(),
                    latest == null ? null : latest.getLowestAdmittedScore(),
                    latest == null ? null : latest.getAvgAdmittedScore(),
                    latest == null ? null : ratio(latest.getApplicants(), latest.getAdmitCount()),
                    latest == null ? null : latest.getSourceUrl(),
                    latest == null ? null : latest.getLineType()));
        }
        return result;
    }

    /** 趋势：默认近 3 年，按年份升序；缺数据的点为 null，不插值。 */
    public List<TrendPointVO> trend(Long schoolMajorId, Integer years) {
        SchoolMajor major = requireMajor(schoolMajorId);
        List<SchoolAdmissionStat> stats = loadStats(List.of(major.getId()))
                .getOrDefault(major.getId(), List.of()).stream()
                .sorted(Comparator.comparing(SchoolAdmissionStat::getYear))
                .toList();
        int limit = years == null || years < 1 ? DEFAULT_TREND_YEARS : Math.min(years, 10);
        List<SchoolAdmissionStat> picked = stats.size() <= limit
                ? stats : stats.subList(stats.size() - limit, stats.size());
        return picked.stream()
                .map(s -> new TrendPointVO(s.getYear(), s.getRetestLine(), s.getNationalLine(),
                        s.getAdmitCount(), s.getApplicants(),
                        ratio(s.getApplicants(), s.getAdmitCount())))
                .toList();
    }

    // ---------------- 内部 ----------------

    private List<School> loadSchools(String keyword, String province, String level,
                                     String majorName, Integer minScore) {
        Set<Long> allowedByMajor = null;
        if (StringUtils.hasText(majorName)) {
            allowedByMajor = majorMapper.selectList(Wrappers.<SchoolMajor>lambdaQuery()
                            .like(SchoolMajor::getMajorName, majorName.trim())
                            .eq(SchoolMajor::getDeleted, 0))
                    .stream().map(SchoolMajor::getSchoolId).collect(Collectors.toSet());
            if (allowedByMajor.isEmpty()) {
                return List.of();
            }
        }
        if (minScore != null) {
            List<Long> majorIds = statMapper.selectList(Wrappers.<SchoolAdmissionStat>lambdaQuery()
                            .ge(SchoolAdmissionStat::getRetestLine, minScore))
                    .stream().map(SchoolAdmissionStat::getSchoolMajorId)
                    .filter(Objects::nonNull).distinct().toList();
            Set<Long> allowedByScore = majorIds.isEmpty() ? Set.of()
                    : majorMapper.selectList(Wrappers.<SchoolMajor>lambdaQuery()
                            .in(SchoolMajor::getId, majorIds))
                    .stream().map(SchoolMajor::getSchoolId).collect(Collectors.toSet());
            allowedByMajor = intersect(allowedByMajor, allowedByScore);
            if (allowedByMajor.isEmpty()) {
                return List.of();
            }
        }

        if (!StringUtils.hasText(keyword)) {
            return schoolMapper.selectList(baseWrapper(province, level, allowedByMajor));
        }

        String kw = keyword.trim();
        // 校名子串命中优先：中文校名靠分词召回不可靠（「四川师范大学」会被 ES 当成一个词，
        // 「四川师范」就召不回来），而院校总量是百级，SQL LIKE 足够快且符合「搜什么出什么」的直觉。
        List<School> byName = new ArrayList<>(schoolMapper.selectList(
                baseWrapper(province, level, allowedByMajor).like(School::getName, kw)));
        byName.sort(Comparator.comparingInt(s -> nameRank(s.getName(), kw)));

        List<School> merged = new ArrayList<>(byName);
        Set<Long> seen = byName.stream().map(School::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        // ES 结果作为补充（简介、专业名、拼音等），排在名称命中之后，不重复
        List<Long> esOrderedIds = searchIndexService.searchSchoolIds(kw);
        if (esOrderedIds != null && !esOrderedIds.isEmpty()) {
            Map<Long, School> byId = schoolMapper.selectList(
                            baseWrapper(province, level, allowedByMajor).in(School::getId, esOrderedIds))
                    .stream().collect(Collectors.toMap(School::getId, Function.identity()));
            for (Long id : esOrderedIds) {
                School school = byId.get(id);
                if (school != null && seen.add(id)) {
                    merged.add(school);
                }
            }
        }

        if (merged.isEmpty()) {
            // 校名没命中时再看省市与简介，保证「搜四川」这类地域词也有结果
            merged = schoolMapper.selectList(baseWrapper(province, level, allowedByMajor).and(w -> w
                    .like(School::getProvince, kw).or().like(School::getCity, kw)
                    .or().like(School::getIntro, kw)));
        }
        return merged;
    }

    /** 关键词排序：与关键词完全相同 > 以关键词开头 > 其余（都命中子串，保持 id 稳定顺序）。 */
    private static int nameRank(String name, String keyword) {
        if (name == null) {
            return 3;
        }
        if (name.equals(keyword)) {
            return 0;
        }
        if (name.startsWith(keyword)) {
            return 1;
        }
        return 2;
    }

    private com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<School> baseWrapper(
            String province, String level, Set<Long> allowedByMajor) {
        return Wrappers.<School>lambdaQuery()
                .eq(School::getDeleted, 0)
                .eq(School::getPublishStatus, "PUBLISHED")
                .eq(StringUtils.hasText(province), School::getProvince, province)
                .eq(StringUtils.hasText(level), School::getLevel, level)
                .in(allowedByMajor != null, School::getId, allowedByMajor == null ? List.of() : allowedByMajor)
                .orderByAsc(School::getId);
    }

    private Set<Long> intersect(Set<Long> left, Set<Long> right) {
        if (left == null) {
            return new LinkedHashSet<>(right);
        }
        Set<Long> result = new LinkedHashSet<>(left);
        result.retainAll(right);
        return result;
    }

    private List<SchoolMajor> loadMajors(List<Long> schoolIds) {
        if (schoolIds.isEmpty()) {
            return List.of();
        }
        return majorMapper.selectList(Wrappers.<SchoolMajor>lambdaQuery()
                .in(SchoolMajor::getSchoolId, schoolIds)
                .eq(SchoolMajor::getDeleted, 0)
                .orderByAsc(SchoolMajor::getSchoolId)
                .orderByAsc(SchoolMajor::getId));
    }

    private Map<Long, List<SchoolAdmissionStat>> loadStats(List<Long> majorIds) {
        if (majorIds.isEmpty()) {
            return Map.of();
        }
        return statMapper.selectList(Wrappers.<SchoolAdmissionStat>lambdaQuery()
                        .in(SchoolAdmissionStat::getSchoolMajorId, majorIds)
                        .orderByDesc(SchoolAdmissionStat::getYear))
                .stream().collect(Collectors.groupingBy(
                        SchoolAdmissionStat::getSchoolMajorId, LinkedHashMap::new, Collectors.toList()));
    }

    private SchoolMajor requireMajor(Long schoolMajorId) {
        SchoolMajor major = schoolMajorId == null ? null : majorMapper.selectById(schoolMajorId);
        if (major == null || Integer.valueOf(1).equals(major.getDeleted())) {
            throw new BizException("院校专业不存在：" + schoolMajorId);
        }
        return major;
    }

    private SchoolMajorVO toMajorVO(SchoolMajor major, School school, List<SchoolAdmissionStat> stats) {
        List<AdmissionStatVO> statVOs = stats.stream()
                .sorted(Comparator.comparing(SchoolAdmissionStat::getYear).reversed())
                .map(s -> new AdmissionStatVO(s.getYear(), s.getPlannedEnrollment(), s.getApplicants(),
                        s.getAdmitCount(), s.getRetestLine(), s.getNationalLine(),
                        s.getLowestAdmittedScore(), s.getAvgAdmittedScore(), s.getSourceUrl(),
                        ratio(s.getApplicants(), s.getAdmitCount()), s.getLineType()))
                .toList();
        return new SchoolMajorVO(major.getId(), major.getSchoolId(), school.getName(),
                school.getProvince(), school.getLevel(), major.getMajorCode(), major.getMajorName(),
                major.getDegreeType(), major.getCollegeName(), major.getExamSubjects(), statVOs);
    }

    private SchoolAdmissionStat latestStat(List<SchoolAdmissionStat> stats) {
        return stats.stream()
                .filter(s -> s.getYear() != null)
                .max(Comparator.comparing(SchoolAdmissionStat::getYear))
                .orElse(null);
    }

    private Double ratio(Integer applicants, Integer admitCount) {
        if (applicants == null || admitCount == null || admitCount <= 0) {
            return null;
        }
        return Math.round(applicants * 100.0 / admitCount) / 100.0;
    }
}
