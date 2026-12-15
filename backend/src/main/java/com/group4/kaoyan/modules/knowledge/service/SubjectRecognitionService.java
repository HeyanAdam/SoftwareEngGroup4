package com.group4.kaoyan.modules.knowledge.service;

import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 科目识别（B 文档第 7 步“问题 → 科目识别 → Embedding → Milvus 检索”）。
 *
 * <p>识别优先级，从高到低：</p>
 * <ol>
 *   <li>调用方<b>显式指定</b>科目（管理端检索测试传 {@code subject}），不进入本类；</li>
 *   <li><b>知识点名称/别名</b>命中：问题里出现“拉格朗日中值定理”这类词，直接反推该知识点的
 *       {@code subject}，这是最可靠的一路，数据来自知识点字典而不是硬编码；</li>
 *   <li><b>关键词</b>兜底：高数、线代、概率论等词命中固定科目；</li>
 *   <li>都识别不到 → 返回 {@code null}，由检索层按知识库/文档范围收窄，
 *       <b>不放宽成无条件全库检索</b>。</li>
 * </ol>
 *
 * <p>字典（知识点 + 别名）在内存里缓存 {@link #CACHE_TTL_MILLIS} 毫秒，导入知识点后
 * 最迟 5 分钟生效，避免每次提问都扫两张表。缓存构建失败只记日志并返回空字典，
 * 科目识别是<b>增强</b>能力，任何异常都不能让聊天链路失败。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubjectRecognitionService {

    /** 字典缓存有效期：5 分钟 */
    static final long CACHE_TTL_MILLIS = 5 * 60 * 1000L;

    /** 字典加载失败后的重试间隔：60 秒 */
    static final long RETRY_MILLIS = 60 * 1000L;

    /** 参与匹配的名称/别名最短长度，1 个字符的词误命中率太高，直接排除 */
    static final int MIN_TERM_LENGTH = 2;

    /**
     * 关键词 → 科目。
     *
     * <p>只做兜底：知识点名称/别名命中优先于这里。新增科目时在这里登记即可，不用改识别逻辑。
     * 刻意只收专业术语，不收“考研”“复习”“总分”这类通词，否则任何问题都会被判成某个科目。</p>
     */
    private static final Map<String, List<String>> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put(KnowledgeConstants.SUBJECT_MATH1, List.of(
                "数学一", "高等数学", "高数", "微积分", "线性代数", "线代", "概率论",
                "极限", "导数", "可导", "偏导数", "微分", "微分方程", "积分", "定积分",
                "不定积分", "重积分", "曲线积分", "曲面积分", "中值定理", "泰勒公式",
                "洛必达", "级数", "无穷级数", "幂级数", "矩阵", "行列式", "特征值",
                "特征向量", "二次型", "相似对角化", "随机变量", "数学期望", "方差",
                "正态分布", "大数定律", "中心极限定理", "分布函数", "概率密度"));
        KEYWORDS.put("计算机网络", List.of(
                "计算机网络", "网络协议", "TCP", "UDP", "IP协议", "三次握手", "四次挥手",
                "拥塞控制", "流量控制", "滑动窗口", "路由算法", "子网掩码", "ARP", "DNS",
                "HTTP", "HTTPS", "数据链路层", "网络层", "传输层", "应用层", "CSMA",
                "交换机", "路由器"));
        KEYWORDS.put("计算机操作系统", List.of(
                "操作系统", "进程", "线程", "死锁", "信号量", "管程", "进程调度",
                "虚拟内存", "页面置换", "缺页中断", "文件系统", "内核", "系统调用",
                "多道程序", "临界区", "内存管理"));
        KEYWORDS.put("计算机组成原理", List.of(
                "计算机组成原理", "组成原理", "CPU", "指令系统", "指令周期", "流水线",
                "Cache", "缓存一致性", "主存", "存储器层次", "总线", "中断系统",
                "控制器", "运算器", "寻址方式"));
        KEYWORDS.put("数据结构", List.of(
                "数据结构", "时间复杂度", "空间复杂度", "线性表", "链表", "栈和队列",
                "二叉树", "平衡二叉树", "红黑树", "B树", "哈希表", "散列表", "堆排序",
                "快速排序", "归并排序", "图的遍历", "最短路径", "最小生成树",
                "拓扑排序", "动态规划", "贪心算法"));
    }

    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgePointAliasMapper aliasMapper;

    private volatile TermIndex index;
    private volatile long loadedAt;

    /**
     * 识别问题所属科目。
     *
     * @param question 用户原始问题，允许为 null/空
     * @return 科目字面量（如 {@code 数学一}）；识别不到返回 {@code null}
     */
    public String recognize(String question) {
        if (question == null || question.isBlank()) {
            return null;
        }
        String text = question.trim();

        String byTerm = matchByDictionary(text);
        if (byTerm != null) {
            log.debug("科目识别命中知识点词，subject={}", byTerm);
            return byTerm;
        }

        String byKeyword = matchByKeyword(text);
        if (byKeyword != null) {
            log.debug("科目识别命中关键词，subject={}", byKeyword);
            return byKeyword;
        }
        log.debug("科目识别未命中，按知识库范围检索");
        return null;
    }

    /** 名称/别名匹配：最长词优先，避免“中值定理”被“定理”这类短词抢先命中 */
    private String matchByDictionary(String text) {
        TermIndex idx = currentIndex();
        if (idx.isEmpty()) {
            return null;
        }
        for (String term : idx.terms()) {
            if (text.contains(term)) {
                return idx.termToSubject().get(term);
            }
        }
        return null;
    }

    private String matchByKeyword(String text) {
        for (Map.Entry<String, List<String>> entry : KEYWORDS.entrySet()) {
            for (String keyword : entry.getValue()) {
                if (text.contains(keyword)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /** 缓存未过期直接复用；过期或为空时重建，重建失败沿用旧索引，60 秒后重试 */
    private TermIndex currentIndex() {
        TermIndex cached = index;
        long now = System.currentTimeMillis();
        if (cached != null && now - loadedAt < CACHE_TTL_MILLIS) {
            return cached;
        }
        TermIndex rebuilt = buildIndex();
        if (rebuilt == null) {
            // 加载失败不要把“空字典”缓存 5 分钟，否则数据库刚恢复还要白等一轮
            loadedAt = now - CACHE_TTL_MILLIS + RETRY_MILLIS;
            return cached == null ? TermIndex.empty() : cached;
        }
        index = rebuilt;
        loadedAt = now;
        return rebuilt;
    }

    private TermIndex buildIndex() {
        Map<Long, String> kpSubject = new HashMap<>();
        Map<String, String> termToSubject = new HashMap<>();
        try {
            List<KnowledgePoint> points = knowledgePointMapper.selectEnabled();
            if (points != null) {
                for (KnowledgePoint p : points) {
                    if (p == null || p.getId() == null || blank(p.getSubject())) {
                        continue;
                    }
                    kpSubject.put(p.getId(), p.getSubject().trim());
                    addTerm(termToSubject, p.getName(), p.getSubject().trim());
                }
            }
            List<KnowledgePointAlias> aliases = aliasMapper.selectAllAliases();
            if (aliases != null) {
                for (KnowledgePointAlias a : aliases) {
                    if (a == null || a.getKnowledgePointId() == null) {
                        continue;
                    }
                    String subject = kpSubject.get(a.getKnowledgePointId());
                    if (subject != null) {
                        addTerm(termToSubject, a.getAlias(), subject);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("科目识别字典加载失败，本次按知识库范围检索：{}", e.getMessage());
            return null;
        }
        return TermIndex.of(termToSubject);
    }

    private static void addTerm(Map<String, String> termToSubject, String term, String subject) {
        if (blank(term) || subject == null) {
            return;
        }
        String trimmed = term.trim();
        if (trimmed.length() < MIN_TERM_LENGTH) {
            return;
        }
        // 同一词条映射到不同科目时不猜，保留先到的那个，避免同名术语跨科目误判
        termToSubject.putIfAbsent(trimmed, subject);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** 不可变词条索引：词条按长度倒序，匹配时最长优先 */
    record TermIndex(List<String> terms, Map<String, String> termToSubject) {

        static TermIndex empty() {
            return new TermIndex(List.of(), Map.of());
        }

        static TermIndex of(Map<String, String> termToSubject) {
            List<String> terms = termToSubject.keySet().stream()
                    .sorted((a, b) -> Integer.compare(b.length(), a.length()))
                    .toList();
            return new TermIndex(terms, Map.copyOf(termToSubject));
        }

        boolean isEmpty() {
            return terms.isEmpty();
        }
    }
}
