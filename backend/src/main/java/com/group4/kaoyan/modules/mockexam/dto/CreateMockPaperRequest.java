package com.group4.kaoyan.modules.mockexam.dto;

public record CreateMockPaperRequest(String subject, Long knowledgePointId, Integer questionCount) {
}
