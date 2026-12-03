package com.group4.kaoyan.modules.recommendation.stream;

public record ProfileUpdatedMessage(
        String eventId,
        Long userId,
        String subjectCode,
        Long knowledgePointId,
        Integer profileVersion,
        String updatedAt,
        Long lastMessageId,
        boolean recommendationTrigger) {
}
