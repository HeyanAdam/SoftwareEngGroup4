package com.group4.kaoyan.modules.knowledge.service;

import com.group4.kaoyan.modules.persona.service.PersonaInstructionService;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Prompt 模板外置在 resources/prompts，改提示词不用改代码。
 *
 * <p>{@code {persona}} 由数字人模块提供的模式指令填充，位置在资料片段之前，
 * 保证模式约束对整段回答生效。三参数版本保留给旧调用，默认传入温柔模式指令。</p>
 */
@Component
public class PromptTemplateLoader implements InitializingBean {

    private static final String PATH = "prompts/rag-system.txt";
    private String template;

    @Override
    public void afterPropertiesSet() throws Exception {
        try (InputStream in = new ClassPathResource(PATH).getInputStream()) {
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 旧签名：不区分模式，按温柔模式渲染。 */
    public String render(String context, String history, String question) {
        return render(context, history, question,
                PersonaInstructionService.GENTLE_INSTRUCTION);
    }

    /** 四参数版本：把当前伴学模式指令填进 {persona}。 */
    public String render(String context, String history, String question, String persona) {
        return template
                .replace("{context}", context == null ? "" : context)
                .replace("{history}", history == null ? "" : history)
                .replace("{question}", question == null ? "" : question)
                .replace("{persona}", persona == null ? "" : persona);
    }
}