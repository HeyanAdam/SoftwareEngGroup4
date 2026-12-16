package com.group4.kaoyan.modules.today.dto;

/**
 * 「已掌握」标记结果（{@code POST /api/v1/wrong-questions/{questionId}/mastered}）。
 *
 * @param questionId            被标记的题目
 * @param mastered              标记后状态，幂等重复调用仍为 {@code true}
 * @param remainingWrongCount   标记后该用户仍未掌握的错题总数，供前端直接刷新角标
 */
public record MarkMasteredResult(
        Long questionId,
        boolean mastered,
        long remainingWrongCount) {
}