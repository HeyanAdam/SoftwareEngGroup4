package com.group4.kaoyan.modules.school.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.school.dto.AdmissionStatSaveRequest;
import com.group4.kaoyan.modules.school.dto.SchoolMajorSaveRequest;
import com.group4.kaoyan.modules.school.dto.SchoolSaveRequest;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.entity.SchoolAdmissionStat;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolAdmissionStatMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 后台院校维护（权限 {@code school:manage}）。
 *
 * <p>写入口径：复试线不是 0 就是 null；填了复试线必须同时给 {@code sourceUrl}，
 * 否则直接拒绝——「分数线必须可追溯」是契约里的硬要求，宁可不让存，也不让无来源的数字进库。</p>
 */
@Service
@RequiredArgsConstructor
public class SchoolAdminService {

    private static final Set<String> LEVELS = Set.of("985", "211", "双一流", "普通");
    private static final Set<String> TYPES = Set.of("综合", "理工", "师范", "财经", "农林", "医药", "其他");
    private static final Set<String> DEGREES = Set.of("ACADEMIC", "PROFESSIONAL");
    private static final Set<String> PUBLISH = Set.of("DRAFT", "PUBLISHED");

    private final SchoolMapper schoolMapper;
    private final SchoolMajorMapper majorMapper;
    private final SchoolAdmissionStatMapper statMapper;
    private final SchoolSearchIndexService indexService;

    @Transactional(rollbackFor = Exception.class)
    public Long createSchool(SchoolSaveRequest req) {
        String name = require(req.name(), "院校名称不能为空");
        Long count = schoolMapper.selectCount(Wrappers.<School>lambdaQuery()
                .eq(School::getName, name).eq(School::getDeleted, 0));
        if (count != null && count > 0) {
            throw new BizException("院校已存在：" + name);
        }
        School school = new School();
        school.setName(name);
        school.setProvince(require(req.province(), "省份不能为空"));
        school.setCity(trim(req.city()));
        school.setLevel(checkLevel(req.level()));
        school.setSchoolType(checkType(req.schoolType()));
        school.setIntro(trim(req.intro()));
        school.setPublishStatus(checkPublish(req.publishStatus()));
        school.setDeleted(0);
        school.setCreateTime(LocalDateTime.now());
        school.setUpdateTime(LocalDateTime.now());
        schoolMapper.insert(school);
        indexService.indexSchool(school.getId());
        return school.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSchool(Long id, SchoolSaveRequest req) {
        School school = requireSchool(id);
        if (StringUtils.hasText(req.name()) && !req.name().trim().equals(school.getName())) {
            Long count = schoolMapper.selectCount(Wrappers.<School>lambdaQuery()
                    .eq(School::getName, req.name().trim())
                    .eq(School::getDeleted, 0)
                    .ne(School::getId, id));
            if (count != null && count > 0) {
                throw new BizException("院校名称已被占用：" + req.name().trim());
            }
            school.setName(req.name().trim());
        }
        if (StringUtils.hasText(req.province())) {
            school.setProvince(req.province().trim());
        }
        if (req.city() != null) {
            school.setCity(trim(req.city()));
        }
        if (req.level() != null) {
            school.setLevel(checkLevel(req.level()));
        }
        if (req.schoolType() != null) {
            school.setSchoolType(checkType(req.schoolType()));
        }
        if (req.intro() != null) {
            school.setIntro(trim(req.intro()));
        }
        if (req.publishStatus() != null) {
            school.setPublishStatus(checkPublish(req.publishStatus()));
        }
        school.setUpdateTime(LocalDateTime.now());
        schoolMapper.updateById(school);
        indexService.indexSchool(school.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createMajor(Long schoolId, SchoolMajorSaveRequest req) {
        School school = requireSchool(schoolId);
        SchoolMajor major = new SchoolMajor();
        major.setSchoolId(school.getId());
        applyMajor(major, req);
        major.setDeleted(0);
        major.setCreateTime(LocalDateTime.now());
        major.setUpdateTime(LocalDateTime.now());
        majorMapper.insert(major);
        indexService.indexSchool(school.getId());
        return major.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateMajor(Long majorId, SchoolMajorSaveRequest req) {
        SchoolMajor major = majorMapper.selectById(majorId);
        if (major == null || Integer.valueOf(1).equals(major.getDeleted())) {
            throw new BizException("院校专业不存在：" + majorId);
        }
        applyMajor(major, req);
        major.setUpdateTime(LocalDateTime.now());
        majorMapper.updateById(major);
        indexService.indexSchool(major.getSchoolId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void upsertStat(Long majorId, Integer year, AdmissionStatSaveRequest req) {
        if (year == null || year < 2000 || year > 2100) {
            throw new BizException("年份不合法：" + year);
        }
        SchoolMajor major = majorMapper.selectById(majorId);
        if (major == null || Integer.valueOf(1).equals(major.getDeleted())) {
            throw new BizException("院校专业不存在：" + majorId);
        }
        if (req.retestLine() != null && !StringUtils.hasText(req.sourceUrl())) {
            throw new BizException("填写复试线必须同时提供数据来源 sourceUrl");
        }
        SchoolAdmissionStat stat = statMapper.selectOne(Wrappers.<SchoolAdmissionStat>lambdaQuery()
                .eq(SchoolAdmissionStat::getSchoolMajorId, majorId)
                .eq(SchoolAdmissionStat::getYear, year));
        boolean insert = stat == null;
        if (insert) {
            stat = new SchoolAdmissionStat();
            stat.setSchoolMajorId(majorId);
            stat.setYear(year);
            stat.setCreateTime(LocalDateTime.now());
        }
        stat.setPlannedEnrollment(req.plannedEnrollment());
        stat.setApplicants(req.applicants());
        stat.setAdmitCount(req.admitCount());
        stat.setRetestLine(req.retestLine());
        stat.setNationalLine(req.nationalLine());
        stat.setLowestAdmittedScore(req.lowestAdmittedScore());
        stat.setAvgAdmittedScore(req.avgAdmittedScore());
        stat.setSourceUrl(trim(req.sourceUrl()));
        stat.setUpdateTime(LocalDateTime.now());
        if (insert) {
            statMapper.insert(stat);
        } else {
            statMapper.updateById(stat);
        }
        // 手册 12.3：改了招生统计也要同步索引，否则 ES 里的「最近年份院线/招生摘要」是旧值
        indexService.indexSchool(major.getSchoolId());
    }

    private void applyMajor(SchoolMajor major, SchoolMajorSaveRequest req) {
        String name = require(req.majorName(), "专业名称不能为空");
        String degree = req.degreeType() == null ? "ACADEMIC" : req.degreeType().trim().toUpperCase();
        if (!DEGREES.contains(degree)) {
            throw new BizException("学位类型只能是 ACADEMIC / PROFESSIONAL");
        }
        major.setMajorName(name);
        major.setMajorCode(trim(req.majorCode()));
        major.setDegreeType(degree);
        major.setCollegeName(trim(req.collegeName()));
        major.setExamSubjects(trim(req.examSubjects()));
    }

    private School requireSchool(Long id) {
        School school = id == null ? null : schoolMapper.selectById(id);
        if (school == null || Integer.valueOf(1).equals(school.getDeleted())) {
            throw new BizException("院校不存在：" + id);
        }
        return school;
    }

    private static String require(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new BizException(message);
        }
        return value.trim();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String checkLevel(String level) {
        if (!StringUtils.hasText(level)) {
            return null;
        }
        String value = level.trim();
        if (!LEVELS.contains(value)) {
            throw new BizException("院校层次只能是 985 / 211 / 双一流 / 普通");
        }
        return value;
    }

    private static String checkType(String type) {
        if (!StringUtils.hasText(type)) {
            return null;
        }
        String value = type.trim();
        if (!TYPES.contains(value)) {
            throw new BizException("院校类型不在允许范围内：" + value);
        }
        return value;
    }

    private static String checkPublish(String status) {
        if (!StringUtils.hasText(status)) {
            return "PUBLISHED";
        }
        String value = status.trim().toUpperCase();
        if (!PUBLISH.contains(value)) {
            throw new BizException("发布状态只能是 DRAFT / PUBLISHED");
        }
        return value;
    }
}
