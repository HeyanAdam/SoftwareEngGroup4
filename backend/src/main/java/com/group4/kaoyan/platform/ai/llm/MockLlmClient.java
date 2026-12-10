package com.group4.kaoyan.platform.ai.llm;

import com.group4.kaoyan.common.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * Mock 大模型：无模型电脑用引导式回答验证流式链路。
 *
 * <p>本系统只服务 408（数据结构 / 计算机组成原理 / 操作系统 / 计算机网络），
 * Mock 回答也按学科分流，不会出现数学、英语之类无关内容。</p>
 *
 * <p>必须按小段下发（而不是一次性返回），否则前端无法验证增量渲染；
 * 回答按「先思路、后步骤、不公布答案」组织，便于验证引导式交互。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "kaoyan.ai.provider", havingValue = "mock")
public class MockLlmClient implements LlmClient {

    /** 兜底回答：识别不出具体学科时也说 408 的话，不引入其它科目。 */
    static final String DEFAULT_ANSWER = """
            我先把你这道 408 题拆成三步，你跟着做，我逐步检查。

            第一步，先确认考的是哪一门、哪个考点：数据结构、计算机组成原理、操作系统，还是计算机网络。
            把你判断的依据说出来——题目里出现了哪个关键字让你这么判断。

            第二步，把已知条件抄成一句话，只保留会影响解题的量和约束，去掉题干里的修饰语。

            第三步，说出你打算用哪个方法（哪个算法 / 哪条协议 / 哪个公式），
            并说明为什么这个方法适用，而不是别的。

            这里先不给最终结论。你先完成第一步，把判断和依据发给我，我再逐层往下带。
            """;

    static final String DS_ANSWER = """
            先复述题意：这是一道数据结构题，核心是把操作过程按结构本身的规则一步步推出来。

            第一步，先确定数据结构类型：是线性表、栈/队列、树，还是图。
            看题干里的操作名（push/pop、插入删除位置、父子关系）就能判断，你先把类型写出来。

            第二步，按操作顺序手工模拟。拿纸一行一行写当前结构里的内容，别跳步——
            跳步是这类题最容易出错的地方。

            第三步，把模拟结果和题目要问的量对齐：问序列就写序列，问次数就数次数，
            问是否合法就用该结构的约束（比如栈只能后进先出）去验证。

            这里暂不公布答案。你先做完第二步，把每一步的结构状态发给我，我帮你找哪一步开始偏离。
            """;

    static final String CO_ANSWER = """
            先复述题意：这是一道计算机组成原理题，关键是先把地址 / 数据在不同层级之间怎么流动理清。

            第一步，把题目里的容量、位宽、块大小、周期这些数字单独列出来，统一单位。
            单位不统一是这题最常见的失分点。

            第二步，判断属于哪一类问题：存储层次（Cache / 主存映射）、指令与寻址、CPU 流水线，还是总线与 I/O。
            判断清楚了，公式才是对的。

            第三步，套公式时把每一步的位数写清楚：标记位、组号 / 块号、块内偏移分别多少位，
            加起来必须等于地址总位数，这是自检办法。

            这里先不给具体数值。你先完成第一步和第二步，把列出的数字和你的判断发我，我再带你把位数算完。
            """;

    static final String OS_ANSWER = """
            先复述题意：这是一道操作系统题，重点是先把进程 / 资源的状态变化过程画出来。

            第一步，确定问题属于哪一块：进程与线程、调度、同步互斥、内存与页面置换，还是文件系统。
            题干里出现「缺页」「信号量」「时间片」这些词就是在提示你。

            第二步，把时间轴或状态图画出来：谁先执行、谁在等、资源什么时候被占用和释放。
            这类题手画一遍状态表，比在脑子里推要稳得多。

            第三步，按算法规则逐条执行，每执行一步记下当前状态，最后再统计题目问的量（次数 / 序列 / 是否死锁）。

            这里暂不公布结果。你先画出第二步的状态表，发给我看，我指出哪一格开始算错。
            """;

    static final String CN_ANSWER = """
            先复述题意：这是一道计算机网络题，关键是先把「在哪一层、用什么协议」定下来。

            第一步，定位层次：物理层、数据链路层、网络层、传输层还是应用层。
            题干里的地址类型、报文名、端口号都是定位线索。

            第二步，把地址或报文的字段拆开：网络位 / 主机位、源端口 / 目的端口、序号 / 确认号，
            拆对了后面的计算才有意义。

            第三步，按协议规则推流程：分几段、每段做什么、为什么不能少一段。
            协议题一定要说清「少了会怎样」，这才是得分点。

            这里先不给最终结论。你先完成第一步，写出层次判断和依据，我再带你拆字段。
            """;

    private final AiProperties props;

    @Override
    public Flux<String> streamChat(List<Msg> messages) {
        String answer = configuredAnswer(messages);
        int delay = props.getAi() == null ? 120 : Math.max(0, props.getAi().getMockStreamDelayMillis());
        List<String> chunks = split(answer);
        Flux<String> flux = Flux.fromIterable(chunks);
        if (delay > 0) {
            flux = flux.delayElements(Duration.ofMillis(delay));
        }
        return flux.doOnSubscribe(s -> log.info("Mock LLM 开始流式回答，共 {} 段", chunks.size()));
    }

    @Override
    public String chat(List<Msg> messages) {
        return configuredAnswer(messages);
    }

    @Override
    public String chatJson(List<Msg> messages, String schemaName, java.util.Map<String, Object> schema) {
        return "{}";
    }

    @Override
    public String chatJson(List<Msg> messages, String schemaName, java.util.Map<String, Object> schema,
                           double temperature) {
        return "{}";
    }

    private String configuredAnswer(List<Msg> messages) {
        String configured = props.getAi() == null ? null : props.getAi().getMockAnswer();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return answerFor(joinedUserText(messages));
    }

    /** 按题干关键字选择 408 内的对应学科模板，识别不出时用 408 通用模板。 */
    static String answerFor(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (containsAny(t, "栈", "队列", "push", "pop", "二叉树", "先序", "中序", "后序", "链表", "哈希", "图",
                "排序", "查找", "avl", "红黑树", "线性表", "遍历", "出栈")) {
            return DS_ANSWER;
        }
        if (containsAny(t, "cache", "流水线", "指令", "寻址", "主存", "总线", "补码", "浮点", "中断", "dma",
                "寄存器", "存储层次")) {
            return CO_ANSWER;
        }
        if (containsAny(t, "进程", "线程", "页面置换", "缺页", "信号量", "死锁", "调度", "时间片", "分页", "文件系统",
                "lru", "fifo")) {
            return OS_ANSWER;
        }
        if (containsAny(t, "tcp", "udp", "ip", "子网", "三次握手", "拥塞", "路由", "以太网", "dns", "http",
                "滑动窗口", "交换机", "ospf")) {
            return CN_ANSWER;
        }
        return DEFAULT_ANSWER;
    }

    private static boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /** 取最后一条用户消息作为判断依据，拼上最近的对话便于命中关键字。 */
    private static String joinedUserText(List<Msg> messages) {
        if (messages == null || messages.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = messages.size() - 1; i >= 0 && sb.length() < 4000; i--) {
            Msg m = messages.get(i);
            if (m != null && m.content() != null && !"system".equals(m.role())) {
                sb.append(m.content()).append('\n');
            }
        }
        return sb.toString();
    }

    /** 按行切段，保留换行，前端逐段追加后仍是完整段落。 */
    static List<String> split(String answer) {
        if (answer == null || answer.isEmpty()) {
            return List.of();
        }
        String[] lines = answer.split("\n", -1);
        List<String> chunks = new java.util.ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            chunks.add(i == lines.length - 1 ? lines[i] : lines[i] + "\n");
        }
        return chunks;
    }
}