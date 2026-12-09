package com.group4.kaoyan.modules.knowledge.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Mock 检索适配器：不连 Milvus、不调 Embedding，返回固定资料片段。
 *
 * <p>无模型电脑用它在完整链路上验证「检索 → Prompt → 回答」的数据流。
 * 片段按题干关键词分流到 408 四门课，文末标注是演示资料；
 * 不会返回数学、英语等 408 之外的内容。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "kaoyan.ai.retrieval-provider", havingValue = "mock")
public class MockKnowledgeRetrievalAdapter implements KnowledgeRetrievalPort {

    private static final String DS_DOC = "408-演示资料-栈与队列.md";
    private static final String CO_DOC = "408-演示资料-存储层次与Cache.md";
    private static final String OS_DOC = "408-演示资料-进程与页面置换.md";
    private static final String CN_DOC = "408-演示资料-TCP与子网划分.md";

    private static final String DS_TEXT =
            "【演示资料】栈是只允许在一端插入和删除的线性表，后进先出（LIFO）；队列是先进先出（FIFO）。"
                    + "判断出栈序列是否合法：用辅助栈按入栈顺序压栈，每压一个就尽量弹出与目标序列相同的元素，"
                    + "全部入栈结束后若辅助栈为空则该序列合法。手算时把每一步的栈内状态写成一行，是这类题最稳的做法。";

    private static final String DS_TEXT_2 =
            "【演示资料】二叉树遍历：先序为根左右、中序为左根右、后序为左右根。"
                    + "已知先序 + 中序（或后序 + 中序）可唯一还原二叉树；只有先序无法确定树形。"
                    + "还原时先用先序的第一个结点定位根，再在中序里切出左右子树，递归处理。";

    private static final String CO_TEXT =
            "【演示资料】Cache 直接映射：主存块号 mod Cache 块数 = Cache 块号。"
                    + "地址划分 = 标记 tag + 块号 index + 块内偏移 offset，三者位数之和必须等于地址总位数，"
                    + "块内偏移位数 = log2(块大小)。写完位数一定回头验算总位数，这是最常见的失分点。";

    private static final String CO_TEXT_2 =
            "【演示资料】指令流水线三类冒险：结构冒险（部件冲突）、数据冒险（后一条指令用到前一条还没写回的结果，"
                    + "可用转发或插入气泡解决）、控制冒险（转移指令改变取指地址，可用分支预测或延迟槽缓解）。";

    private static final String OS_TEXT =
            "【演示资料】页面置换：FIFO 按进入内存的先后淘汰，可能出现 Belady 异常（页框变多缺页反而增加）；"
                    + "LRU 淘汰最近最久未使用的页，性能通常优于 FIFO。手算时画一张表，每列一次访问，"
                    + "行是页框，缺页打 ×，最后数 × 的个数。";

    private static final String OS_TEXT_2 =
            "【演示资料】进程是资源分配的基本单位，线程是 CPU 调度的基本单位；同一进程内的线程共享地址空间和打开的文件，"
                    + "但各自有独立的栈和寄存器现场。进程切换要换页表，开销明显大于线程切换。";

    private static final String CN_TEXT =
            "【演示资料】子网划分：主机位借 n 位划子网，子网数 = 2^n（是否可用要减 2 看题目口径），"
                    + "每个子网可用主机数 = 2^主机位 - 2（去掉网络地址和广播地址）。"
                    + "网络地址是主机位全 0，广播地址是主机位全 1。";

    private static final String CN_TEXT_2 =
            "【演示资料】TCP 三次握手：SYN → SYN+ACK → ACK，目的是同步双方初始序号并确认收发能力。"
                    + "两次握手无法防止历史失效的连接请求突然到达后建立错误连接，所以必须三次。";

    @Override
    public List<RetrievalService.Retrieved> retrieve(Long kbId, String query, boolean adminScope) {
        String t = query == null ? "" : query.toLowerCase(Locale.ROOT);
        log.info("Mock 检索命中固定资料片段 kbId={} query={}", kbId, abbrev(query));

        if (containsAny(t, "栈", "队列", "push", "pop", "出栈", "二叉树", "先序", "中序", "后序", "遍历", "链表", "图", "排序", "查找")) {
            return List.of(
                    new RetrievalService.Retrieved(DS_DOC, 900001L, 9001L, DS_TEXT, 0.86f),
                    new RetrievalService.Retrieved(DS_DOC, 900002L, 9001L, DS_TEXT_2, 0.81f));
        }
        if (containsAny(t, "cache", "流水线", "指令", "寻址", "主存", "总线", "补码", "浮点", "中断", "dma", "寄存器")) {
            return List.of(
                    new RetrievalService.Retrieved(CO_DOC, 900003L, 9002L, CO_TEXT, 0.85f),
                    new RetrievalService.Retrieved(CO_DOC, 900004L, 9002L, CO_TEXT_2, 0.80f));
        }
        if (containsAny(t, "进程", "线程", "页面置换", "缺页", "信号量", "死锁", "调度", "时间片", "分页", "文件系统", "lru", "fifo")) {
            return List.of(
                    new RetrievalService.Retrieved(OS_DOC, 900005L, 9003L, OS_TEXT, 0.84f),
                    new RetrievalService.Retrieved(OS_DOC, 900006L, 9003L, OS_TEXT_2, 0.79f));
        }
        if (containsAny(t, "tcp", "udp", "ip", "子网", "三次握手", "拥塞", "路由", "以太网", "dns", "http", "滑动窗口", "交换机")) {
            return List.of(
                    new RetrievalService.Retrieved(CN_DOC, 900007L, 9004L, CN_TEXT, 0.87f),
                    new RetrievalService.Retrieved(CN_DOC, 900008L, 9004L, CN_TEXT_2, 0.82f));
        }
        // 认不出学科时给一段 408 通用方法论，不引入其他科目
        return List.of(new RetrievalService.Retrieved(
                "408-演示资料-解题通用步骤.md", 900009L, 9005L,
                "【演示资料】408 题目通用拆解：先判断属于哪一门课哪个考点，再把题干中的量与约束单独列出，"
                        + "然后选择对应的方法（算法 / 协议 / 公式），最后用边界条件自检。",
                0.70f));
    }

    @Override
    public String buildContext(List<RetrievalService.Retrieved> items) {
        if (items == null || items.isEmpty()) {
            return "（本次没有检索到资料，请仅依据题目本身作答，并说明是通用方法。）";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            RetrievalService.Retrieved r = items.get(i);
            sb.append('[').append(i + 1).append("] ").append(r.docName()).append('\n')
                    .append(r.content()).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static String abbrev(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 40 ? text : text.substring(0, 40) + "…";
    }
}