package com.group4.kaoyan.modules.persona.dto;

/**
 * 问候语结果，内部产物。契约 §4.4 只在 overview 里输出拼好的 {@code greeting} 字符串，
 * 这里额外保留时间段，方便单独调试与测试。
 *
 * @param period   时间段前缀：早上好 / 下午好 / 晚上好 / 今天也辛苦了
 * @param greeting 前缀 + 场景文案，例如「下午好，今天先完成一项最小任务，状态会慢慢回来。」
 */
public record PersonaGreetingVO(String period, String greeting) {
}