package com.group4.kaoyan.modules.school.dto;

import java.util.List;

/**
 * 冲稳保评估（GET /api/v1/school-majors/{id}/evaluation）。
 *
 * <p>{@code basis} 固定为「规则评估，非上岸概率」：这是规则计算，
 * 不是录取概率模型，前端必须原样展示这句话。</p>
 *
 * @param level  冲 / 稳 / 保；没有模考记录时为 null（前端显示 UNKNOWN）
 * @param reasons 支撑该结论的理由，逐条给人看
 * @param risks   风险提示，没有则为空数组
 */
public record SchoolEvaluationVO(
        String level,
        List<String> reasons,
        List<String> risks,
        String basis) {
}
