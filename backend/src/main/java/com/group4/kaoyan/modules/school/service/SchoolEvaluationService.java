package com.group4.kaoyan.modules.school.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.school.dto.SchoolEvaluationVO;
import com.group4.kaoyan.modules.school.entity.SchoolAdmissionStat;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolAdmissionStatMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/**
 * 冲稳保规则评估（契约 §6.3）。
 *
 * <p><b>规则原文</b>：我的模考均分 − 近三年复试线均分 ≥ 20 → 保；差值在 −10 ~ +20 → 稳；
 * 差值 &lt; −10 → 冲。没有模考记录时 level 为 null，绝不默认填一个分数。</p>
 *
 * <p><b>分数口径</b>：模考卷满分不同（5 题卷可能只有 25 分），直接拿卷面分和 340 分的院线比
 * 没有意义，所以先按 {@code score / total_score × 100} 换算成百分制，再套规则。
 * 换算过程写进 reasons，答辩时能当场解释。</p>
 *
 * <p>模考表属于成员丙（V31），本条分支合入前可能还不存在：SQL 失败时降级为“无模考记录”，
 * 不抛 500，也不影响择校其他接口。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolEvaluationService {

    private static final String BASIS = "规则评估，非上岸概率";
    private static final int GUARANTEE_GAP = 20;
    private static final int RUSH_GAP = -10;

    private final SchoolMajorMapper majorMapper;
    private final SchoolAdmissionStatMapper statMapper;
    private final JdbcTemplate jdbcTemplate;

    public SchoolEvaluationVO evaluate(Long schoolMajorId, Long userId) {
        SchoolMajor major = majorMapper.selectById(schoolMajorId);
        if (major == null || Integer.valueOf(1).equals(major.getDeleted())) {
            throw new BizException("院校专业不存在：" + schoolMajorId);
        }
        List<SchoolAdmissionStat> stats = statMapper.selectList(Wrappers.<SchoolAdmissionStat>lambdaQuery()
                .eq(SchoolAdmissionStat::getSchoolMajorId, schoolMajorId)
                .isNotNull(SchoolAdmissionStat::getRetestLine)
                .orderByDesc(SchoolAdmissionStat::getYear));
        List<String> risks = new ArrayList<>();

        if (stats.isEmpty()) {
            risks.add("该专业还没有可用的复试线数据，先补齐近三年院线再做评估");
            return new SchoolEvaluationVO(null, List.of("暂无可比对的复试线数据"), risks, BASIS);
        }

        double lineAvg = stats.stream().mapToInt(SchoolAdmissionStat::getRetestLine).average().orElse(0);
        List<String> lineYears = stats.stream()
                .map(s -> s.getYear() + " 年 " + s.getRetestLine()).toList();

        Double mockAvg = mockAveragePercent(userId);
        if (mockAvg == null) {
            risks.add("还没有已判分的模考记录，无法计算差值");
            return new SchoolEvaluationVO(null,
                    List.of("至少完成一次模考后才有冲稳保评估", "近三年复试线均分 " + Math.round(lineAvg) + "（"
                            + String.join("，", lineYears) + "）"),
                    risks, BASIS);
        }

        double gap = mockAvg - lineAvg;
        String level;
        if (gap >= GUARANTEE_GAP) {
            level = "保";
            risks.add("院线会随报考人数波动，超过均分 20 分也可能被单科线卡住");
        } else if (gap >= RUSH_GAP) {
            level = "稳";
            risks.add("“稳”只是相对近三年均分而言，当年院线上浮 10 分以上就会变成“冲”");
        } else {
            level = "冲";
            risks.add("低于近三年院线均分 10 分以上，需要留出调剂或换校方案");
        }
        if (stats.size() < 3) {
            risks.add("可用年份不足 3 年，均分代表性有限");
        }
        if (stats.stream().anyMatch(s -> s.getSourceUrl() == null || s.getSourceUrl().isBlank())) {
            risks.add("部分年份缺少数据来源，答辩前需要补齐 source_url");
        }

        List<String> reasons = List.of(
                "模考均分（按百分制换算）" + round1(mockAvg),
                "近三年复试线均分 " + round1(lineAvg) + "（" + String.join("，", lineYears) + "）",
                "差值 " + round1(gap) + " 分，落在规则区间：" + ruleText(level),
                "评估基准年份 " + Year.now().getValue() + "，仅使用已入库且有来源的复试线");
        return new SchoolEvaluationVO(level, reasons, risks, BASIS);
    }

    /** 模考均分（百分制）；没有模考表、没有记录或分数为空都返回 null。 */
    private Double mockAveragePercent(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            Double value = jdbcTemplate.queryForObject(
                    "SELECT AVG(score * 100.0 / NULLIF(total_score, 0)) FROM mock_paper "
                            + "WHERE user_id = ? AND status = 'SCORED' AND score IS NOT NULL",
                    Double.class, userId);
            return value;
        } catch (DataAccessException e) {
            // 模考表还没合并（V31 未执行）时走这里，属于预期降级
            log.debug("模考数据不可用，按无模考处理：{}", e.getMessage());
            return null;
        }
    }

    private static String ruleText(String level) {
        return switch (level) {
            case "保" -> "≥ +" + GUARANTEE_GAP + " → 保";
            case "稳" -> RUSH_GAP + " ~ +" + GUARANTEE_GAP + " → 稳";
            default -> "< " + RUSH_GAP + " → 冲";
        };
    }

    private static String round1(double value) {
        return String.valueOf(Math.round(value * 10.0) / 10.0);
    }
}
