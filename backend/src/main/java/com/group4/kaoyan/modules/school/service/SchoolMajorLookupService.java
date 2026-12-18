package com.group4.kaoyan.modules.school.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 院校专业的只读查询，供其它模块按「院校 + 专业名称」解析 {@code school_major.id}。
 *
 * <p>今日页的 {@code user_study_goal} 只存了 {@code target_school_id}（school 表主键）
 * 和专业名称文本，要拿到 deepLink 需要的 {@code school_major.id} 就得在这里查一次。
 * 本类不写库、不缓存，异常由调用方决定是否降级。</p>
 */
@Service
public class SchoolMajorLookupService {

    private final SchoolMajorMapper schoolMajorMapper;

    public SchoolMajorLookupService(SchoolMajorMapper schoolMajorMapper) {
        this.schoolMajorMapper = schoolMajorMapper;
    }

    /**
     * 按院校 id + 专业名称精确查找未删除的专业记录。
     *
     * @return 找到返回专业摘要，任一参数为空或查不到返回 {@link Optional#empty()}
     */
    public Optional<SchoolMajorBrief> findBySchoolIdAndName(Long schoolId, String majorName) {
        if (schoolId == null || majorName == null || majorName.isBlank()) {
            return Optional.empty();
        }
        SchoolMajor major = schoolMajorMapper.selectOne(new LambdaQueryWrapper<SchoolMajor>()
                .eq(SchoolMajor::getSchoolId, schoolId)
                .eq(SchoolMajor::getMajorName, majorName.trim())
                .eq(SchoolMajor::getDeleted, 0)
                .orderByAsc(SchoolMajor::getId)
                .last("LIMIT 1"));
        return major == null
                ? Optional.empty()
                : Optional.of(new SchoolMajorBrief(
                        major.getId(), major.getMajorCode(), major.getMajorName(), major.getExamSubjects()));
    }

    /** 只暴露调用方需要的字段，避免外部直接依赖实体。 */
    public record SchoolMajorBrief(Long id, String majorCode, String majorName, String examSubjects) {
    }
}
