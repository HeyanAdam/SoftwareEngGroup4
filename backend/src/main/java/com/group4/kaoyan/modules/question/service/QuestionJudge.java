package com.group4.kaoyan.modules.question.service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 选择题、多选题和判断题共用的确定性判分规则。 */
public final class QuestionJudge {

    private QuestionJudge() {
    }

    /** 判分：统一 trim + 大写；多选题按集合比较，判断题归一化。 */
    public static boolean judge(String answer, String correctAnswer, String type) {
        if (correctAnswer == null) {
            return false;
        }
        String submitted = normalize(answer);
        String expected = normalize(correctAnswer);
        if ("MULTIPLE_CHOICE".equals(type)) {
            return normalizeMulti(submitted).equals(normalizeMulti(expected));
        }
        if ("TRUE_FALSE".equals(type)) {
            return normalizeBoolean(submitted).equals(normalizeBoolean(expected));
        }
        return submitted.equals(expected);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeMulti(String value) {
        if (value.isEmpty()) {
            return "";
        }
        String[] parts = value.replace('，', ',').replace('；', ';').split("[,;]");
        return Arrays.stream(parts)
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .sorted(Comparator.naturalOrder())
                .reduce((a, b) -> a + "," + b)
                .orElse("");
    }

    private static String normalizeBoolean(String value) {
        if (List.of("正确", "对", "√", "T", "TRUE").contains(value)) {
            return "TRUE";
        }
        if (List.of("错误", "错", "×", "F", "FALSE").contains(value)) {
            return "FALSE";
        }
        return value;
    }
}
