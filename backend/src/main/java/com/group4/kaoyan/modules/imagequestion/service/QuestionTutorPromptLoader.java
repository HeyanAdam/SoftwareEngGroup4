package com.group4.kaoyan.modules.imagequestion.service;

import com.group4.kaoyan.modules.persona.service.PersonaInstructionService;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 图片题专用 Prompt（引导式解题）。
 *
 * <p>刻意不复用 {@code rag-system.txt}：普通答疑的口径是“先给结论”，
 * 图片题要求“先给思路、不公布答案”，共用一份模板一定会互相污染。</p>
 */
@Component
public class QuestionTutorPromptLoader implements InitializingBean {

    private static final String PATH = "prompts/question-tutor-system.txt";

    private String template;

    @Override
    public void afterPropertiesSet() throws Exception {
        try (InputStream in = new ClassPathResource(PATH).getInputStream()) {
            template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public String render(String context, String history, String question, String persona,
                         String recognizedText, double confidence, String asked) {
        String text = question == null || question.isBlank() ? recognizedText : question;
        return template
                .replace("{context}", context == null ? "" : context)
                .replace("{history}", history == null ? "" : history)
                .replace("{question}", text == null ? "" : text)
                .replace("{recognized}", recognizedText == null ? "" : recognizedText)
                .replace("{asked}", asked == null || asked.isBlank() ? "（无）" : asked.trim())
                .replace("{confidence}", String.format("%.2f", confidence))
                .replace("{persona}", persona == null ? PersonaInstructionService.GENTLE_INSTRUCTION : persona);
    }
}