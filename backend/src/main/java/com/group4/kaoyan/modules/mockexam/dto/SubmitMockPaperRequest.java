package com.group4.kaoyan.modules.mockexam.dto;

import java.util.List;

public record SubmitMockPaperRequest(List<Answer> answers) {

    public record Answer(Long questionId, String answer) {
    }
}
