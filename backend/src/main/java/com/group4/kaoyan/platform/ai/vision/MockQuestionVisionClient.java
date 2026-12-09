package com.group4.kaoyan.platform.ai.vision;

import com.group4.kaoyan.common.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Mock 视觉识别：无模型电脑用确定性结果跑通整条业务流程。
 *
 * <p>本系统只支持 408，Mock 场景全部落在四门课内：
 * DataStructureNormal 0.93 / ComputerOrgNormal 0.90 / OperatingSystemNormal 0.89 /
 * NetworkNormal 0.91 / LowConfidence 0.42 / Timeout 可重试失败 / Unsupported 不可重试失败。</p>
 *
 * <p>场景来源只有两个：配置 {@code kaoyan.ai.vision-scenario}，或测试用
 * {@code extraQuestion} 里的 {@code #mock:场景名} 标记。普通用户不提供选择入口。</p>
 *
 * <p>历史场景名 MathNormal / EnglishNormal 仍可识别，但会映射到 408 题目，
 * 保证任何配置下都不会再返回非 408 的内容。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "kaoyan.ai.vision-provider", havingValue = "mock", matchIfMissing = true)
public class MockQuestionVisionClient implements QuestionVisionClient {

    public static final String SCENE_DS = "DataStructureNormal";
    public static final String SCENE_CO = "ComputerOrgNormal";
    public static final String SCENE_OS = "OperatingSystemNormal";
    public static final String SCENE_CN = "NetworkNormal";
    public static final String SCENE_LOW_CONFIDENCE = "LowConfidence";
    public static final String SCENE_TIMEOUT = "Timeout";
    public static final String SCENE_UNSUPPORTED = "Unsupported";

    /** 旧名兼容：不再产生数学/英语内容，统一映射到 408 场景。 */
    public static final String SCENE_MATH = "MathNormal";
    public static final String SCENE_ENGLISH = "EnglishNormal";

    private static final String SCENE_MARKER = "#mock:";

    private final AiProperties props;

    @Override
    public Recognition recognize(Input input) {
        String scene = resolveScene(input == null ? null : input.extraQuestion());
        log.info("Mock 视觉识别 fileId={} scene={}", input == null ? null : input.fileId(), scene);
        return switch (scene) {
            case SCENE_CO -> computerOrg();
            case SCENE_OS -> operatingSystem();
            case SCENE_CN, SCENE_ENGLISH -> network();
            case SCENE_LOW_CONFIDENCE -> lowConfidence();
            case SCENE_TIMEOUT -> throw new VisionException("识别服务超时，请稍后重试", true);
            case SCENE_UNSUPPORTED -> throw new VisionException("图片内容无法识别，请上传更清晰的照片", false);
            default -> dataStructure();
        };
    }

    /** 场景：显式标记优先，其次配置默认值；未知值回落到数据结构。 */
    String resolveScene(String extraQuestion) {
        if (extraQuestion != null) {
            int index = extraQuestion.indexOf(SCENE_MARKER);
            if (index >= 0) {
                String tail = extraQuestion.substring(index + SCENE_MARKER.length()).trim();
                String name = tail.split("\\s+")[0];
                if (!name.isBlank()) {
                    return name;
                }
            }
        }
        String configured = props.getAi() == null ? null : props.getAi().getVisionScenario();
        return configured == null || configured.isBlank() ? SCENE_DS : configured.trim();
    }

    private Recognition dataStructure() {
        return new Recognition(
                "数据结构",
                "已知一个初始为空的栈，依次执行操作：push(1), push(2), push(3), pop(), push(4), pop(), pop()。"
                        + "请写出每个出栈元素，并说明栈顶指针的变化。",
                List.of(),
                List.of(),
                List.of("栈与队列"),
                0.93);
    }

    private Recognition computerOrg() {
        return new Recognition(
                "计算机组成原理",
                "某计算机主存容量 1MB，Cache 容量 64KB，块大小 16B，采用直接映射。"
                        + "求 Cache 块数、主存块数，并划分地址中的标记位、块号与块内偏移。",
                List.of(),
                List.of(),
                List.of("高速存储器Cache"),
                0.90);
    }

    private Recognition operatingSystem() {
        return new Recognition(
                "操作系统",
                "某进程的页面访问序列为 7,0,1,2,0,3,0,4，物理页框数为 3。"
                        + "分别用 FIFO 与 LRU 计算缺页次数，并说明两者的差别。",
                List.of(),
                List.of(),
                List.of("页面置换算法"),
                0.89);
    }

    private Recognition network() {
        return new Recognition(
                "计算机网络",
                "给定 C 类地址 202.10.10.0，子网掩码 255.255.255.224。"
                        + "求可划分的子网数、每子网可用主机数，并写出第一个子网的网络地址与广播地址。",
                List.of(),
                List.of(),
                List.of("IP与子网划分"),
                0.91);
    }

    private Recognition lowConfidence() {
        return new Recognition(
                "数据结构",
                "（图片较模糊）已知二叉树先序序列为 A B ? E，中序序列为 ? B E A，求后序序列。",
                List.of(),
                List.of(),
                List.of("树与二叉树"),
                0.42);
    }
}