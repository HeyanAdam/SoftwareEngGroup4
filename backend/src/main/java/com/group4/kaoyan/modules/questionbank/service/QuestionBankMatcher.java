package com.group4.kaoyan.modules.questionbank.service;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 题库文本相似度：纯函数，方便单测，不依赖任何 Spring 组件。
 *
 * <p>OCR 出来的题干和题库里的题干很少逐字一致（空格、标点、全角半角、公式写法都会变），
 * 所以先做归一化，再用字符 3-gram 的 Dice 系数打分：</p>
 * <ul>
 *   <li>归一化后完全一致 → 1.0（精确命中）</li>
 *   <li>一方包含另一方 → 至少 0.92（学生只拍了半道题）</li>
 *   <li>否则按 3-gram Dice 计算，低于阈值的判为未命中</li>
 * </ul>
 */
public final class QuestionBankMatcher {

    /** 归一化后短于该长度的题干不参与匹配，避免「求ASL」这类短问句误命中整道大题。 */
    public static final int MIN_QUERY_LENGTH = 8;

    private static final int SHINGLE_SIZE = 3;
    /** 包含关系的兜底分：学生只截了一半题干时也能命中。 */
    private static final double CONTAINMENT_SCORE = 0.92;

    private static final Pattern NON_CONTENT = Pattern.compile("[^\\p{IsHan}a-z0-9]");

    private QuestionBankMatcher() {
    }

    /**
     * 归一化：全角转半角、去掉空白与标点、统一小写，只保留汉字/字母/数字。
     * 返回空串表示没有可比对的内容。
     */
    public static String normalize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String halfWidth = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase();
        return NON_CONTENT.matcher(halfWidth).replaceAll("");
    }

    /** 字符 n-gram 集合；文本短于 n 时退化为整串一个元素。 */
    public static Set<String> shingles(String normalized, int size) {
        if (normalized == null || normalized.isEmpty()) {
            return Set.of();
        }
        if (normalized.length() <= size) {
            return Set.of(normalized);
        }
        Set<String> grams = new HashSet<>(normalized.length());
        for (int i = 0; i + size <= normalized.length(); i++) {
            grams.add(normalized.substring(i, i + size));
        }
        return grams;
    }

    public static Set<String> shingles(String normalized) {
        return shingles(normalized, SHINGLE_SIZE);
    }

    /** Dice 系数：2|A∩B| / (|A|+|B|)，对长度差异比 Jaccard 更宽容。 */
    public static double dice(Set<String> left, Set<String> right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return 0d;
        }
        Set<String> smaller = left.size() <= right.size() ? left : right;
        Set<String> larger = smaller == left ? right : left;
        int hit = 0;
        for (String gram : smaller) {
            if (larger.contains(gram)) {
                hit++;
            }
        }
        return 2d * hit / (left.size() + right.size());
    }

    /**
     * 给一条候选打相似度分。
     *
     * @param queryNormalized    已归一化的学生题目
     * @param queryShingles      已切好的 3-gram
     * @param candidate          题库题的「题干 + 选项」归一化文本
     * @param candidateShingles  候选的 3-gram
     */
    public static double score(String queryNormalized, Set<String> queryShingles,
                               String candidate, Set<String> candidateShingles) {
        if (queryNormalized == null || queryNormalized.isEmpty()
                || candidate == null || candidate.isEmpty()) {
            return 0d;
        }
        if (queryNormalized.equals(candidate)) {
            return 1d;
        }
        double dice = dice(queryShingles, candidateShingles);
        // 一方包含另一方：OCR 少拍/多拍了半句，仍算命中，但不能盖过精确命中
        if (candidate.contains(queryNormalized) || queryNormalized.contains(candidate)) {
            return Math.max(dice, CONTAINMENT_SCORE);
        }
        return dice;
    }

    /** 题干是否具备可匹配的信息量。 */
    public static boolean isMatchable(String normalized) {
        return normalized != null && normalized.length() >= MIN_QUERY_LENGTH;
    }
}
