package com.group4.kaoyan.modules.persona.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Locale;

// [精读] 所属任务：AI 数字人（模式 → LLM 系统提示词）。
// [精读] 文件定位：三套模式指令常量（SCHOLAR/GENTLE/STRICT）+ 共用安全约束 SAFETY_INSTRUCTION；instructionFor(userId) 是唯一对外入口，返回“模式指令 + 换行 + 安全约束”。
// [精读] 业务接入：ChatStreamService 组装聊天提示词时调用 instructionFor(ctx.userId())，切换模式后下一次 AI 答疑立即换风格，不用重新登录；题图讲解/知识库模板 loader 直接用 GENTLE_INSTRUCTION 常量填 {persona} 占位。
// [精读] 易混：读设置抛任何 RuntimeException 都 log.warn 后回退 DEFAULT_MODE(GENTLE)，绝不让聊天因数字人异常失败；instructionOf 对 null/未知/小写 mode 都归一并兜底 GENTLE。
// [精读] 边界：SAFETY_INSTRUCTION 是给 LLM 的指令，不是前端提示；前端低落提示只给固定出口文案，两边都不做心理危机判定。
/**
 * 把数字人模式翻译成给 LLM 的系统提示片段。契约 §8.5、§9.3。
 *
 * <p>读取设置失败时回退温柔模式，不能让聊天因为数字人模块异常而整体失败。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonaInstructionService {

    public static final String SCHOLAR_INSTRUCTION = """
            当前为学霸模式。回答应结构紧凑、信息密度高。
            在解释知识点后，补充一个容易失分的变式和一道可立即执行的高频练习建议。
            鼓励学生说明推理过程，但不要嘲讽或制造焦虑。""";

    public static final String GENTLE_INSTRUCTION = """
            当前为温柔模式。先承接学生的焦虑或挫败感，再给知识点。
            把建议拆成 1 到 3 个非常小的行动，使用稳定的鼓励语气。
            不要说“这很简单”“你怎么还不会”等否定表达。""";

    public static final String STRICT_INSTRUCTION = """
            当前为严管模式。表达直接、明确、可执行。
            优先指出截止时间、逾期任务和下一步动作，要求学生在回答后给出复盘结果。
            可以严格，但不得辱骂、羞辱、威胁或否定学生人格。""";

    /** 三种模式共用的安全约束。 */
    public static final String SAFETY_INSTRUCTION = """
            如果学生表达自伤、自杀或严重心理危机，立即停止学习督学，
            用关心和具体行动建议回应，建议其尽快联系可信任的人、学校心理中心或当地紧急服务。
            不得进行医学诊断，不得让学生独自承担危机。""";

    private final PersonaSettingsService personaSettingsService;

// [精读] 安全约束永远拼在最后：模式文案只决定风格，不允许覆盖这条底线。
    /** 当前用户的模式指令，含安全约束。任何异常都回退温柔模式。 */
    public String instructionFor(Long userId) {
        String mode;
        try {
            mode = userId == null ? null : personaSettingsService.getSettings(userId).mode();
        } catch (RuntimeException e) {
            log.warn("读取数字人设置失败，回退温柔模式 userId={}", userId, e);
            mode = PersonaSettingsService.DEFAULT_MODE;
        }
        return instructionOf(mode) + "\n" + SAFETY_INSTRUCTION;
    }

    /** 按模式取文案，未知或空值一律按温柔模式。 */
    public String instructionOf(String mode) {
        String normalized = mode == null ? "" : mode.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case PersonaSettingsService.MODE_SCHOLAR -> SCHOLAR_INSTRUCTION;
            case PersonaSettingsService.MODE_STRICT -> STRICT_INSTRUCTION;
            default -> GENTLE_INSTRUCTION;
        };
    }
}